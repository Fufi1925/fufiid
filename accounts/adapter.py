import os

from allauth.account.adapter import DefaultAccountAdapter
from django.conf import settings
from django.core.mail import EmailMultiAlternatives
from django.template.loader import render_to_string
from django.urls import reverse

from .mail import ACTIONS, NOTICES


class AccountAdapter(DefaultAccountAdapter):
    def add_message(self, request, level, message_template=None, message_context=None,
                    extra_tags="", message=None):
        if (message_template == "account/messages/logged_in.txt"
                and "FuffIDAndroid/2" in request.headers.get("User-Agent", "")):
            message = "Du bist erfolgreich angemeldet."
            extra_tags = f"{extra_tags} app-signin".strip()
        super().add_message(request, level, message_template, message_context, extra_tags, message)

    def is_open_for_signup(self, request):
        return os.getenv("ACCOUNTS_OPEN_SIGNUP") == "1"

    def get_login_stages(self):
        stages = super().get_login_stages()
        index = stages.index("allauth.mfa.stages.AuthenticateStage")
        stages.insert(index, "accounts.login_factors.SecondFactorStage")
        return stages

    def get_reauthentication_methods(self, user):
        methods = super().get_reauthentication_methods(user)
        from allauth.mfa.models import Authenticator

        # Backup codes are not the only way back into recovery management
        # when the account uses email as its second login factor.
        has_totp = any(method["id"] == "mfa_reauthenticate" for method in methods) and (
            Authenticator.objects.filter(user=user, type=Authenticator.Type.TOTP).exists()
        )
        mfa = [
            method for method in methods
            if method["id"] == "mfa_reauthenticate:webauthn"
            or (method["id"] == "mfa_reauthenticate" and has_totp)
        ]
        # Prefer enrolled authenticators for sensitive actions.
        alternatives = [method for method in methods if method["id"] != "mfa_reauthenticate"]
        return list(reversed(mfa)) or alternatives or methods

    def render_mail(self, template_prefix, email, context, headers=None):
        notice = template_prefix in NOTICES
        content = NOTICES.get(template_prefix) or ACTIONS.get(template_prefix)
        if content is None:
            return super().render_mail(template_prefix, email, context, headers)

        data = {
            **context,
            "title": content.title,
            "body": content.body.format_map(context),
            "button": "Sicherheit prüfen" if notice else content.button,
            "url": (settings.ISSUER + reverse("account_security") if notice
                    else context.get(content.url_key)),
            "notice": notice,
        }
        message = EmailMultiAlternatives(
            subject=f"Fufi ID · {content.title}",
            body=render_to_string("mail/account.txt", data).strip(),
            from_email=self.get_from_email(),
            to=[email] if isinstance(email, str) else email,
            headers=headers,
        )
        message.attach_alternative(render_to_string("mail/account.html", data), "text/html")
        return message
