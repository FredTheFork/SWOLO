import os
os.environ['DATABASE_URL'] = 'sqlite:///./test_swolo.db'
os.environ['SECRET_KEY'] = 'test-secret-not-for-production'
from fastapi.testclient import TestClient
from app.database import Base, engine
from app.main import app
import pytest

@pytest.fixture
def client():
    Base.metadata.drop_all(engine)
    Base.metadata.create_all(engine)
    with TestClient(app) as c:
        yield c
    Base.metadata.drop_all(engine)

def register(c, name):
    r=c.post('/v1/auth/register',json={'email':name+'@example.com','username':name,'display_name':name,'password':'long-password-123'})
    assert r.status_code==201, r.text
    data=r.json(); return data['user']['id'],{'Authorization':'Bearer '+data['access_token']}

def test_auth_profile_and_privacy(client):
    uid,h=register(client,'alice')
    assert client.post('/v1/auth/login',json={'email':'alice@example.com','password':'wrong'}).status_code==401
    assert client.get('/v1/me').status_code==401
    assert client.put('/v1/me',headers=h,json={'display_name':'Alice','bio':'Hello','location_general':'London','is_private':True}).status_code==200
    bid,b=register(client,'bobby')
    assert client.post(f'/v1/people/{uid}/follow',headers=b).json()['status']=='pending'
    assert client.post(f'/v1/people/{bid}/approve-follower',headers=h).json()['status']=='accepted'
    assert client.post(f'/v1/people/{bid}/block',headers=h).status_code==200
    assert client.post(f'/v1/people/{uid}/follow',headers=b).status_code==404

def test_club_event_capacity_waitlist(client):
    _,a=register(client,'alice'); bid,b=register(client,'bobby'); _,c=register(client,'carol')
    club=client.post('/v1/clubs',headers=a,json={'name':'Running group','username':'run_group','join_mode':'approval','is_private':True}).json()
    assert client.post(f"/v1/clubs/{club['id']}/join",headers=b).json()['status']=='pending'
    assert client.post(f"/v1/clubs/{club['id']}/members/{bid}/approve",headers=c).status_code==403
    assert client.post(f"/v1/clubs/{club['id']}/members/{bid}/approve",headers=a).status_code==200
    event={'title':'Saturday run','starts_at':'2099-01-01T10:00:00Z','max_attendance':1,'club_id':club['id'],'visibility':'club_only'}
    assert client.post('/v1/events',headers=b,json=event).status_code==403
    eid=client.post('/v1/events',headers=a,json=event).json()['id']
    assert client.post(f'/v1/events/{eid}/register',headers=c).status_code==404
    assert client.post(f'/v1/events/{eid}/register',headers=b).json()['status']=='confirmed'
    assert client.post(f'/v1/events/{eid}/register',headers=a).json()['status']=='waitlisted'
    assert client.delete(f'/v1/events/{eid}/registration',headers=b).json()['status']=='cancelled'
    assert client.get('/v1/events',headers=a).json()[0]['registration']=='confirmed'

def test_cancelled_event_status_and_registration_contract(client):
    """The cancelled state is displayed without preventing holders from cancelling."""
    from app.database import SessionLocal
    from app.models import Event

    _, owner = register(client, 'owner')
    _, holder = register(client, 'holder')
    _, other = register(client, 'other')
    event = client.post('/v1/events', headers=owner, json={'title': 'Community event', 'starts_at': '2099-01-01T10:00:00Z'}).json()
    event_id = event['id']
    assert client.post(f'/v1/events/{event_id}/register', headers=holder).json()['status'] == 'confirmed'
    with SessionLocal() as db:
        db.get(Event, event_id).is_cancelled = True
        db.commit()
    listed = client.get('/v1/events', headers=holder).json()[0]
    assert listed['is_cancelled'] is True and listed['registration'] == 'confirmed'
    assert client.post(f'/v1/events/{event_id}/register', headers=other).status_code == 409
    assert client.delete(f'/v1/events/{event_id}/registration', headers=holder).json()['status'] == 'cancelled'

def test_post_permissions_and_block(client):
    aid,a=register(client,'alice'); bid,b=register(client,'bobby')
    p=client.post('/v1/posts',headers=a,json={'content':'Hello community','visibility':'followers'}).json()
    assert client.get('/v1/posts',headers=b).json()==[]
    assert client.post(f"/v1/posts/{p['id']}/like",headers=b).status_code==404
    client.post(f'/v1/people/{aid}/follow',headers=b)
    assert len(client.get('/v1/posts',headers=b).json())==1
    assert client.post(f"/v1/posts/{p['id']}/comments",headers=b,json={'content':'Welcome'}).status_code==201
    client.post(f'/v1/people/{bid}/block',headers=a)
    assert client.get('/v1/posts',headers=b).json()==[]
    assert client.get(f"/v1/posts/{p['id']}/comments",headers=b).status_code==404

def test_admin_requires_staff_and_audits(client):
    from app.database import SessionLocal
    from app.models import User, AuditEvent
    admin, ah=register(client,'admin'); _, h=register(client,'alice')
    report=client.post('/v1/reports',headers=h,json={'target_type':'profile','target_id':admin,'category':'harassment'}).json()
    assert client.get('/v1/admin/reports',headers=h).status_code==403
    with SessionLocal() as db:
        u=db.get(User,admin); u.is_staff=True; u.staff_role='moderator'; db.commit()
    assert client.get('/v1/admin/reports',headers=ah).json()[0]['id']==report['id']
    assert client.post('/v1/admin/reports/'+report['id']+'/resolve',headers=ah).json()['status']=='resolved'
    with SessionLocal() as db: assert db.query(AuditEvent).filter_by(action='report_resolved').count()==1

