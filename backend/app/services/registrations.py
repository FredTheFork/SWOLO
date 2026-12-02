"""Server-authoritative waitlist promotion, called with the event row locked."""
from datetime import datetime
from sqlalchemy.orm import Session
from .. import models as m
from ..security import blocked
from .notifications import notify


def eligible_for_promotion(db: Session, event: m.Event, user: m.User | None) -> bool:
    if not user or user.deleted_at or user.is_suspended:
        return False
    if blocked(db, event.organiser_id, user.id):
        return False
    if event.visibility == 'club_only':
        club = db.get(m.Club, event.club_id) if event.club_id else None
        if not club or club.deleted_at or blocked(db, club.owner_id, user.id):
            return False
        membership = db.query(m.ClubMembership).filter_by(club_id=club.id, user_id=user.id, status='active').first()
        if not membership:
            return False
    return True


def promote_waitlist(db: Session, event: m.Event, actor_id: str, exclude_user_ids=()) -> m.Registration | None:
    """Promote the earliest eligible waiting user, preserving FIFO among eligible users.

    The caller holds the event write lock and commits the transaction. Ineligible
    entries remain waitlisted, so they can become eligible again; this is not a
    cancellation or a promise that a place will become available.
    """
    now = datetime.utcnow()
    if (event.deleted_at or event.is_cancelled or event.starts_at <= now or
        (event.registration_deadline and event.registration_deadline <= now) or event.price_pence):
        return None
    # Defensive capacity check also supports callers releasing a place during deletion.
    db.flush()
    count = db.query(m.Registration).filter_by(event_id=event.id, status='confirmed').count()
    if event.max_attendance is not None and count >= event.max_attendance:
        return None
    for entry in db.query(m.Registration).filter_by(event_id=event.id, status='waitlisted').order_by(m.Registration.created_at, m.Registration.id).yield_per(100):
        if entry.user_id in exclude_user_ids:
            continue
        if not eligible_for_promotion(db, event, db.get(m.User, entry.user_id)):
            continue
        entry.status = 'confirmed'
        notify(db,entry.user_id,actor_id,'event_waitlist','Event place available',f'Your registration for {event.title} is confirmed.',event.id)
        return entry
    return None
