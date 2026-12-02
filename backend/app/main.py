from contextlib import asynccontextmanager
from datetime import datetime, timezone
import logging
from fastapi import FastAPI, Depends, HTTPException, Query, Header, Response
from uuid import UUID
from fastapi.middleware.cors import CORSMiddleware
from sqlalchemy import func, or_
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session
from .config import settings
from .database import Base, engine, get_db
from . import models as m, schemas as s
from .security import current_user, hash_password, verify_password, make_token, blocked
from .rate_limit import limit
from .services.notifications import notify
from .services.post_operations import reserve
from .services.club_transfer import lock_participants, create_offer, resolve_offer
from .services.registrations import promote_waitlist

login_limit = limit("login", 10, 300)
register_limit = limit("register", 15, 3600)
deletion_limit = limit("delete", 5, 300)
DUMMY_PASSWORD_HASH = hash_password("unused-random-password")

@asynccontextmanager
async def lifespan(app: FastAPI):
    if settings.APP_ENV != 'development' and (settings.SECRET_KEY in ('dev-only-change-me', 'change-me-to-a-long-random-secret-in-production') or len(settings.SECRET_KEY) < 32):
        raise RuntimeError('Set a unique SECRET_KEY of at least 32 characters outside development')
    yield
app = FastAPI(title='SWOLO API', version='0.1.0', lifespan=lifespan)
app.add_middleware(CORSMiddleware, allow_origins=settings.CORS_ORIGINS.split(','), allow_credentials=False, allow_methods=['GET','POST','PUT','DELETE'], allow_headers=['Authorization','Content-Type','Idempotency-Key'])

def user_out(u):
    return {'id':u.id,'username':u.username,'display_name':u.display_name,'bio':u.bio,'location_general':u.location_general if not u.is_private and u.profile and u.profile.show_location else '', 'is_private':u.is_private}
def member(db, club_id, user_id):
    return db.query(m.ClubMembership).filter_by(club_id=club_id, user_id=user_id, status='active').first()
def club_out(db, c, user):
    membership = db.query(m.ClubMembership).filter_by(club_id=c.id,user_id=user.id).first()
    return {'id':c.id,'name':c.name,'username':c.username,'description':c.description,'location_general':c.location_general,'join_mode':c.join_mode,'is_private':c.is_private,'member_count':db.query(m.ClubMembership).filter_by(club_id=c.id,status='active').count(), 'membership':membership.role if membership and membership.status == 'active' else None, 'membership_status':membership.status if membership else None}
def event_visible(db, e, user):
    if e.deleted_at or blocked(db,e.organiser_id,user.id): return False
    if e.organiser_id == user.id or e.visibility == 'public': return True
    if e.visibility == 'club_only' and e.club_id:
        club=db.get(m.Club,e.club_id)
        return bool(club and not club.deleted_at and not blocked(db,club.owner_id,user.id) and member(db,e.club_id,user.id))
    return False
def event_out(db, e, user):
    r = db.query(m.Registration).filter_by(event_id=e.id,user_id=user.id).first()
    return {'id':e.id,'title':e.title,'description':e.description,'activity_category':e.activity_category,'location_general':e.location_general,'starts_at':e.starts_at.isoformat()+'Z','duration_minutes':e.duration_minutes,'max_attendance':e.max_attendance,'confirmed_count':db.query(m.Registration).filter_by(event_id=e.id,status='confirmed').count(),'registration':r.status if r else None,'organiser_id':e.organiser_id,'club_id':e.club_id,'is_cancelled':e.is_cancelled}
def post_visible(db, p, user):
    if p.deleted_at or blocked(db,p.author_id,user.id): return False
    if p.author_id == user.id: return True
    author = db.get(m.User,p.author_id)
    if not author or author.deleted_at or author.is_suspended: return False
    following = db.query(m.FollowRelationship).filter_by(follower_id=user.id,following_id=p.author_id,status='accepted').first()
    if p.club_id:
        club = db.get(m.Club,p.club_id)
        if not club or club.deleted_at or (club.is_private and not member(db,p.club_id,user.id)): return False
    if author.is_private and not following: return False
    return p.visibility == 'public' or (p.visibility == 'followers' and following is not None) or (p.visibility == 'club' and p.club_id and member(db,p.club_id,user.id) is not None)
