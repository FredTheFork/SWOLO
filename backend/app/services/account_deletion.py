"""Development-only hard deletion for relational data.

There is no media storage implementation yet. Fail closed if media URLs or payment
records exist; those require a retention and storage cleanup workflow first.
"""
from collections import defaultdict
from sqlalchemy import and_, delete, or_, select, update
from sqlalchemy.orm import Session
from ..database import Base
from .. import models as m
from .notifications import notify

class DeletionBlocked(Exception):
    pass

def deletion_summary(db: Session, user_id: str) -> dict:
    return {
        'owned_clubs': db.query(m.Club).filter_by(owner_id=user_id).count(),
        'organised_events': db.query(m.Event).filter_by(organiser_id=user_id).count(),
        'posts': db.query(m.Post).filter_by(author_id=user_id).count(),
        'warning': ('Deletion is permanent. Your posts and comments, clubs you own and their content, '
                    'and events you organise or that belong to your clubs, including other people’s '
                    'memberships, contributions and registrations, will be removed. '
                    'This prototype has no backup or external media deletion workflow.'),
    }

def erase_account(db: Session, user_id: str) -> None:
    # Snapshot the transitive foreign-key dependants before mutation. This also removes
    # other people's contributions to a deleted club/event; the confirmation says so.
    tables = Base.metadata.tables
    selected = defaultdict(set)
    selected['users'].add((user_id,))
    edges = []
    for child in tables.values():
        for fk in child.foreign_keys:
            edges.append((fk.column.table, child, fk.column, fk.parent))
    changed = True
    while changed:
        changed = False
        for parent, child, parent_col, child_col in edges:
            parent_keys = selected[parent.name]
            if not parent_keys: continue
            pk = list(parent.primary_key.columns)
            # All referenced target columns are primary keys in this schema.
            if len(pk) != 1 or parent_col is not pk[0]:
                raise DeletionBlocked('Unsupported database relationship; deletion needs operator review')
            values = [key[0] for key in parent_keys]
            child_pk = list(child.primary_key.columns)
            # Chunk to avoid SQLite's bound parameter limit.
            for start in range(0, len(values), 400):
                rows = db.execute(select(*child_pk).where(child_col.in_(values[start:start+400]))).all()
                before = len(selected[child.name]); selected[child.name].update(tuple(row) for row in rows)
                changed |= len(selected[child.name]) != before

    # External storage and payment retention cannot safely be guessed or deleted by URL.
    if selected['post_media'] or selected['professional_credentials'] or selected['payment_records']:
        raise DeletionBlocked('External media, credentials or payment records need a reviewed deletion process')
    user = db.get(m.User, user_id)
    club_ids = [key[0] for key in selected['clubs']]
    event_ids = [key[0] for key in selected['events']]
    has_club_media = any(c.image_url or c.cover_url for c in db.query(m.Club).filter(m.Club.id.in_(club_ids)).all())
    has_event_media = any(e.cover_url for e in db.query(m.Event).filter(m.Event.id.in_(event_ids)).all())
    message_ids = [key[0] for key in selected['messages']]
    has_message_media = any(msg.media_url for msg in db.query(m.Message).filter(m.Message.id.in_(message_ids)).all())
    if user.avatar_url or user.cover_url or has_club_media or has_event_media or selected['checkins'] or has_message_media:
        raise DeletionBlocked('External media needs a reviewed deletion process')

    # Release seats on surviving events and promote the first waiting user.
    registrations = db.query(m.Registration).filter_by(user_id=user_id, status='confirmed').order_by(m.Registration.event_id).all()
    deleted_events = {key[0] for key in selected['events']}
    for registration in registrations:
        if registration.event_id in deleted_events: continue
        event = db.query(m.Event).filter_by(id=registration.event_id).with_for_update().first()
        if not event or event.is_cancelled or event.starts_at <= m.now(): continue
        waiting = db.query(m.Registration).filter_by(event_id=event.id, status='waitlisted').order_by(m.Registration.created_at, m.Registration.id).first()
        if waiting and waiting.user_id != user_id:
            waiting.status = 'confirmed'
            notify(db,waiting.user_id,user_id,'event_waitlist','Event place available',f'Your registration for {event.title} is confirmed.',event.id)
    db.flush()

    # Self-referential replies are in the deletion set; detach parents before deleting.
    comment_ids = [key[0] for key in selected['comments']]
    for start in range(0, len(comment_ids), 400):
        db.execute(update(m.Comment).where(m.Comment.id.in_(comment_ids[start:start+400])).values(parent_id=None))

    # Reports reference their target polymorphically rather than through FKs.
    for target_type, table_name in [('profile','users'), ('club','clubs'), ('event','events'), ('post','posts'), ('comment','comments')]:
        ids = [key[0] for key in selected[table_name]]
        for start in range(0, len(ids), 400):
            report_ids = db.execute(select(m.Report.id).where(m.Report.target_type == target_type, m.Report.target_id.in_(ids[start:start+400]))).scalars().all()
            selected['reports'].update((x,) for x in report_ids)
    # Include moderation cases for reports discovered through polymorphic targets.
    report_ids = [key[0] for key in selected['reports']]
    for start in range(0, len(report_ids), 400):
        cases = db.execute(select(m.ModerationCase.id).where(m.ModerationCase.report_id.in_(report_ids[start:start+400]))).scalars().all()
        selected['moderation_cases'].update((x,) for x in cases)

    # Audit entries have no FK and can contain identifiers: erase matching entries.
    affected_ids = {key[0] for keys in selected.values() for key in keys if len(key) == 1}
    for start in range(0, len(affected_ids), 400):
        ids = list(affected_ids)[start:start+400]
        db.execute(delete(m.AuditEvent).where(or_(m.AuditEvent.actor_id.in_(ids), m.AuditEvent.target_id.in_(ids))))
        db.execute(delete(m.Notification).where(m.Notification.related_id.in_(ids)))

    # Foreign key order is static for this versioned schema, including join tables.
    for table in reversed(Base.metadata.sorted_tables):
        keys = selected[table.name]
        if not keys: continue
        pk = list(table.primary_key.columns)
        for start in range(0, len(keys), 300):
            chunk = list(keys)[start:start+300]
            condition = or_(*(and_(*(column == value for column, value in zip(pk, key))) for key in chunk))
            db.execute(delete(table).where(condition))
    # Non-identifying aggregate audit entry only; no actor or target ID retained.
    db.add(m.AuditEvent(actor_id='', action='account_deleted', target_type='account', target_id='', details=''))
    db.commit()