def test_concurrent_registration_does_not_oversell(client):
    from concurrent.futures import ThreadPoolExecutor
    _, owner=register(client,'owner'); _, one=register(client,'first'); _, two=register(client,'second')
    e=client.post('/v1/events',headers=owner,json={'title':'Capacity one','starts_at':'2099-01-01T10:00:00Z','max_attendance':1}).json()
    def attempt(headers): return client.post(f"/v1/events/{e['id']}/register",headers=headers)
    with ThreadPoolExecutor(max_workers=2) as pool: results=list(pool.map(attempt,[one,two]))
    assert all(r.status_code==200 for r in results), [r.text for r in results]
    assert sorted(r.json()['status'] for r in results)==['confirmed','waitlisted']

def test_private_club_content_and_report_visibility(client):
    aid,a=register(client,'alice'); bid,b=register(client,'bobby')
    club=client.post('/v1/clubs',headers=a,json={'name':'Private club','username':'private_club','is_private':True,'join_mode':'approval'}).json()
    p=client.post('/v1/posts',headers=a,json={'content':'Members only','club_id':club['id']}).json()
    assert client.get('/v1/posts',headers=b).json()==[]
    assert client.post('/v1/reports',headers=b,json={'target_type':'post','target_id':p['id'],'category':'spam'}).status_code==404
    client.post(f"/v1/clubs/{club['id']}/join",headers=b)
    client.post(f"/v1/clubs/{club['id']}/members/{bid}/approve",headers=a)
    assert len(client.get('/v1/posts',headers=b).json())==1
    assert client.post('/v1/reports',headers=b,json={'target_type':'post','target_id':p['id'],'category':'spam'}).status_code==201

def test_duplicate_club_username_is_conflict(client):
    _,h=register(client,'alice')
    body={'name':'Club','username':'club_name'}
    assert client.post('/v1/clubs',headers=h,json=body).status_code==201
    assert client.post('/v1/clubs',headers=h,json=body).status_code==409

def test_deletion_removes_account_content_and_revokes_tokens(client):
    from app.database import SessionLocal
    from app.models import User, Club, Event, Post, Comment, AuditEvent
    aid,a=register(client,'alice'); bid,b=register(client,'bobby')
    club=client.post('/v1/clubs',headers=a,json={'name':'Community','username':'community'}).json()
    client.post(f"/v1/clubs/{club['id']}/join",headers=b)
    ownpost=client.post('/v1/posts',headers=a,json={'content':'hello'}).json()
    otherpost=client.post('/v1/posts',headers=b,json={'content':'club moment','club_id':club['id']}).json()
    client.post(f"/v1/posts/{ownpost['id']}/comments",headers=b,json={'content':'Hello'})
    event=client.post('/v1/events',headers=a,json={'title':'Run','starts_at':'2099-01-01T10:00:00Z','club_id':club['id']}).json()
    client.post(f"/v1/events/{event['id']}/register",headers=b)
    assert client.get('/v1/me/deletion-summary',headers=a).json()['owned_clubs']==1
    assert client.post('/v1/me/delete',headers=a,json={'password':'wrong','confirmation':'DELETE'}).status_code==401
    assert client.post('/v1/me/delete',headers=a,json={'password':'long-password-123','confirmation':'wrong'}).status_code==422
    result=client.post('/v1/me/delete',headers=a,json={'password':'long-password-123','confirmation':'DELETE'})
    assert result.status_code==200, result.text
    assert client.get('/v1/me',headers=a).status_code==401
    assert client.post('/v1/auth/login',json={'email':'alice@example.com','password':'long-password-123'}).status_code==401
    with SessionLocal() as db:
        assert db.get(User,aid) is None and db.get(User,bid) is not None
        assert db.get(Club,club['id']) is None and db.get(Event,event['id']) is None
        assert db.get(Post,ownpost['id']) is None and db.get(Post,otherpost['id']) is None
        assert db.query(Comment).count()==0
        assert db.query(AuditEvent).filter_by(action='account_deleted',actor_id='',target_id='').count()==1
    register(client,'alice')

def test_deletion_promotes_waitlist_and_rejects_external_media(client):
    from app.database import SessionLocal
    from app.models import User
    _,owner=register(client,'owner'); one_id,one=register(client,'first'); _,two=register(client,'second')
    e=client.post('/v1/events',headers=owner,json={'title':'Run','starts_at':'2099-01-01T10:00:00Z','max_attendance':1}).json()
    client.post(f"/v1/events/{e['id']}/register",headers=one)
    client.post(f"/v1/events/{e['id']}/register",headers=two)
    with SessionLocal() as db:
        user=db.get(User,one_id); user.avatar_url='https://example.com/file'; db.commit()
    assert client.post('/v1/me/delete',headers=one,json={'password':'long-password-123','confirmation':'DELETE'}).status_code==409
    assert client.get('/v1/me',headers=one).status_code==200
    with SessionLocal() as db:
        user=db.get(User,one_id); user.avatar_url=''; db.commit()
    result=client.post('/v1/me/delete',headers=one,json={'password':'long-password-123','confirmation':'DELETE'})
    assert result.status_code==200, result.text
    assert client.get('/v1/events',headers=two).json()[0]['registration']=='confirmed'