def post_out(db, p):
    return {'id':p.id,'content':p.content,'post_type':p.post_type,'visibility':p.visibility,'club_id':p.club_id,'created_at':p.created_at.isoformat()+'Z','author':user_out(db.get(m.User,p.author_id)),'likes':db.query(m.PostReaction).filter_by(post_id=p.id,reaction='like').count()}
def save(db):
    try: db.commit()
    except IntegrityError:
        db.rollback(); raise HTTPException(409,'A conflicting record already exists')
@app.get('/health')
def health(): return {'status':'ok'}
@app.post('/v1/auth/register', status_code=201, dependencies=[Depends(register_limit)])
def register(body:s.Register, db:Session=Depends(get_db)):
    u=m.User(email=body.email.lower(),username=body.username,display_name=body.display_name.strip(),hashed_password=hash_password(body.password))
    u.profile=m.UserProfile(); u.preferences=m.UserPreferences(); db.add(u); save(db)
    return {'access_token':make_token(u),'token_type':'bearer','user':user_out(u)}
@app.post('/v1/auth/login', dependencies=[Depends(login_limit)])
def login(body:s.Login, db:Session=Depends(get_db)):
    u=db.query(m.User).filter_by(email=body.email.lower()).first()
    valid=verify_password(body.password,u.hashed_password if u else DUMMY_PASSWORD_HASH)
    if not u or not valid or u.deleted_at or u.is_suspended: raise HTTPException(401,'Invalid credentials')
    return {'access_token':make_token(u),'token_type':'bearer','user':user_out(u)}
@app.get('/v1/me')
def me(user:m.User=Depends(current_user)):
    result=user_out(user); result['location_general']=user.location_general
    result['show_location']=bool(user.profile and user.profile.show_location); result['restrict_discovery']=bool(user.profile and user.profile.restrict_discovery)
    return result
@app.put('/v1/me')
def update_me(body:s.ProfileUpdate,user:m.User=Depends(current_user),db:Session=Depends(get_db)):
    values=body.model_dump(exclude_unset=True)
    for key in ('display_name','bio','location_general','is_private'):
        if key in values: setattr(user,key,values[key])
    if not user.profile: user.profile=m.UserProfile()
    for key in ('show_location','restrict_discovery'):
        if key in values and values[key] is not None: setattr(user.profile,key,values[key])
    save(db)
    return me(user)
