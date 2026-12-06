import os
from pathlib import Path
from urllib.parse import urlsplit

from django.core.exceptions import ImproperlyConfigured

BASE_DIR = Path(__file__).resolve().parent.parent
DEBUG = os.getenv("ACCOUNTS_LOCAL") == "1"
SECRET_KEY = os.getenv("DJANGO_SECRET_KEY", "")
if len(SECRET_KEY) < 50:
    raise ImproperlyConfigured("DJANGO_SECRET_KEY must contain at least 50 characters")

ISSUER = os.getenv("ACCOUNTS_ISSUER", "http://localhost:3000" if DEBUG else "").rstrip("/")
origin = urlsplit(ISSUER)
if not origin.hostname or (not DEBUG and origin.scheme != "https") or origin.path or origin.query or origin.fragment:
    raise ImproperlyConfigured("ACCOUNTS_ISSUER must be an origin using HTTPS in deployment")
ALLOWED_HOSTS = [origin.hostname]
CSRF_TRUSTED_ORIGINS = [ISSUER]

INSTALLED_APPS = [
    "django.contrib.admin", "django.contrib.auth", "django.contrib.contenttypes",
    "django.contrib.sessions", "django.contrib.messages", "django.contrib.staticfiles",
    "django.contrib.humanize", "allauth", "allauth.account", "allauth.mfa",
    "oauth2_provider", "rest_framework", "accounts",
]
MIDDLEWARE = [
    "django.middleware.security.SecurityMiddleware", "whitenoise.middleware.WhiteNoiseMiddleware",
    "django.contrib.sessions.middleware.SessionMiddleware", "django.middleware.common.CommonMiddleware",
    "django.middleware.csrf.CsrfViewMiddleware", "django.contrib.auth.middleware.AuthenticationMiddleware",
    "django.contrib.messages.middleware.MessageMiddleware", "django.middleware.clickjacking.XFrameOptionsMiddleware",
    "allauth.account.middleware.AccountMiddleware", "accounts.middleware.SecurityHeaders",
]
ROOT_URLCONF = "config.urls"
WSGI_APPLICATION = "config.wsgi.application"
TEMPLATES = [{
    "BACKEND": "django.template.backends.django.DjangoTemplates",
    "DIRS": [BASE_DIR / "templates"],
    "APP_DIRS": True,
    "OPTIONS": {"context_processors": [
        "django.template.context_processors.request",
        "accounts.branding.branding",
        "django.contrib.auth.context_processors.auth",
        "django.contrib.messages.context_processors.messages",
    ]},
}]
DATABASES = {"default": {
    "ENGINE": "django.db.backends.sqlite3",
    "NAME": os.getenv("ACCOUNTS_DATABASE", BASE_DIR / "db.sqlite3"),
    "OPTIONS": {"timeout": 10, "transaction_mode": "IMMEDIATE"},
}}
AUTH_USER_MODEL = "accounts.User"
AUTHENTICATION_BACKENDS = [
    "django.contrib.auth.backends.ModelBackend", "allauth.account.auth_backends.AuthenticationBackend",
]
AUTH_PASSWORD_VALIDATORS = [
    {"NAME": "django.contrib.auth.password_validation.UserAttributeSimilarityValidator"},
    {"NAME": "django.contrib.auth.password_validation.MinimumLengthValidator", "OPTIONS": {"min_length": 15}},
    {"NAME": "django.contrib.auth.password_validation.CommonPasswordValidator"},
    {"NAME": "django.contrib.auth.password_validation.NumericPasswordValidator"},
]
PASSWORD_HASHERS = [
    "accounts.hashers.AccountArgon2Hasher", "django.contrib.auth.hashers.PBKDF2PasswordHasher",
]
ACCOUNT_LOGIN_METHODS = {"username", "email"}
ACCOUNT_SIGNUP_FIELDS = ["email*", "username*", "password1*", "password2*"]
ACCOUNT_ADAPTER = "accounts.adapter.AccountAdapter"
ACCOUNTS_INVITE_ONLY = not DEBUG
ACCOUNT_FORMS = {
    "login": "accounts.forms.AccountLoginForm",
    "signup": "accounts.forms.ParticipantSignupForm",
}
ACCOUNT_PREVENT_ENUMERATION = "strict" if os.getenv("ACCOUNTS_SMTP_HOST") else True
ACCOUNT_EMAIL_VERIFICATION = "mandatory" if os.getenv("ACCOUNTS_SMTP_HOST") else "none"
EMAIL_BACKEND = "django.core.mail.backends.smtp.EmailBackend" if os.getenv("ACCOUNTS_SMTP_HOST") else "django.core.mail.backends.dummy.EmailBackend"
EMAIL_HOST = os.getenv("ACCOUNTS_SMTP_HOST", "")
EMAIL_PORT = int(os.getenv("ACCOUNTS_SMTP_PORT", "587"))
EMAIL_USE_TLS = True
EMAIL_HOST_USER = os.getenv("ACCOUNTS_SMTP_USER", "")
EMAIL_HOST_PASSWORD = os.getenv("ACCOUNTS_SMTP_PASSWORD", "")
DEFAULT_FROM_EMAIL = os.getenv("ACCOUNTS_FROM_EMAIL", "accounts@localhost")
EMAIL_TIMEOUT = 10
ACCOUNT_DEFAULT_HTTP_PROTOCOL = origin.scheme
ACCOUNT_EMAIL_NOTIFICATIONS = bool(EMAIL_HOST)
mfa_key_path = os.getenv("ACCOUNTS_MFA_KEY_FILE")
if mfa_key_path:
    ACCOUNTS_MFA_KEYS = tuple(Path(mfa_key_path).read_text().split())