def test_profile_location_and_discovery_are_opt_in(client):
    aid,a=register(client,'alice'); _,b=register(client,'bobby')
    payload={'display_name':'Alice','location_general':'London','bio':'','is_private':False}
    client.put('/v1/me',headers=a,json=payload)
    assert client.get('/v1/me',headers=a).json()['location_general']=='London'
    assert client.get('/v1/people',headers=b).json()[0]['location_general']==''
    payload.update(show_location=True,restrict_discovery=False)
    client.put('/v1/me',headers=a,json=payload)
    assert client.get('/v1/people',headers=b).json()[0]['location_general']=='London'
    payload.update(is_private=True,restrict_discovery=True)
    client.put('/v1/me',headers=a,json=payload)
    assert client.get('/v1/people',headers=b).json()==[]
    assert client.get('/v1/me',headers=a).json()['location_general']=='London'

def test_follow_requests_and_unblock(client):
    aid,a=register(client,'alice'); bid,b=register(client,'bobby')
    client.put('/v1/me',headers=a,json={'display_name':'Alice','is_private':True})
    assert client.post(f'/v1/people/{aid}/follow',headers=b).json()['status']=='pending'
    assert client.get('/v1/follow-requests',headers=a).json()[0]['id']==bid
    assert client.post(f'/v1/people/{bid}/approve-follower',headers=a).json()['status']=='accepted'
    assert client.get('/v1/follow-requests',headers=a).json()==[]
    assert client.get('/v1/people',headers=b).json()[0]['following_status']=='accepted'
    assert client.delete(f'/v1/people/{aid}/follow',headers=b).json()['status']=='removed'
    client.post(f'/v1/people/{bid}/block',headers=a)
    assert client.get('/v1/blocks',headers=a).json()[0]['id']==bid
    assert client.delete(f'/v1/people/{aid}/block',headers=b).status_code==404
    assert client.delete(f'/v1/people/{bid}/block',headers=a).json()['status']=='unblocked'
    assert client.get('/v1/blocks',headers=a).json()==[]

def test_auth_rate_limit_and_expiry(client, monkeypatch):
    import app.rate_limit as limiter
    monkeypatch.setattr(limiter.time, 'time', lambda: 300000.0)
    payload={'email':'nobody@example.com','password':'incorrect-password'}
    for _ in range(10):
        assert client.post('/v1/auth/login',json=payload).status_code==401
    limited=client.post('/v1/auth/login',json=payload)
    assert limited.status_code==429 and limited.headers['retry-after']=='300'
    monkeypatch.setattr(limiter.time, 'time', lambda: 300301.0)
    assert client.post('/v1/auth/login',json=payload).status_code==401

def test_delete_reply_tree_and_polymorphic_reports(client):
    from app.database import SessionLocal
    from app.models import Comment, Report, ModerationCase, AuditEvent
    aid,a=register(client,'alice'); bid,b=register(client,'bobby')
    post=client.post('/v1/posts',headers=b,json={'content':'Conversation'}).json()
    comment=client.post(f"/v1/posts/{post['id']}/comments",headers=a,json={'content':'Hello'}).json()
    with SessionLocal() as db:
        reply=Comment(post_id=post['id'],author_id=bid,parent_id=comment['id'],content='Reply')
        db.add(reply); db.flush(); reply_id=reply.id; db.commit()
    report=client.post('/v1/reports',headers=b,json={'target_type':'comment','target_id':comment['id'],'category':'spam'}).json()
    with SessionLocal() as db:
        db.add(ModerationCase(report_id=report['id'],action='reviewed',decided_by=bid))
        db.add(AuditEvent(actor_id=bid,action='review',target_type='comment',target_id=comment['id']))
        db.commit()
    result=client.post('/v1/me/delete',headers=a,json={'password':'long-password-123','confirmation':'DELETE'})
    assert result.status_code==200, result.text
    with SessionLocal() as db:
        assert db.get(Comment,comment['id']) is None and db.get(Comment,reply_id) is None
        assert db.get(Report,report['id']) is None and db.query(ModerationCase).count()==0
        assert db.query(AuditEvent).filter_by(target_id=comment['id']).count()==0
    assert len(client.get('/v1/posts',headers=b).json())==1

def test_in_app_notifications_are_private_and_idempotent(client):
    aid,a=register(client,'alice'); bid,b=register(client,'bobby')
    client.put('/v1/me',headers=a,json={'display_name':'Alice','is_private':True})
    client.post(f'/v1/people/{aid}/follow',headers=b)
    client.post(f'/v1/people/{aid}/follow',headers=b)
    notes=client.get('/v1/notifications',headers=a).json()
    assert len(notes)==1 and notes[0]['type']=='follow_request' and not notes[0]['is_read']
    assert client.post(f"/v1/notifications/{notes[0]['id']}/read",headers=b).status_code==404
    assert client.post(f"/v1/notifications/{notes[0]['id']}/read",headers=a).status_code==200
    assert client.get('/v1/notifications',headers=a).json()[0]['is_read']
    client.post(f'/v1/people/{bid}/approve-follower',headers=a)
    assert client.get('/v1/notifications',headers=b).json()[0]['type']=='follow_approved'

def test_block_and_deletion_remove_identifying_follow_notifications(client):
    aid,a=register(client,'alice'); bid,b=register(client,'bobby')
    client.post(f'/v1/people/{aid}/follow',headers=b)
    assert len(client.get('/v1/notifications',headers=a).json())==1
    client.post(f'/v1/people/{bid}/block',headers=a)
    assert client.get('/v1/notifications',headers=a).json()==[]
    client.delete(f'/v1/people/{bid}/block',headers=a)
    client.post(f'/v1/people/{aid}/follow',headers=b)
    assert len(client.get('/v1/notifications',headers=a).json())==1
    assert client.post('/v1/me/delete',headers=b,json={'password':'long-password-123','confirmation':'DELETE'}).status_code==200
    assert client.get('/v1/notifications',headers=a).json()==[]

