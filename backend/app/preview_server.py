"""Entry point for the disposable Appetize preview, not the ordinary API."""
import os
from .config import settings
from .main import app as inner
from .preview_gateway import create_preview_app

if settings.APP_ENV != 'development':
    raise RuntimeError('The demo gateway must only be used in development')
if len(settings.SECRET_KEY) < 32 or settings.SECRET_KEY in ('dev-only-change-me', 'change-me-to-a-long-random-secret-in-production'):
    raise RuntimeError('Use a freshly generated signing key for each demo session')
app = create_preview_app(inner, os.environ.get('SWOLO_PREVIEW_KEY', ''))