@app.get('/v1/categories')
def categories(db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    return [{'slug':x.slug,'name':x.name} for x in db.query(m.ActivityCategory).order_by(m.ActivityCategory.name).all()]
@app.get('/v1/people')
def people(q:str=Query(default='',max_length=100),db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    users=db.query(m.User).filter(m.User.deleted_at.is_(None),m.User.is_suspended==False, m.User.id!=user.id, or_(m.User.username.ilike('%'+q+'%'),m.User.display_name.ilike('%'+q+'%'))).limit(100).all()
    results=[]
    for u in users:
        if blocked(db,user.id,u.id) or (u.profile and u.profile.restrict_discovery): continue
        item=user_out(u)
        relation=db.query(m.FollowRelationship).filter_by(follower_id=user.id,following_id=u.id).first()
        item['following_status']=relation.status if relation else None
        results.append(item)
    return results
@app.post('/v1/people/{user_id}/follow')
def follow(user_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    target=db.get(m.User,user_id)
    if not target or target.deleted_at or target.is_suspended or user_id==user.id or blocked(db,user.id,user_id): raise HTTPException(404,'User not found')
    f=db.query(m.FollowRelationship).filter_by(follower_id=user.id,following_id=user_id).first()
    if not f:
        f=m.FollowRelationship(follower_id=user.id,following_id=user_id,status='pending' if target.is_private else 'accepted'); db.add(f)
        notify(db,target.id,user.id,'follow_request' if target.is_private else 'follow','Follow request' if target.is_private else 'New follower',f'{user.display_name} wants to follow you.' if target.is_private else f'{user.display_name} followed you.',user.id)
        save(db)
    return {'status':f.status}
@app.post('/v1/people/{user_id}/approve-follower')
def approve_follower(user_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    f=db.query(m.FollowRelationship).filter_by(follower_id=user_id,following_id=user.id,status='pending').first()
    if not f or blocked(db,user.id,user_id): raise HTTPException(404,'Request not found')
    f.status='accepted'; notify(db,user_id,user.id,'follow_approved','Follow request approved',f'{user.display_name} accepted your follow request.',user.id); save(db); return {'status':f.status}
@app.post('/v1/people/{user_id}/block')
def block_user(user_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    actor_id=user.id
    lock_participants(db,[actor_id,user_id])
    actor=db.get(m.User,actor_id); target=db.get(m.User,user_id)
    if not actor or actor.deleted_at or actor.is_suspended or actor_id==user_id or not target or target.deleted_at: raise HTTPException(404,'User not found')
    if not db.query(m.Block).filter_by(blocker_id=actor_id,blocked_id=user_id).first(): db.add(m.Block(blocker_id=actor_id,blocked_id=user_id))
    db.query(m.FollowRelationship).filter(or_((m.FollowRelationship.follower_id==actor_id)&(m.FollowRelationship.following_id==user_id),(m.FollowRelationship.follower_id==user_id)&(m.FollowRelationship.following_id==actor_id))).delete(synchronize_session=False)
    db.query(m.Notification).filter(m.Notification.notif_type.in_(['follow','follow_request','follow_approved']),or_((m.Notification.user_id==actor_id)&(m.Notification.related_id==user_id),(m.Notification.user_id==user_id)&(m.Notification.related_id==actor_id))).delete(synchronize_session=False)
    save(db); return {'status':'blocked'}
@app.get('/v1/clubs')
def clubs(q:str=Query(default='',max_length=100),db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    items=db.query(m.Club).filter(m.Club.deleted_at.is_(None),m.Club.name.ilike('%'+q+'%')).order_by(m.Club.created_at.desc()).limit(100).all()
    return [club_out(db,c,user) for c in items if not blocked(db,user.id,c.owner_id)]
@app.post('/v1/clubs',status_code=201)
def create_club(body:s.ClubCreate,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    c=m.Club(**body.model_dump(),owner_id=user.id); db.add(c)
    try: db.flush()
    except IntegrityError:
        db.rollback(); raise HTTPException(409,'A conflicting record already exists')
    db.add(m.ClubMembership(club_id=c.id,user_id=user.id,role='owner',status='active')); save(db); return club_out(db,c,user)
@app.post('/v1/clubs/{club_id}/join')
def join_club(club_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    c=db.get(m.Club,club_id)
    if not c or c.deleted_at or blocked(db,user.id,c.owner_id): raise HTTPException(404,'Club not found')
    membership=db.query(m.ClubMembership).filter_by(club_id=club_id,user_id=user.id).first()
    if membership and membership.status in ('suspended','removed'): raise HTTPException(403,'Membership unavailable')
    if not membership:
        membership=m.ClubMembership(club_id=club_id,user_id=user.id,status='active' if c.join_mode=='open' else 'pending'); db.add(membership)
        notify(db,c.owner_id,user.id,'club_join','Club membership',f'A member joined or requested to join {c.name}.',c.id)
        save(db)
    return {'status':membership.status}
@app.post('/v1/clubs/{club_id}/members/{user_id}/approve')
def approve_member(club_id:str,user_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    role=member(db,club_id,user.id)
    if not role or role.role not in ('owner','admin'): raise HTTPException(403,'Insufficient club permissions')
    candidate=db.query(m.ClubMembership).filter_by(club_id=club_id,user_id=user_id,status='pending').first()
    if not candidate or blocked(db,user.id,user_id): raise HTTPException(404,'Request not found')
    candidate.status='active'; club=db.get(m.Club,club_id); notify(db,user_id,user.id,'club_approved','Club membership approved',f'Your membership in {club.name} was approved.',club_id); save(db); return {'status':'active'}
@app.get('/v1/events')
def events(q:str=Query(default='',max_length=100),db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    items=db.query(m.Event).filter(m.Event.deleted_at.is_(None),m.Event.title.ilike('%'+q+'%')).order_by(m.Event.starts_at).limit(100).all()
    return [event_out(db,e,user) for e in items if event_visible(db,e,user)]
@app.post('/v1/events',status_code=201)
def create_event(body:s.EventCreate,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    if body.visibility=='club_only' and not body.club_id: raise HTTPException(422,'Club required')
    if body.club_id:
        role=member(db,body.club_id,user.id)
        if not role or role.role not in ('owner','admin','organiser'): raise HTTPException(403,'Insufficient club permissions')
        club=db.get(m.Club,body.club_id)
        if not club or club.deleted_at or (club.is_private and body.visibility!='club_only'): raise HTTPException(422,'Private club events must be club-only')
    values=body.model_dump(); dt=values['starts_at']
    if dt.tzinfo is None: raise HTTPException(422,'starts_at must include a timezone')
    values['starts_at']=dt.astimezone(timezone.utc).replace(tzinfo=None)
    e=m.Event(**values,organiser_id=user.id); db.add(e); save(db); return event_out(db,e,user)
@app.post('/v1/events/{event_id}/register')
def register_event(event_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    # SQLite's write lock must be acquired before counting; PostgreSQL locks the event row.
    if db.bind.dialect.name == 'sqlite':
        db.rollback(); db.connection().exec_driver_sql('BEGIN IMMEDIATE')
    e=db.query(m.Event).filter_by(id=event_id).with_for_update().first()
    if not e or not event_visible(db,e,user): raise HTTPException(404,'Event not found')
    if e.is_cancelled or e.starts_at<=datetime.utcnow() or (e.registration_deadline and e.registration_deadline<=datetime.utcnow()): raise HTTPException(409,'Registration is closed')
    if e.price_pence: raise HTTPException(409,'Paid registration is not supported')
    r=db.query(m.Registration).filter_by(event_id=event_id,user_id=user.id).first()
    if r and r.status in ('confirmed','waitlisted'): return {'status':r.status}
    count=db.query(m.Registration).filter_by(event_id=event_id,status='confirmed').count()
    status='waitlisted' if e.max_attendance is not None and count>=e.max_attendance else 'confirmed'
    if r: r.status=status; r.created_at=datetime.utcnow()
    else: r=m.Registration(event_id=event_id,user_id=user.id,status=status); db.add(r)
    save(db); return {'status':status}
@app.get('/v1/posts')
def posts(db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    items=db.query(m.Post).filter(m.Post.deleted_at.is_(None)).order_by(m.Post.created_at.desc()).limit(100).all()
    return [post_out(db,p) for p in items if post_visible(db,p,user)]
@app.post('/v1/posts',status_code=201, responses={200:{'description':'Existing post returned for an idempotent replay'},409:{'description':'Idempotency key used with different content'},410:{'description':'Original post no longer available'}})
def create_post(body:s.PostCreate,response:Response,idempotency_key:UUID | None=Header(default=None,alias='Idempotency-Key'),db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    """Optionally use an account-scoped UUID Idempotency-Key to retry the same
    text post. The first successful request returns 201; replays return the same
    post ID with 200. Different payloads return 409 and removed posts return 410.
    The ledger is retained until account deletion. Requests without a key remain
    non-idempotent for compatibility. Only successful creations consume a key.
    """
    if not body.content.strip(): raise HTTPException(422,'Content required')
    record=None
    if idempotency_key is not None:
        record,existing=reserve(db,user.id,str(idempotency_key),body.model_dump())
        if existing:
            response.status_code=200
            return post_out(db,existing)
    if body.visibility=='club' and not body.club_id: raise HTTPException(422,'Club required')
    if body.club_id and not member(db,body.club_id,user.id): raise HTTPException(403,'Club membership required')
    p=m.Post(**body.model_dump(),author_id=user.id); db.add(p); db.flush()
    if record: record.post_id=p.id
    save(db); return post_out(db,p)
@app.post('/v1/posts/{post_id}/like')
def like(post_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    p=db.get(m.Post,post_id)
    if not p or not post_visible(db,p,user): raise HTTPException(404,'Post not found')
    if not db.query(m.PostReaction).filter_by(post_id=post_id,user_id=user.id,reaction='like').first(): db.add(m.PostReaction(post_id=post_id,user_id=user.id,reaction='like')); save(db)
    return post_out(db,p)
@app.get('/v1/posts/{post_id}/comments')
def comments(post_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    p=db.get(m.Post,post_id)
    if not p or not post_visible(db,p,user): raise HTTPException(404,'Post not found')
    rows=db.query(m.Comment).filter_by(post_id=post_id,deleted_at=None).order_by(m.Comment.created_at).limit(100).all()
    return [{'id':c.id,'content':c.content,'author':user_out(db.get(m.User,c.author_id))} for c in rows if not blocked(db,user.id,c.author_id)]
@app.post('/v1/posts/{post_id}/comments',status_code=201)
def add_comment(post_id:str,body:s.CommentCreate,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    p=db.get(m.Post,post_id)
    if not p or not post_visible(db,p,user): raise HTTPException(404,'Post not found')
    if not body.content.strip(): raise HTTPException(422,'Content required')
    c=m.Comment(post_id=post_id,author_id=user.id,content=body.content); db.add(c); save(db); return {'id':c.id,'content':c.content,'author':user_out(user)}
@app.post('/v1/reports',status_code=201)
def report(body:s.ReportCreate,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    target_class = {'post':m.Post,'comment':m.Comment,'profile':m.User,'club':m.Club,'event':m.Event}[body.target_type]
    target = db.get(target_class,body.target_id)
    if not target: raise HTTPException(404,'Target not found')
    if body.target_type == 'post' and not post_visible(db,target,user): raise HTTPException(404,'Target not found')
    if body.target_type == 'comment':
        post=db.get(m.Post,target.post_id)
        if target.deleted_at or not post or not post_visible(db,post,user) or blocked(db,user.id,target.author_id): raise HTTPException(404,'Target not found')
    if body.target_type == 'event' and not event_visible(db,target,user): raise HTTPException(404,'Target not found')
    r=m.Report(**body.model_dump(),reporter_id=user.id); db.add(r); save(db); return {'id':r.id,'status':r.status}
@app.get('/v1/me/registrations', response_model=list[s.RegistrationView])
def my_registrations(offset:int=Query(default=0,ge=0,le=100000),db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    """List the caller's active bookings, redacting inaccessible event details."""
    rows=db.query(m.Registration).filter(m.Registration.user_id==user.id,m.Registration.status.in_(['confirmed','waitlisted'])).order_by(m.Registration.created_at.desc(),m.Registration.id.desc()).offset(offset).limit(100).all()
    result=[]
    for r in rows:
        event=db.get(m.Event,r.event_id)
        visible=event and event_visible(db,event,user)
        result.append({'event_id':r.event_id,'status':r.status,'title':event.title if visible else 'Unavailable event','starts_at':event.starts_at.isoformat()+'Z' if visible else None,'details_available':bool(visible)})
    return result

@app.delete('/v1/events/{event_id}/registration')
def cancel_registration(event_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    if db.bind.dialect.name == 'sqlite':
        db.rollback(); db.connection().exec_driver_sql('BEGIN IMMEDIATE')
    e=db.query(m.Event).filter_by(id=event_id).with_for_update().first()
    # Holders must be able to cancel even when a block or visibility change
    # makes event details unavailable. This response reveals no event details.
    if not e: raise HTTPException(404,'Registration not found')
    r=db.query(m.Registration).filter_by(event_id=event_id,user_id=user.id).first()
    if not r or r.status not in ('confirmed','waitlisted'): raise HTTPException(404,'Registration not found')
    was_confirmed=r.status=='confirmed'; r.status='cancelled'; db.flush()
    if was_confirmed: promote_waitlist(db,e,user.id)
    save(db); return {'status':'cancelled'}

def staff_user(user:m.User=Depends(current_user)):
    if not user.is_staff or user.staff_role not in ('moderator','admin'): raise HTTPException(403,'Staff access required')
    return user
@app.get('/v1/admin/reports')
def admin_reports(db:Session=Depends(get_db),user:m.User=Depends(staff_user)):
    rows=db.query(m.Report).order_by(m.Report.created_at.desc()).limit(100).all()
    return [{'id':r.id,'target_type':r.target_type,'target_id':r.target_id,'category':r.category,'details':r.details,'status':r.status} for r in rows]
@app.post('/v1/admin/reports/{report_id}/resolve')
def resolve_report(report_id:str,db:Session=Depends(get_db),user:m.User=Depends(staff_user)):
    r=db.get(m.Report,report_id)
    if not r: raise HTTPException(404,'Report not found')
    if r.status=='resolved': raise HTTPException(409,'Report already resolved')
    r.status='resolved'; db.add(m.ModerationCase(report_id=r.id,action='resolved',decided_by=user.id)); db.add(m.AuditEvent(actor_id=user.id,action='report_resolved',target_type='report',target_id=r.id)); save(db)
    return {'status':'resolved'}

from pathlib import Path
from fastapi.responses import FileResponse
@app.get('/admin', include_in_schema=False)
def admin_page():
    return FileResponse(Path(__file__).resolve().parents[2] / 'admin' / 'index.html', headers={'Cache-Control':'no-store', 'X-Content-Type-Options':'nosniff'})

from .services.account_deletion import deletion_summary, erase_account, DeletionBlocked
@app.get('/v1/me/deletion-summary')
def account_deletion_summary(user:m.User=Depends(current_user),db:Session=Depends(get_db)):
    return deletion_summary(db,user.id)
@app.post('/v1/me/delete', dependencies=[Depends(deletion_limit)])
def account_delete(body:s.DeleteAccount,user:m.User=Depends(current_user),db:Session=Depends(get_db)):
    user_id=user.id
    if not verify_password(body.password,user.hashed_password): raise HTTPException(401,'Incorrect password')
    # SQLite serialises writes; PostgreSQL locks the user and registration event rows.
    if db.bind.dialect.name == 'sqlite':
        db.rollback(); db.connection().exec_driver_sql('BEGIN IMMEDIATE')
    else:
        db.query(m.User).filter_by(id=user_id).with_for_update().first()
    try:
        erase_account(db,user_id)
    except DeletionBlocked as exc:
        db.rollback(); raise HTTPException(409,str(exc))
    except IntegrityError:
        db.rollback(); raise HTTPException(409,'Account deletion could not be completed; no changes were saved')
    return {'status':'deleted'}
@app.get('/delete-account', include_in_schema=False)
def delete_account_page():
    return FileResponse(Path(__file__).resolve().parents[2] / 'admin' / 'delete-account.html', headers={'Cache-Control':'no-store', 'X-Content-Type-Options':'nosniff', 'Referrer-Policy':'no-referrer'})
@app.delete('/v1/people/{user_id}/follow')
def unfollow(user_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    relation=db.query(m.FollowRelationship).filter_by(follower_id=user.id,following_id=user_id).first()
    if not relation: raise HTTPException(404,'Follow not found')
    db.delete(relation); save(db); return {'status':'removed'}
@app.get('/v1/follow-requests')
def follow_requests(db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    relations=db.query(m.FollowRelationship).filter_by(following_id=user.id,status='pending').order_by(m.FollowRelationship.created_at).limit(100).all()
    users=[db.get(m.User,r.follower_id) for r in relations]
    return [user_out(u) for u in users if u and not u.deleted_at and not u.is_suspended and not blocked(db,user.id,u.id)]
@app.get('/v1/blocks')
def block_list(db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    rows=db.query(m.Block).filter_by(blocker_id=user.id).order_by(m.Block.created_at).limit(100).all()
    return [user_out(target) for r in rows if (target:=db.get(m.User,r.blocked_id)) and not target.deleted_at]
@app.delete('/v1/people/{user_id}/block')
def unblock_user(user_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    item=db.query(m.Block).filter_by(blocker_id=user.id,blocked_id=user_id).first()
    if not item: raise HTTPException(404,'Block not found')
    db.delete(item); save(db); return {'status':'unblocked'}
@app.get('/v1/notifications')
def list_notifications(db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    items=db.query(m.Notification).filter_by(user_id=user.id).order_by(m.Notification.created_at.desc(),m.Notification.id.desc()).limit(100).all()
    return [{'id':x.id,'type':x.notif_type,'title':x.title,'body':x.body,'related_id':x.related_id,'is_read':x.is_read,'created_at':x.created_at.isoformat()+'Z'} for x in items]
@app.post('/v1/notifications/{notification_id}/read')
def read_notification(notification_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    item=db.query(m.Notification).filter_by(id=notification_id,user_id=user.id).first()
    if not item: raise HTTPException(404,'Notification not found')
    item.is_read=True; save(db); return {'status':'read'}
@app.get('/v1/clubs/{club_id}/requests')
def club_requests(club_id:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    club=db.get(m.Club,club_id)
    role=member(db,club_id,user.id)
    if not club or club.deleted_at or not role or role.role not in ('owner','admin'): raise HTTPException(403,'Insufficient club permissions')
    rows=db.query(m.ClubMembership).filter_by(club_id=club_id,status='pending').order_by(m.ClubMembership.joined_at).limit(100).all()
    users=[db.get(m.User,r.user_id) for r in rows]
    return [user_out(u) for u in users if u and not u.deleted_at and not u.is_suspended and not blocked(db,user.id,u.id)]

@app.get('/v1/clubs/{club_id}/members')
def club_members(club_id:str,offset:int=Query(default=0,ge=0,le=100000),db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    club=db.get(m.Club,club_id)
    role=member(db,club_id,user.id)
    if not club or club.deleted_at or club.owner_id != user.id or not role or role.role != 'owner':
        raise HTTPException(404,'Club not found')
    rows=db.query(m.ClubMembership).filter_by(club_id=club_id,status='active').order_by(m.ClubMembership.joined_at,m.ClubMembership.id).offset(offset).limit(100).all()
    result=[]
    for row in rows:
        u=db.get(m.User,row.user_id)
        if u and not u.deleted_at and not u.is_suspended and not blocked(db,user.id,u.id):
            result.append({'id':u.id,'username':u.username,'display_name':u.display_name,'role':row.role})
    return result

def transfer_out(db, offer):
    club=db.get(m.Club,offer.club_id)
    return {'id':offer.id,'club_id':offer.club_id,'club_name':club.name if club else '', 'offered_by':offer.offered_by,'candidate_id':offer.candidate_id,'status':offer.status,'created_at':offer.created_at.isoformat()+'Z'}

@app.post('/v1/clubs/{club_id}/ownership-offers',status_code=201)
def offer_ownership(club_id:str,body:s.ClubTransferCreate,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    """Offer ownership to an active member. The member must explicitly accept.
    Club events do not transfer their organiser; deleting the old organiser's
    account may still delete their events and their own content.
    """
    offer=create_offer(db,user.id,club_id,body.candidate_id)
    return transfer_out(db,offer)

@app.get('/v1/me/ownership-offers')
def ownership_offers(db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    offers=db.query(m.ClubOwnershipTransfer).filter(m.ClubOwnershipTransfer.status=='pending',or_(m.ClubOwnershipTransfer.offered_by==user.id,m.ClubOwnershipTransfer.candidate_id==user.id)).order_by(m.ClubOwnershipTransfer.created_at,m.ClubOwnershipTransfer.id).limit(100).all()
    # An offer from a blocked party is retained for cancellation/decline, not acceptance.
    return [transfer_out(db,o) for o in offers if db.get(m.Club,o.club_id) and not db.get(m.Club,o.club_id).deleted_at]

@app.post('/v1/ownership-offers/{offer_id}/{action}')
def act_on_ownership_offer(offer_id:str,action:str,db:Session=Depends(get_db),user:m.User=Depends(current_user)):
    if action not in ('accept','decline','cancel'): raise HTTPException(404,'Action not found')
    return transfer_out(db,resolve_offer(db,offer_id,user.id,action))