def test_club_request_visibility_and_pending_status(client):
    _,a=register(client,'alice'); bid,b=register(client,'bobby'); _,c=register(client,'carol')
    club=client.post('/v1/clubs',headers=a,json={'name':'Running','username':'running','join_mode':'approval'}).json()
    club_id=club['id']
    client.post(f'/v1/clubs/{club_id}/join',headers=b)
    assert client.get('/v1/clubs',headers=b).json()[0]['membership_status']=='pending'
    assert client.get(f'/v1/clubs/{club_id}/requests',headers=c).status_code==403
    assert client.get(f'/v1/clubs/{club_id}/requests',headers=a).json()[0]['id']==bid
    client.post(f'/v1/clubs/{club_id}/members/{bid}/approve',headers=a)
    assert client.get(f'/v1/clubs/{club_id}/requests',headers=a).json()==[]
    assert client.get('/v1/notifications',headers=b).json()[0]['type']=='club_approved'

def test_deletion_fails_closed_for_post_media(client):
    from app.database import SessionLocal
    from app.models import PostMedia, User
    aid,a=register(client,'alice')
    post=client.post('/v1/posts',headers=a,json={'content':'photo'}).json()
    with SessionLocal() as db:
        db.add(PostMedia(post_id=post['id'],url='https://example.com/photo')); db.commit()
    result=client.post('/v1/me/delete',headers=a,json={'password':'long-password-123','confirmation':'DELETE'})
    assert result.status_code==409
    with SessionLocal() as db: assert db.get(User,aid) is not None and db.query(PostMedia).count()==1

def test_external_deletion_resource_exists(client):
    response=client.get('/delete-account')
    assert response.status_code==200 and 'SWOLO' in response.text
    assert response.headers['cache-control']=='no-store'

def test_idempotent_posts_replay_conflict_and_account_scope(client):
    from uuid import uuid4
    from app.database import SessionLocal
    from app.models import Post, PostOperation
    aid,a=register(client,'alice'); _,b=register(client,'bobby')
    key=str(uuid4()); ah={**a,'Idempotency-Key':key}; bh={**b,'Idempotency-Key':key}
    first=client.post('/v1/posts',headers=ah,json={'content':'Hello offline'})
    replay=client.post('/v1/posts',headers=ah,json={'content':'Hello offline','post_type':'general'})
    assert first.status_code==201 and replay.status_code==200 and first.json()['id']==replay.json()['id']
    assert client.post('/v1/posts',headers=ah,json={'content':'Modified'}).status_code==409
    second=client.post('/v1/posts',headers=bh,json={'content':'Different account'})
    assert second.status_code==201 and second.json()['id']!=first.json()['id']
    assert client.post('/v1/posts',headers={**a,'Idempotency-Key':'not-a-uuid'},json={'content':'Hello'}).status_code==422
    with SessionLocal() as db:
        post=db.get(Post, first.json()['id']); post.deleted_at=__import__('datetime').datetime.utcnow(); db.commit()
    assert client.post('/v1/posts',headers=ah,json={'content':'Hello offline'}).status_code==410
    assert client.post('/v1/me/delete',headers=a,json={'password':'long-password-123','confirmation':'DELETE'}).status_code==200
    with SessionLocal() as db: assert db.query(PostOperation).filter_by(user_id=aid).count()==0

def test_idempotent_posts_concurrent_and_validation_rollback(client):
    from uuid import uuid4
    from concurrent.futures import ThreadPoolExecutor
    _,a=register(client,'alice'); key=str(uuid4()); h={**a,'Idempotency-Key':key}
    assert client.post('/v1/posts',headers=h,json={'content':'Private','visibility':'club'}).status_code==422
    def submit(_): return client.post('/v1/posts',headers=h,json={'content':'One post'})
    with ThreadPoolExecutor(max_workers=2) as pool: results=list(pool.map(submit,range(2)))
    assert sorted(r.status_code for r in results)==[200,201], [r.text for r in results]
    assert results[0].json()['id']==results[1].json()['id']
    assert len(client.get('/v1/posts',headers=a).json())==1

def test_post_operation_transaction_rolls_back_on_save_failure(client, monkeypatch):
    from uuid import uuid4
    from fastapi import HTTPException
    import app.main as main
    from app.database import SessionLocal
    from app.models import Post, PostOperation
    _,headers=register(client,'alice')
    key=str(uuid4()); headers={**headers,'Idempotency-Key':key}
    original=main.save
    def fail(_db): raise HTTPException(503, 'Simulated interruption')
    monkeypatch.setattr(main,'save',fail)
    assert client.post('/v1/posts',headers=headers,json={'content':'Try again'}).status_code==503
    with SessionLocal() as db:
        assert db.query(Post).count()==0 and db.query(PostOperation).count()==0
    monkeypatch.setattr(main,'save',original)
    assert client.post('/v1/posts',headers=headers,json={'content':'Try again'}).status_code==201

