"""Transactional, account-scoped idempotency for post creation."""
import hashlib
import json
from fastapi import HTTPException
from sqlalchemy.dialects.sqlite import insert as sqlite_insert
from sqlalchemy.dialects.postgresql import insert as postgres_insert
from .. import models as m

def reserve(db, user_id, key, payload):
    digest = hashlib.sha256(json.dumps(payload, sort_keys=True, separators=(',', ':'), ensure_ascii=False).encode('utf-8')).hexdigest()
    dialect = db.bind.dialect.name
    if dialect not in ('sqlite', 'postgresql'):
        raise RuntimeError('Post idempotency requires SQLite or PostgreSQL')
    insert = sqlite_insert if dialect == 'sqlite' else postgres_insert
    statement = insert(m.PostOperation).values(user_id=user_id, operation_key=key, payload_hash=digest, created_at=m.now())
    statement = statement.on_conflict_do_nothing(index_elements=['user_id', 'operation_key']).returning(m.PostOperation.operation_key)
    inserted = db.execute(statement).scalar_one_or_none() is not None
    record = db.get(m.PostOperation, (user_id, key))
    if not record or record.payload_hash != digest:
        raise HTTPException(409, 'Idempotency key already used with different post content')
    if not inserted:
        post = db.get(m.Post, record.post_id) if record.post_id else None
        if not post or post.deleted_at:
            raise HTTPException(410, 'Original post is no longer available; this operation cannot be retried')
        return record, post
    return record, None
