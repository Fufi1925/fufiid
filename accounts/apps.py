from django.apps import AppConfig


class AccountsConfig(AppConfig):
    name = "accounts"

    def ready(self):
        from . import signals
        from allauth.mfa.webauthn.internal import auth
        from django.conf import settings
        from .android import passkey_server

        # The pinned allauth version has no factory setting for Android origins.
        if not settings.DEBUG:
            auth.get_server = passkey_server