def test_post_operation_retains_tombstone_after_post_deletion(client):
    from uuid import uuid4
    from app.database import SessionLocal
    from app.models import Post, PostOperation
    aid,headers=register(client,'alice')
    key=str(uuid4()); headers={**headers,'Idempotency-Key':key}
    created=client.post('/v1/posts',headers=headers,json={'content':'Do not duplicate'}).json()
    with SessionLocal() as db:
        db.delete(db.get(Post,created['id'])); db.commit()
        assert db.get(PostOperation,(aid,key)).post_id is None
    assert client.post('/v1/posts',headers=headers,json={'content':'Do not duplicate'}).status_code==410

def test_post_rejects_nul_without_consuming_idempotency_key(client):
    from uuid import uuid4
    _,headers=register(client,'alice')
    headers={**headers,'Idempotency-Key':str(uuid4())}
    assert client.post('/v1/posts',headers=headers,json={'content':'Invalid\u0000text'}).status_code==422
    assert client.post('/v1/posts',headers=headers,json={'content':'Valid text'}).status_code==201

def test_concurrent_different_payloads_do_not_reuse_operation(client):
    from concurrent.futures import ThreadPoolExecutor
    from uuid import uuid4
    _,headers=register(client,'alice')
    headers={**headers,'Idempotency-Key':str(uuid4())}
    def submit(content): return client.post('/v1/posts',headers=headers,json={'content':content})
    with ThreadPoolExecutor(max_workers=2) as pool: results=list(pool.map(submit,['first','second']))
    assert sorted(r.status_code for r in results)==[201,409], [r.text for r in results]
    assert len(client.get('/v1/posts',headers=headers).json())==1

def test_club_handover_accept_preserves_club_on_owner_deletion(client):
    from app.database import SessionLocal
    from app.models import Club, ClubMembership, Post, AuditEvent
    aid,a=register(client,'owner'); bid,b=register(client,'member'); _,c=register(client,'outsider')
    club=client.post('/v1/clubs',headers=a,json={'name':'Community','username':'community'}).json(); cid=club['id']
    assert client.get(f'/v1/clubs/{cid}/members',headers=c).status_code==404
    assert client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid}).status_code==422
    client.post(f'/v1/clubs/{cid}/join',headers=b)
    assert client.get(f'/v1/clubs/{cid}/members',headers=b).status_code==404
    post=client.post('/v1/posts',headers=b,json={'content':'Member contribution','club_id':cid}).json()['id']
    assert client.post(f'/v1/clubs/{cid}/ownership-offers',headers=c,json={'candidate_id':bid}).status_code==403
    offer=client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid})
    assert offer.status_code==201, offer.text
    oid=offer.json()['id']
    assert client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid}).status_code==409
    assert client.get('/v1/me/ownership-offers',headers=c).json()==[]
    assert client.post(f'/v1/ownership-offers/{oid}/accept',headers=a).status_code==403
    assert client.post(f'/v1/ownership-offers/{oid}/accept',headers=c).status_code==404
    assert client.post(f'/v1/ownership-offers/{oid}/accept',headers=b).json()['status']=='accepted'
    assert client.post(f'/v1/ownership-offers/{oid}/accept',headers=b).status_code==409
    assert client.get('/v1/me/ownership-offers',headers=b).json()==[]
    with SessionLocal() as db:
        assert db.get(Club,cid).owner_id==bid
        assert db.query(ClubMembership).filter_by(club_id=cid,user_id=aid).one().role=='member'
        assert db.query(ClubMembership).filter_by(club_id=cid,user_id=bid).one().role=='owner'
        assert db.query(AuditEvent).filter_by(action='club_transfer_accepted',target_id=cid).count()==1
    assert client.get('/v1/me/deletion-summary',headers=a).json()['owned_clubs']==0
    assert client.post('/v1/me/delete',headers=a,json={'password':'long-password-123','confirmation':'DELETE'}).status_code==200
    with SessionLocal() as db:
        assert db.get(Club,cid).owner_id==bid
        assert db.get(Post,post) is not None
    assert any(x['id']==cid and x['membership']=='owner' for x in client.get('/v1/clubs',headers=b).json())

def test_handover_cancel_decline_block_and_membership_revalidation(client):
    from app.database import SessionLocal
    from app.models import ClubMembership, Club
    aid,a=register(client,'owner'); bid,b=register(client,'member')
    cid=client.post('/v1/clubs',headers=a,json={'name':'Group','username':'group'}).json()['id']
    client.post(f'/v1/clubs/{cid}/join',headers=b)
    def offer():
        r=client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid}); assert r.status_code==201, r.text; return r.json()['id']
    oid=offer()
    assert client.post(f'/v1/ownership-offers/{oid}/cancel',headers=b).status_code==403
    assert client.post(f'/v1/ownership-offers/{oid}/decline',headers=b).json()['status']=='declined'
    oid=offer()
    with SessionLocal() as db:
        db.query(ClubMembership).filter_by(club_id=cid,user_id=bid).one().status='suspended'; db.commit()
    assert client.post(f'/v1/ownership-offers/{oid}/accept',headers=b).status_code==409
    assert client.post(f'/v1/ownership-offers/{oid}/cancel',headers=a).json()['status']=='cancelled'
    with SessionLocal() as db:
        db.query(ClubMembership).filter_by(club_id=cid,user_id=bid).one().status='active'; db.commit()
    oid=offer()
    assert client.post(f'/v1/people/{aid}/block',headers=b).status_code==200
    assert client.post(f'/v1/ownership-offers/{oid}/accept',headers=b).status_code==409
    assert client.post(f'/v1/ownership-offers/{oid}/decline',headers=b).status_code==200
    assert client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid}).status_code==422
    with SessionLocal() as db: assert db.get(Club,cid).owner_id==aid

