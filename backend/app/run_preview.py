"""Start a disposable Codespaces/Appetize demo. Run only from backend/."""
import os
import secrets
import subprocess
import sys
from pathlib import Path


def main():
    if not Path('alembic.ini').is_file():
        raise SystemExit('Run this command from the backend directory')
    # Override ambient configuration: never use a real database or production keys.
    os.environ.update({
        'APP_ENV': 'development',
        'DATABASE_URL': 'sqlite:///./appetize_demo.db',
        'SECRET_KEY': secrets.token_urlsafe(48),
        'SWOLO_PREVIEW_KEY': secrets.token_urlsafe(32),
    })
    subprocess.run([sys.executable, '-m', 'alembic', 'upgrade', 'head'], check=True)
    subprocess.run([sys.executable, '-m', 'app.seed'], check=True)
    key = os.environ['SWOLO_PREVIEW_KEY']
    name = os.environ.get('CODESPACE_NAME')
    domain = os.environ.get('GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN', 'app.github.dev')
    base = f'https://{name}-8000.{domain}' if name else 'http://127.0.0.1:8000'
    print('\nTEMPORARY DEMO ONLY — never use real personal data.', flush=True)
    print('The full URL is a secret. Anyone with it can access this demo.', flush=True)
    print(f'API address for the mobile apps: {base}/{key}', flush=True)
    print('Keep this terminal running; Ctrl+C stops the server.', flush=True)
    if name:
        print('In the Ports tab, set port 8000 visibility to Public for Appetize.', flush=True)
    # Suppress access logs so application logs do not record the secret URL.
    import uvicorn
    uvicorn.run('app.preview_server:app', host='0.0.0.0', port=8000, access_log=False)


if __name__ == '__main__':
    main()
