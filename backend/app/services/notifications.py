from ..models import Notification

def notify(db, recipient_id: str, actor_id: str, kind: str, title: str, body: str, related_id: str = ''):
    """Persist an in-app notification in the same transaction as the action.

    No push delivery occurs. Callers must not include private message contents.
    """
    if recipient_id != actor_id:
        db.add(Notification(user_id=recipient_id, notif_type=kind, title=title, body=body, related_id=related_id))