def test_competing_handover_resolutions_are_serialized(client):
    from concurrent.futures import ThreadPoolExecutor
    from app.database import SessionLocal
    from app.models import Club, ClubMembership
    aid,a=register(client,'owner'); bid,b=register(client,'member')
    cid=client.post('/v1/clubs',headers=a,json={'name':'Group','username':'group'}).json()['id']
    client.post(f'/v1/clubs/{cid}/join',headers=b)
    oid=client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid}).json()['id']
    def act(pair): return client.post(f'/v1/ownership-offers/{oid}/{pair[0]}',headers=pair[1])
    with ThreadPoolExecutor(max_workers=2) as pool: results=list(pool.map(act,[('accept',b),('cancel',a)]))
    assert sorted(r.status_code for r in results)==[200,409], [r.text for r in results]
    with SessionLocal() as db:
        club=db.get(Club,cid); owners=db.query(ClubMembership).filter_by(club_id=cid,role='owner',status='active').all()
        assert len(owners)==1 and owners[0].user_id==club.owner_id

def test_pending_handover_does_not_prevent_account_deletion(client):
    from app.database import SessionLocal
    from app.models import ClubOwnershipTransfer, Club
    _,a=register(client,'owner'); bid,b=register(client,'member')
    cid=client.post('/v1/clubs',headers=a,json={'name':'Group','username':'group'}).json()['id']
    client.post(f'/v1/clubs/{cid}/join',headers=b)
    oid=client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid}).json()['id']
    assert client.post('/v1/me/delete',headers=b,json={'password':'long-password-123','confirmation':'DELETE'}).status_code==200
    with SessionLocal() as db:
        assert db.get(ClubOwnershipTransfer,oid) is None
        assert db.get(Club,cid) is not None

def test_handover_concurrent_offer_and_block(client):
    from concurrent.futures import ThreadPoolExecutor
    from app.database import SessionLocal
    from app.models import Club
    aid,a=register(client,'owner'); bid,b=register(client,'member')
    cid=client.post('/v1/clubs',headers=a,json={'name':'Group','username':'group'}).json()['id']
    client.post(f'/v1/clubs/{cid}/join',headers=b)
    def request(kind):
        if kind=='offer': return client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid})
        return client.post(f'/v1/people/{aid}/block',headers=b)
    with ThreadPoolExecutor(max_workers=2) as pool: result=list(pool.map(request,['offer','block']))
    assert result[1].status_code==200
    assert result[0].status_code in (201,422)
    if result[0].status_code==201:
        assert client.post(f"/v1/ownership-offers/{result[0].json()['id']}/accept",headers=b).status_code==409
    with SessionLocal() as db: assert db.get(Club,cid).owner_id==aid

def test_handover_does_not_transfer_event_organiser(client):
    from app.database import SessionLocal
    from app.models import Event, Club, Post
    _,a=register(client,'owner'); bid,b=register(client,'member')
    cid=client.post('/v1/clubs',headers=a,json={'name':'Group','username':'group'}).json()['id']
    client.post(f'/v1/clubs/{cid}/join',headers=b)
    eid=client.post('/v1/events',headers=a,json={'title':'Run','starts_at':'2099-01-01T10:00:00Z','club_id':cid}).json()['id']
    post=client.post('/v1/posts',headers=b,json={'content':'Hello','club_id':cid}).json()['id']
    oid=client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid}).json()['id']
    assert client.post(f'/v1/ownership-offers/{oid}/accept',headers=b).status_code==200
    assert client.post('/v1/me/delete',headers=a,json={'password':'long-password-123','confirmation':'DELETE'}).status_code==200
    with SessionLocal() as db:
        assert db.get(Club,cid) is not None and db.get(Post,post) is not None
        assert db.get(Event,eid) is None

def test_accept_racing_with_block_is_consistent(client):
    from concurrent.futures import ThreadPoolExecutor
    from app.database import SessionLocal
    from app.models import Club, ClubMembership
    aid,a=register(client,'owner'); bid,b=register(client,'member')
    cid=client.post('/v1/clubs',headers=a,json={'name':'Group','username':'group'}).json()['id']
    client.post(f'/v1/clubs/{cid}/join',headers=b)
    oid=client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid}).json()['id']
    def request(kind):
        if kind=='accept': return client.post(f'/v1/ownership-offers/{oid}/accept',headers=b)
        return client.post(f'/v1/people/{aid}/block',headers=b)
    with ThreadPoolExecutor(max_workers=2) as pool: results=list(pool.map(request,['accept','block']))
    assert results[1].status_code==200
    assert results[0].status_code in (200,409), [x.text for x in results]
    with SessionLocal() as db:
        club=db.get(Club,cid); owners=db.query(ClubMembership).filter_by(club_id=cid,role='owner',status='active').all()
        assert len(owners)==1 and owners[0].user_id==club.owner_id
        assert club.owner_id==(bid if results[0].status_code==200 else aid)

def test_handover_competing_creation_and_member_paging(client):
    from concurrent.futures import ThreadPoolExecutor
    aid,a=register(client,'owner'); bid,b=register(client,'member')
    cid=client.post('/v1/clubs',headers=a,json={'name':'Group','username':'group'}).json()['id']
    client.post(f'/v1/clubs/{cid}/join',headers=b)
    assert len(client.get(f'/v1/clubs/{cid}/members?offset=0',headers=a).json())==2
    assert client.get(f'/v1/clubs/{cid}/members?offset=100',headers=a).json()==[]
    assert client.get(f'/v1/clubs/{cid}/members?offset=-1',headers=a).status_code==422
    def make(_): return client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid})
    with ThreadPoolExecutor(max_workers=2) as pool: results=list(pool.map(make,range(2)))
    assert sorted(r.status_code for r in results)==[201,409], [r.text for r in results]