elif DEBUG:
    from cryptography.fernet import Fernet

    ACCOUNTS_MFA_KEYS = (Fernet.generate_key().decode("ascii"),)
else:
    raise ImproperlyConfigured("ACCOUNTS_MFA_KEY_FILE is required in production")

MFA_ADAPTER = "accounts.mfa_protection.ProtectedMFAAdapter"
MFA_FORMS = {"activate_totp": "accounts.mfa_protection.ProtectedActivateTOTPForm"}
MFA_REAUTHENTICATION_REQUIRED = True
MFA_RECOVERY_CODES_SHOW_ONCE = True
MFA_SUPPORTED_TYPES = ["webauthn", "totp", "recovery_codes"]
MFA_PASSKEY_LOGIN_ENABLED = True
MFA_ALLOW_UNVERIFIED_EMAIL = not bool(EMAIL_HOST)
MFA_WEBAUTHN_ALLOW_INSECURE_ORIGIN = DEBUG
MFA_WEBAUTHN_USER_VERIFICATION = "required"
LOGIN_REDIRECT_URL = "/account/"
ACCOUNT_LOGOUT_ON_PASSWORD_CHANGE = True
ACCOUNT_LOGOUT_REDIRECT_URL = "/accounts/login/"

key_path = os.getenv("ACCOUNTS_OIDC_KEY")
if not key_path or not Path(key_path).is_file():
    raise ImproperlyConfigured("ACCOUNTS_OIDC_KEY must point to a private PEM file")
OAUTH2_PROVIDER_APPLICATION_MODEL = "oauth2_provider.Application"
OAUTH2_PROVIDER = {
    "OIDC_ENABLED": True,
    "OIDC_RP_INITIATED_REGISTRATION_ENABLED": True,
    "OIDC_RP_INITIATED_REGISTRATION_URL": "account_signup",
    "OIDC_RSA_PRIVATE_KEY": Path(key_path).read_text(),
    "OIDC_ISS_ENDPOINT": ISSUER,
    "PKCE_REQUIRED": True,
    "COMPLIANT_BCP_RFC9700_IMPLICIT_GRANT": True,
    "COMPLIANT_BCP_RFC9700_PASSWORD_GRANT": True,
    "COMPLIANT_BCP_RFC9700_AUTHZ_RESPONSE_ISS": True,
    "COMPLIANT_BCP_RFC9700_TOKEN_STORAGE": True,
    "COMPLIANT_BCP_RFC9700_REDIRECT_URI_SCHEME": not DEBUG,
    "ALLOWED_REDIRECT_URI_SCHEMES": ["https", "http"] if DEBUG else ["https"],
    "COMPLIANT_BCP_RFC9700_PKCE_METHOD": True,
    "COMPLIANT_BCP_RFC9700_ACCESS_TOKEN_TRANSPORT": True,
    "COMPLIANT_BCP_RFC9700_REDIRECT_URI_MATCHING": True,
    "OAUTH2_SERVER_CLASS": "oauthlib.openid.Server",
    "ACCESS_TOKEN_EXPIRE_SECONDS": 300,
    "AUTHORIZATION_CODE_EXPIRE_SECONDS": 60,
    "ROTATE_REFRESH_TOKEN": True,
    "REFRESH_TOKEN_REUSE_PROTECTION": True,
    "REFRESH_TOKEN_EXPIRE_SECONDS": 86400 * 7,
    "OAUTH2_VALIDATOR_CLASS": "accounts.oauth.AccountValidator",
    "SCOPES": {"openid": "Anmelden", "profile": "Benutzername", "picture": "Profilbild lesen", "data": "App-Daten verwalten", "email": "Bestätigte E-Mail-Adresse lesen"},
    "DEFAULT_SCOPES": ["openid"],
}
REST_FRAMEWORK = {
    "DEFAULT_AUTHENTICATION_CLASSES": ["oauth2_provider.contrib.rest_framework.OAuth2Authentication"],
    "DEFAULT_PERMISSION_CLASSES": ["rest_framework.permissions.IsAuthenticated"],
}
CACHES = {"default": {"BACKEND": "django.core.cache.backends.db.DatabaseCache", "LOCATION": "account_cache"}}
LANGUAGE_CODE = "de"
TIME_ZONE = "UTC"
STATIC_URL = "/static/"
STATIC_ROOT = BASE_DIR / "staticfiles"
STATICFILES_DIRS = [BASE_DIR / "static"]
DEFAULT_AUTO_FIELD = "django.db.models.BigAutoField"
SESSION_COOKIE_SECURE = CSRF_COOKIE_SECURE = not DEBUG
SESSION_COOKIE_HTTPONLY = True
SESSION_COOKIE_SAMESITE = "Lax"
SECURE_SSL_REDIRECT = not DEBUG
SECURE_HSTS_SECONDS = 31536000 if not DEBUG else 0
SECURE_HSTS_INCLUDE_SUBDOMAINS = not DEBUG
SECURE_HSTS_PRELOAD = not DEBUG
SECURE_REFERRER_POLICY = "same-origin"
X_FRAME_OPTIONS = "DENY"
DATA_UPLOAD_MAX_MEMORY_SIZE = 512 * 1024
