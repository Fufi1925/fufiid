import os
from pathlib import Path
from urllib.parse import urlsplit

BASE_DIR = Path(__file__).resolve().parent
DEBUG = False
SECRET_KEY = os.environ["TESTAPP_SECRET_KEY"]
ISSUER = os.environ["TESTAPP_ISSUER"].rstrip("/")
ORIGIN = os.getenv("TESTAPP_ORIGIN", "http://127.0.0.1:3100").rstrip("/")
CLIENT_ID = os.environ["TESTAPP_CLIENT_ID"]
local_hosts = {"127.0.0.1", "localhost"}
for endpoint in (ISSUER, ORIGIN):
    parsed = urlsplit(endpoint)
    if parsed.scheme != "https" and not (parsed.scheme == "http" and parsed.hostname in local_hosts):
        raise ValueError("HTTPS is required outside loopback")
ALLOWED_HOSTS = [urlsplit(ORIGIN).hostname]
ROOT_URLCONF = "testapp.urls"
INSTALLED_APPS = ["django.contrib.contenttypes", "django.contrib.sessions", "django.contrib.staticfiles"]
MIDDLEWARE = [
    "django.middleware.security.SecurityMiddleware", "whitenoise.middleware.WhiteNoiseMiddleware",
    "django.contrib.sessions.middleware.SessionMiddleware", "django.middleware.csrf.CsrfViewMiddleware",
    "django.middleware.clickjacking.XFrameOptionsMiddleware", "accounts.middleware.SecurityHeaders",
]
DATABASES = {"default": {"ENGINE": "django.db.backends.sqlite3", "NAME": BASE_DIR / "sessions.sqlite3"}}
TEMPLATES = [{
    "BACKEND": "django.template.backends.django.DjangoTemplates",
    "DIRS": [BASE_DIR / "templates", BASE_DIR.parent / "templates"],
    "OPTIONS": {"context_processors": ["django.template.context_processors.request"]},
}]
SESSION_COOKIE_NAME = "textspeicher_session"
CSRF_COOKIE_NAME = "textspeicher_csrf"
SESSION_COOKIE_SECURE = CSRF_COOKIE_SECURE = ORIGIN.startswith("https:")
SESSION_COOKIE_AGE = 3600
LANGUAGE_CODE = "de"
X_FRAME_OPTIONS = "DENY"
SECURE_REFERRER_POLICY = "same-origin"
STATIC_URL = "/static/"
STATIC_ROOT = BASE_DIR / "staticfiles"
STATICFILES_DIRS = [BASE_DIR.parent / "static"]
WHITENOISE_USE_FINDERS = True