def test_handover_accept_racing_owner_deletion(client):
    from concurrent.futures import ThreadPoolExecutor
    from app.database import SessionLocal
    from app.models import Club, ClubMembership
    _,a=register(client,'owner'); bid,b=register(client,'member')
    cid=client.post('/v1/clubs',headers=a,json={'name':'Group','username':'group'}).json()['id']
    client.post(f'/v1/clubs/{cid}/join',headers=b)
    oid=client.post(f'/v1/clubs/{cid}/ownership-offers',headers=a,json={'candidate_id':bid}).json()['id']
    def request(kind):
        if kind=='accept': return client.post(f'/v1/ownership-offers/{oid}/accept',headers=b)
        return client.post('/v1/me/delete',headers=a,json={'password':'long-password-123','confirmation':'DELETE'})
    with ThreadPoolExecutor(max_workers=2) as pool: results=list(pool.map(request,['accept','delete']))
    assert results[1].status_code==200, results[1].text
    assert results[0].status_code in (200,404), results[0].text
    with SessionLocal() as db:
        club=db.get(Club,cid)
        if results[0].status_code==200:
            assert club and club.owner_id==bid
            assert db.query(ClubMembership).filter_by(club_id=cid,role='owner',status='active').one().user_id==bid
        else: assert club is None

def test_registration_can_be_cancelled_after_block_without_leaking_details(client):
    owner_id,owner=register(client,'owner'); user_id,user=register(client,'member'); _,other=register(client,'other')
    eid=client.post('/v1/events',headers=owner,json={'title':'Private identity detail','starts_at':'2099-01-01T10:00:00Z','max_attendance':1}).json()['id']
    assert client.post(f'/v1/events/{eid}/register',headers=user).json()['status']=='confirmed'
    assert client.post(f'/v1/people/{user_id}/block',headers=owner).status_code==200
    assert client.get('/v1/events',headers=user).json()==[]
    rows=client.get('/v1/me/registrations',headers=user).json()
    assert rows==[{'event_id':eid,'status':'confirmed','title':'Unavailable event','starts_at':None,'details_available':False}]
    assert client.delete(f'/v1/events/{eid}/registration',headers=other).status_code==404
    assert client.delete(f'/v1/events/{eid}/registration',headers=user).json()=={'status':'cancelled'}
    assert client.get('/v1/me/registrations',headers=user).json()==[]

def test_waitlist_skips_blocked_and_suspended_users(client):
    from app.database import SessionLocal
    from app.models import User, Registration
    owner_id,owner=register(client,'owner'); _,seat=register(client,'seatholder'); blocked_id,blocked=register(client,'blocked'); suspended_id,suspended=register(client,'suspended'); good_id,good=register(client,'eligible')
    eid=client.post('/v1/events',headers=owner,json={'title':'Group','starts_at':'2099-01-01T10:00:00Z','max_attendance':1}).json()['id']
    for h in (seat,blocked,suspended,good): assert client.post(f'/v1/events/{eid}/register',headers=h).status_code==200
    assert client.post(f'/v1/people/{blocked_id}/block',headers=owner).status_code==200
    with SessionLocal() as db: db.get(User,suspended_id).is_suspended=True; db.commit()
    assert client.delete(f'/v1/events/{eid}/registration',headers=seat).status_code==200
    with SessionLocal() as db:
        assert db.query(Registration).filter_by(event_id=eid,user_id=blocked_id).one().status=='waitlisted'
        assert db.query(Registration).filter_by(event_id=eid,user_id=suspended_id).one().status=='waitlisted'
        assert db.query(Registration).filter_by(event_id=eid,user_id=good_id).one().status=='confirmed'
        assert db.query(Registration).filter_by(event_id=eid,status='confirmed').count()==1

def test_club_waitlist_requires_active_membership_and_open_registration(client):
    from datetime import datetime, timedelta
    from app.database import SessionLocal
    from app.models import ClubMembership, Event, Registration
    owner_id,owner=register(client,'owner'); _,seat=register(client,'seatholder'); ex_id,ex=register(client,'exmember'); good_id,good=register(client,'eligible')
    cid=client.post('/v1/clubs',headers=owner,json={'name':'Private','username':'private_group','is_private':True}).json()['id']
    for h in (seat,ex,good): client.post(f'/v1/clubs/{cid}/join',headers=h)
    eid=client.post('/v1/events',headers=owner,json={'title':'Private event','starts_at':'2099-01-01T10:00:00Z','max_attendance':1,'visibility':'club_only','club_id':cid}).json()['id']
    for h in (seat,ex,good): client.post(f'/v1/events/{eid}/register',headers=h)
    with SessionLocal() as db:
        db.query(ClubMembership).filter_by(club_id=cid,user_id=ex_id).one().status='removed'; db.commit()
    assert client.get('/v1/me/registrations',headers=ex).json()[0]['details_available'] is False
    assert client.delete(f'/v1/events/{eid}/registration',headers=seat).status_code==200
    with SessionLocal() as db:
        assert db.query(Registration).filter_by(event_id=eid,user_id=good_id).one().status=='confirmed'
        assert db.query(Registration).filter_by(event_id=eid,user_id=ex_id).one().status=='waitlisted'
        db.get(Event,eid).registration_deadline=datetime.utcnow()-timedelta(minutes=1); db.commit()
    assert client.delete(f'/v1/events/{eid}/registration',headers=good).status_code==200
    with SessionLocal() as db: assert db.query(Registration).filter_by(event_id=eid,status='confirmed').count()==0

