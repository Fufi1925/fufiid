import os

from allauth.account.adapter import DefaultAccountAdapter
from django.conf import settings
from django.core.mail import EmailMultiAlternatives
from django.template.loader import render_to_string
from django.urls import reverse

from .mail import ACTIONS, NOTICES


class AccountAdapter(DefaultAccountAdapter):
    def is_open_for_signup(self, request):
        return os.getenv("ACCOUNTS_OPEN_SIGNUP") == "1"

    def get_login_stages(self):
        stages = super().get_login_stages()
        index = stages.index("allauth.mfa.stages.AuthenticateStage")
        stages.insert(index, "accounts.login_factors.SecondFactorStage")
        return stages

    def get_reauthentication_methods(self, user):
        methods = super().get_reauthentication_methods(user)
        mfa = [method for method in methods if method["id"].startswith("mfa_reauthenticate")]
        # When a second factor is enrolled, require a registered factor for
        # sensitive actions. A password alone cannot remove that protection.
        return list(reversed(mfa)) or methods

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
