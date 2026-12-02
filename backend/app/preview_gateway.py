"""Capability-gated, disposable API preview, not a production security boundary.

The URL path is a bearer credential: proxies, clients and browser history may
retain it. Never use real user data or deploy this gateway as a public service.
"""
import hmac
import re
from contextlib import asynccontextmanager
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse


def create_preview_app(inner: FastAPI, key: str) -> FastAPI:
    if not re.fullmatch(r'[A-Za-z0-9_-]{43,128}', key):
        raise ValueError('Preview key must be a strong URL-safe secret')
    @asynccontextmanager
    async def lifespan(_):
        async with inner.router.lifespan_context(inner):
            yield

    preview = FastAPI(docs_url=None, redoc_url=None, openapi_url=None, lifespan=lifespan)

    @preview.middleware('http')
    async def guard(request: Request, call_next):
        pieces = request.scope['path'].split('/', 2)
        provided = pieces[1] if len(pieces) > 1 else ''
        rest = '/' + pieces[2] if len(pieces) > 2 else '/'
        allowed = rest == '/health' or (rest.startswith('/v1/') and
                  rest != '/v1/admin' and not rest.startswith('/v1/admin/'))
        if not provided.isascii() or not hmac.compare_digest(provided, key) or not allowed:
            response = JSONResponse({'detail': 'Not found'}, status_code=404)
        else:
            response = await call_next(request)
        response.headers['Cache-Control'] = 'no-store'
        response.headers['Referrer-Policy'] = 'no-referrer'
        return response

    preview.mount('/' + key, inner)
    return preview