def test_deletion_promotion_skips_blocked_waitlist_entry(client):
    from app.database import SessionLocal
    from app.models import Registration
    owner_id,owner=register(client,'owner'); _,seat=register(client,'seatholder'); blocked_id,blocked=register(client,'blocked'); good_id,good=register(client,'eligible')
    eid=client.post('/v1/events',headers=owner,json={'title':'Group','starts_at':'2099-01-01T10:00:00Z','max_attendance':1}).json()['id']
    for h in (seat,blocked,good): client.post(f'/v1/events/{eid}/register',headers=h)
    client.post(f'/v1/people/{blocked_id}/block',headers=owner)
    assert client.post('/v1/me/delete',headers=seat,json={'password':'long-password-123','confirmation':'DELETE'}).status_code==200
    with SessionLocal() as db:
        assert db.query(Registration).filter_by(event_id=eid,user_id=blocked_id).one().status=='waitlisted'
        assert db.query(Registration).filter_by(event_id=eid,user_id=good_id).one().status=='confirmed'

def test_club_event_hidden_when_club_owner_blocks_member(client):
    owner_id,owner=register(client,'owner'); member_id,member=register(client,'member')
    cid=client.post('/v1/clubs',headers=owner,json={'name':'Private','username':'private_group','is_private':True}).json()['id']
    client.post(f'/v1/clubs/{cid}/join',headers=member)
    eid=client.post('/v1/events',headers=owner,json={'title':'Private event','starts_at':'2099-01-01T10:00:00Z','visibility':'club_only','club_id':cid}).json()['id']
    assert client.post(f'/v1/events/{eid}/register',headers=member).status_code==200
    client.post(f'/v1/people/{member_id}/block',headers=owner)
    assert client.get('/v1/events',headers=member).json()==[]
    assert client.get('/v1/me/registrations',headers=member).json()[0]['title']=='Unavailable event'
    assert client.delete(f'/v1/events/{eid}/registration',headers=member).status_code==200

def test_concurrent_cancellations_promote_without_overselling(client):
    from concurrent.futures import ThreadPoolExecutor
    from app.database import SessionLocal
    from app.models import Registration
    _,owner=register(client,'owner'); _,first=register(client,'first'); _,second=register(client,'second'); _,third=register(client,'third'); _,fourth=register(client,'fourth')
    eid=client.post('/v1/events',headers=owner,json={'title':'Group','starts_at':'2099-01-01T10:00:00Z','max_attendance':2}).json()['id']
    for h in (first,second,third,fourth): assert client.post(f'/v1/events/{eid}/register',headers=h).status_code==200
    def cancel(headers): return client.delete(f'/v1/events/{eid}/registration',headers=headers)
    with ThreadPoolExecutor(max_workers=2) as pool: results=list(pool.map(cancel,[first,second]))
    assert [r.status_code for r in results]==[200,200]
    with SessionLocal() as db:
        assert db.query(Registration).filter_by(event_id=eid,status='confirmed').count()==2
        assert db.query(Registration).filter_by(event_id=eid,status='waitlisted').count()==0

def test_registrations_list_requires_auth_and_filters_other_accounts(client):
    _,owner=register(client,'owner'); _,member=register(client,'member'); _,other=register(client,'other')
    eid=client.post('/v1/events',headers=owner,json={'title':'Public group','starts_at':'2099-01-01T10:00:00Z'}).json()['id']
    client.post(f'/v1/events/{eid}/register',headers=member)
    assert client.get('/v1/me/registrations').status_code==401
    assert client.get('/v1/me/registrations',headers=other).json()==[]
    item=client.get('/v1/me/registrations',headers=member).json()[0]
    assert item['title']=='Public group' and item['details_available'] is True and item['status']=='confirmed'
    assert client.get('/v1/me/registrations?offset=100',headers=member).json()==[]
    assert client.get('/v1/me/registrations?offset=-1',headers=member).status_code==422

def test_preview_gateway_hides_unlisted_routes_and_allows_app_journey(client):
    from app.preview_gateway import create_preview_app
    key='a'*43
    with TestClient(create_preview_app(app,key)) as preview:
        for path in ['/health','/v1/people','/é/health',f'/{"b"*43}/health',f'/{key}/docs',f'/{key}/admin',f'/{key}/v1/admin/reports']:
            r=preview.get(path)
            assert r.status_code==404, (path,r.text)
            assert r.headers['cache-control']=='no-store'
        assert preview.get(f'/{key}/health').json()=={'status':'ok'}
        response=preview.post(f'/{key}/v1/auth/register',json={'email':'preview@example.com','username':'preview','display_name':'Preview','password':'long-password-123'})
        assert response.status_code==201, response.text
        headers={'Authorization':'Bearer '+response.json()['access_token']}
        for path in ('/v1/me','/v1/posts','/v1/clubs','/v1/events'):
            assert preview.get(f'/{key}{path}',headers=headers).status_code==200

def test_preview_rejects_short_or_unsafe_secrets():
    from app.preview_gateway import create_preview_app
    for invalid in ('','short','a'*42,'a'*43+'/'):
        with pytest.raises(ValueError): create_preview_app(app,invalid)
