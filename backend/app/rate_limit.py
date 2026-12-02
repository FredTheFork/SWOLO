"""Database-backed fixed-window limits for sensitive prototype endpoints.

Uses the direct peer address; deploy behind a trusted proxy with an explicitly
configured, verified client-address policy. This is not a complete abuse system.
"""
import hashlib
import hmac
import time
from fastapi import HTTPException, Request
from sqlalchemy import delete
from sqlalchemy.dialects.sqlite import insert as sqlite_insert
from sqlalchemy.dialects.postgresql import insert as postgres_insert
from .config import settings
from .database import SessionLocal
from .models import RateLimitBucket

def limit(name: str, maximum: int, seconds: int):
    def dependency(request: Request):
        now = int(time.time())
        window = now // seconds
        peer = request.client.host if request.client else 'unknown'
        key = hmac.new(settings.SECRET_KEY.encode(), f'{name}:{peer}'.encode(), hashlib.sha256).hexdigest()
        with SessionLocal() as db:
            dialect = db.bind.dialect.name
            if dialect not in ('sqlite', 'postgresql'):
                raise RuntimeError('Rate limiting requires SQLite or PostgreSQL')
            insert = sqlite_insert if dialect == 'sqlite' else postgres_insert
            statement = insert(RateLimitBucket).values(key=key, window=window, count=1, expires_at=(window+1)*seconds)
            statement = statement.on_conflict_do_update(index_elements=['key', 'window'], set_={'count': RateLimitBucket.count + 1}).returning(RateLimitBucket.count)
            count = db.execute(statement).scalar_one()
            db.execute(delete(RateLimitBucket).where(RateLimitBucket.expires_at < now - 60))
            db.commit()
        if count > maximum:
            raise HTTPException(429, 'Too many attempts. Please try again later.', headers={'Retry-After':str((window+1)*seconds-now)})
    return dependency
