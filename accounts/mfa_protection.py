from functools import lru_cache

from allauth.mfa.adapter import DefaultMFAAdapter
from allauth.mfa.totp.forms import ActivateTOTPForm
from allauth.mfa.totp.internal.auth import SECRET_SESSION_KEY
from allauth.core import context
from cryptography.fernet import Fernet, InvalidToken, MultiFernet
from django.conf import settings
from django.core.exceptions import ImproperlyConfigured

PREFIX = "fernet:v1:"


@lru_cache(maxsize=4)
def cipher_for(keys):
    try:
        return MultiFernet([Fernet(key) for key in keys])
    except ValueError as exc:
        raise ImproperlyConfigured("Invalid or missing MFA encryption key.") from exc


def cipher():
    return cipher_for(settings.ACCOUNTS_MFA_KEYS)


def protect(value):
    return PREFIX + cipher().encrypt(value.encode()).decode("ascii")


def unprotect(value):
    # Older records stay readable during a rolling release and restore.
    if not value.startswith(PREFIX):
        return value
    try:
        return cipher().decrypt(value[len(PREFIX):].encode()).decode()
    except InvalidToken:
        raise ImproperlyConfigured("Unable to decrypt MFA data with the configured keys.") from None


class ProtectedMFAAdapter(DefaultMFAAdapter):
    def can_delete_authenticator(self, authenticator):
        from allauth.mfa.models import Authenticator
        from .models import EmailSecondFactor

        if authenticator.type in {"totp", "webauthn"} and EmailSecondFactor.objects.filter(
            user_id=authenticator.user_id,
        ).exists():
            # allauth also deletes recovery codes when the last supported
            # primary authenticator disappears. Preserve the email fallback.
            return Authenticator.objects.filter(
                user_id=authenticator.user_id, type__in=("totp", "webauthn"),
            ).exclude(pk=authenticator.pk).exists()
        return super().can_delete_authenticator(authenticator)


    def encrypt(self, text):
        return protect(text)

    def decrypt(self, encrypted_text):
        return unprotect(encrypted_text)


class ProtectedActivateTOTPForm(ActivateTOTPForm):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        persisted = self.secret
        self.secret = unprotect(persisted)
        if not persisted.startswith(PREFIX):
            context.request.session[SECRET_SESSION_KEY] = protect(self.secret)
