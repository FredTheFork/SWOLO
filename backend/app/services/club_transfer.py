"""Consent-based club handover. Changes are online and server-authoritative."""
from datetime import datetime
from fastapi import HTTPException
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session
from .. import models as m
from ..security import blocked
from .notifications import notify

def lock_participants(db: Session, user_ids: list[str]) -> None:
    """Serialize changes involving a block and handover, in deterministic order.

    SQLite needs a write reservation before reading the state. PostgreSQL locks
    both user rows first and then the club. Other membership mutation endpoints
    must use this same ordering when introduced.
    """
    if db.bind.dialect.name == 'sqlite':
        db.rollback()
        db.connection().exec_driver_sql('BEGIN IMMEDIATE')
    else:
        db.query(m.User).filter(m.User.id.in_(sorted(set(user_ids)))).order_by(m.User.id).populate_existing().with_for_update().all()

def active_user(db: Session, user_id: str):
    u = db.get(m.User, user_id)
    return u if u and not u.deleted_at and not u.is_suspended else None

def active_membership(db: Session, club_id: str, user_id: str):
    return db.query(m.ClubMembership).filter_by(club_id=club_id,user_id=user_id,status='active').first()

def create_offer(db: Session, actor_id: str, club_id: str, candidate_id: str):
    lock_participants(db, [actor_id,candidate_id])
    club = db.query(m.Club).filter_by(id=club_id).with_for_update().first()
    if not club or club.deleted_at: raise HTTPException(404,'Club not found')
    owner = active_membership(db,club_id,actor_id)
    if not active_user(db,actor_id) or club.owner_id != actor_id or not owner or owner.role != 'owner':
        raise HTTPException(403,'Only the active club owner can offer ownership')
    candidate = active_membership(db,club_id,candidate_id)
    if actor_id == candidate_id or not candidate or not active_user(db,candidate_id) or blocked(db,actor_id,candidate_id):
        raise HTTPException(422,'Choose an eligible active club member')
    if db.query(m.ClubOwnershipTransfer).filter_by(club_id=club_id,status='pending').first():
        raise HTTPException(409,'A pending ownership offer already exists')
    offer=m.ClubOwnershipTransfer(club_id=club_id,offered_by=actor_id,candidate_id=candidate_id,status='pending')
    db.add(offer)
    try: db.flush()
    except IntegrityError:
        db.rollback(); raise HTTPException(409,'A pending ownership offer already exists')
    notify(db,candidate_id,actor_id,'club_transfer_offer','Club ownership offer',f'You have been offered ownership of {club.name}. Review the responsibilities before accepting.',club.id)
    db.add(m.AuditEvent(actor_id=actor_id,action='club_transfer_offered',target_type='club',target_id=club.id,details=''))
    try: db.commit()
    except IntegrityError:
        db.rollback(); raise HTTPException(409,'A pending ownership offer already exists')
    return offer

def get_offer_for_actor(db: Session, offer_id: str, actor_id: str):
    offer=db.get(m.ClubOwnershipTransfer,offer_id)
    if not offer or actor_id not in (offer.offered_by,offer.candidate_id): raise HTTPException(404,'Offer not found')
    return offer

def resolve_offer(db: Session, offer_id: str, actor_id: str, action: str):
    initial=get_offer_for_actor(db,offer_id,actor_id)
    source_id, candidate_id, club_id = initial.offered_by, initial.candidate_id, initial.club_id
    lock_participants(db,[source_id,candidate_id])
    club=db.query(m.Club).filter_by(id=club_id).with_for_update().first()
    offer=db.query(m.ClubOwnershipTransfer).filter_by(id=offer_id).populate_existing().first()
    if not offer or not club or club.deleted_at or actor_id not in (offer.offered_by,offer.candidate_id):
        raise HTTPException(404,'Offer not found')
    if offer.status != 'pending': raise HTTPException(409,'Offer is no longer pending')
    if action == 'cancel':
        if actor_id != offer.offered_by: raise HTTPException(403,'Only the offering owner can cancel')
        offer.status='cancelled'
    elif action == 'decline':
        if actor_id != offer.candidate_id: raise HTTPException(403,'Only the invited member can decline')
        offer.status='declined'
    elif action == 'accept':
        if actor_id != offer.candidate_id: raise HTTPException(403,'Only the invited member can accept')
        old=active_membership(db,club.id,offer.offered_by)
        new=active_membership(db,club.id,offer.candidate_id)
        if (club.owner_id != offer.offered_by or not old or old.role != 'owner' or not new or
            not active_user(db,offer.offered_by) or not active_user(db,offer.candidate_id) or
            blocked(db,offer.offered_by,offer.candidate_id)):
            raise HTTPException(409,'The offer is no longer eligible for acceptance')
        old.role='member'; new.role='owner'; club.owner_id=offer.candidate_id; offer.status='accepted'
        notify(db,offer.offered_by,actor_id,'club_transfer_accepted','Club ownership transferred',f'An invited member accepted ownership of {club.name}.',club.id)
    else: raise ValueError('Invalid transfer action')
    offer.resolved_at=datetime.utcnow()
    db.add(m.AuditEvent(actor_id=actor_id,action='club_transfer_'+offer.status,target_type='club',target_id=club.id,details=''))
    db.commit()
    return offer
