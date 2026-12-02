"""Local operator utility. Do not expose as an API."""
import argparse
from .database import SessionLocal
from .models import User, AuditEvent

def main():
    parser=argparse.ArgumentParser(description='Grant a local account moderation access')
    parser.add_argument('email'); parser.add_argument('--role',choices=('moderator','admin'),default='moderator')
    args=parser.parse_args()
    with SessionLocal() as db:
        user=db.query(User).filter_by(email=args.email.lower()).first()
        if not user: parser.error('Account not found')
        user.is_staff=True; user.staff_role=args.role
        db.add(AuditEvent(actor_id='local-operator',action='grant_staff',target_type='user',target_id=user.id,details=args.role)); db.commit()
    print('Staff role granted; protect access to this operator command.')
if __name__=='__main__': main()
