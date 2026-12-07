"""Issue a grant only after confirmation of this particular consent request."""
import time
import secrets
from datetime import timedelta
from smtplib import SMTPException
from urllib.parse import urlencode

from allauth.account.signals import authentication_step_completed
from django.dispatch import receiver
from django.core.exceptions import PermissionDenied
from allauth.mfa.models import Authenticator
from allauth.account.models import EmailAddress
from allauth.core import ratelimit
from django.conf import settings
from django.core.mail import send_mail
from django.contrib.auth.decorators import login_required
from django.db import transaction
from django.http import HttpResponseForbidden
from django.shortcuts import redirect, render
from django.urls import reverse
from django.views.decorators.cache import never_cache
from django.views.decorators.http import require_http_methods
from django.utils import timezone
from django.utils.crypto import constant_time_compare
from oauth2_provider.views import AuthorizationView

from .models import PendingConsent, EmailSecondFactor, EmailLoginChallenge
from .mobile import METHOD_DETAILS
from .login_factors import digest

METHODS = {"webauthn": "mfa_reauthenticate_webauthn", "totp": "mfa_reauthenticate",
           "password": "account_reauthenticate"}


def available_factors(user):
    factors = set(Authenticator.objects.filter(user=user).values_list("type", flat=True))
    available = [method for method in ("webauthn", "totp") if method in factors]
    if consent_email(user):
        available.append("email")
    return available or ["password"]


def consent_email(user):
    configured = EmailSecondFactor.objects.filter(user=user).first()
    if not configured or not settings.EMAIL_HOST:
        return None
    return EmailAddress.objects.filter(user=user, email__iexact=configured.address,
                                       verified=True).values_list("email", flat=True).first()


def confirmation_url(pending):
    if pending.method == "email":
        return reverse("consent_email", args=[pending.pk])
    target = reverse("finish_consent", args=[pending.pk])
    return reverse(METHODS[pending.method]) + "?" + urlencode({"next": target})


@login_required
@never_cache
@require_http_methods(["GET", "POST"])
@transaction.atomic
def methods(request, pk):
    pending = PendingConsent.objects.filter(pk=pk, user=request.user, confirmed=False,
        session=request.session.session_key, started__gte=time.time() - 300).first()
    if not pending or request.session.get("confirm_consent") != str(pk):
        return HttpResponseForbidden("Freigabe abgelaufen. Starte die Anmeldung erneut.")
    available = available_factors(request.user)
    if request.method == "POST":
        method = request.POST.get("method")
        if method not in available:
            return HttpResponseForbidden("Diese Bestätigung ist nicht eingerichtet.")
        pending.method = method
        pending.save(update_fields=["method"])
        return redirect(confirmation_url(pending))
    options = [
        {"id": method, "label": METHOD_DETAILS[details][0], "description": METHOD_DETAILS[details][1], "icon": METHOD_DETAILS[details][2]}
        for method, details in (("webauthn", "mfa_reauthenticate:webauthn"),
                                ("totp", "mfa_reauthenticate"), ("email", "reauthenticate_by_code"),
                                ("password", "reauthenticate"))
        if method in available
    ]
    return render(request, "mobile/consent_methods.html", {
        "options": options, "back_url": confirmation_url(pending),
    })


@login_required
@never_cache
@require_http_methods(["GET", "POST"])
@transaction.atomic
def email_confirmation(request, pk):
    pending = PendingConsent.objects.select_for_update().filter(
        pk=pk, user=request.user, confirmed=False, method="email",
        session=request.session.session_key, started__gte=time.time() - 300).first()
    address = consent_email(request.user)
    if not pending or request.session.get("confirm_consent") != str(pk) or not address:
        return HttpResponseForbidden("Freigabe abgelaufen. Starte die Anmeldung erneut.")
    error, sent = "", False
    if request.method == "POST":
        key = str(pending.pk)
        if request.POST.get("action") == "send":
            if not ratelimit.consume(request, action="login_failed", key=f"consent-email-send-{request.user.pk}"):
                error = "Zu viele Anfragen. Versuche es später erneut."
            elif EmailLoginChallenge.objects.filter(user=request.user, session_key=key,
                    sent__gt=timezone.now() - timedelta(seconds=45)).exists():
                error = "Warte kurz, bevor du einen neuen Code anforderst."
            else:
                code = f"{secrets.randbelow(1000000):06d}"
                EmailLoginChallenge.objects.filter(user=request.user, session_key=key).delete()
                challenge = EmailLoginChallenge(user=request.user, session_key=key, sent=timezone.now())
                challenge.digest = digest(challenge.pk, code)
                challenge.save()
                try:
                    send_mail("Fuff ID · Freigabecode", f"Dein Fuff-ID-Code: {code}\n\nEr gilt fünf Minuten und kann einmal verwendet werden.",
                              settings.DEFAULT_FROM_EMAIL, [address], fail_silently=False)
                    sent = True
                except (OSError, SMTPException):
                    challenge.delete()
                    error = "Die E-Mail konnte nicht gesendet werden. Versuche es erneut."
        elif request.POST.get("action") == "verify":
            challenge = EmailLoginChallenge.objects.select_for_update().filter(
                user=request.user, session_key=key, sent__gte=timezone.now() - timedelta(minutes=5)).first()
            code = request.POST.get("code", "").strip()
            if not ratelimit.consume(request, action="login_failed", key=f"consent-email-check-{request.user.pk}"):
                error = "Zu viele Versuche. Versuche es später erneut."
            elif challenge and challenge.attempts < 5 and len(code) == 6 and code.isascii() and code.isdigit() and constant_time_compare(challenge.digest, digest(challenge.pk, code)):
                challenge.delete()
                pending.confirmed = True
                pending.save(update_fields=["confirmed"])
                return redirect("finish_consent", pk=pk)
            else:
                if challenge:
                    challenge.attempts = min(challenge.attempts + 1, 5)
                    challenge.save(update_fields=["attempts"])
                error = "Der Code ist falsch oder abgelaufen."
    return render(request, "mobile/consent_email.html", {
        "back_url": reverse("consent_methods", args=[pk]), "error": error, "sent": sent,
    })


class ConfirmedAuthorization(AuthorizationView):
    def get(self, request, *args, **kwargs):
        request.GET = request.GET.copy()
        request.GET["approval_prompt"] = "force"
        return super().get(request, *args, **kwargs)

    def create_authorization_response(self, request, scopes, credentials, allow):
        if request.method == "GET" and allow:
            raise PermissionDenied
        return super().create_authorization_response(request, scopes, credentials, allow)

    def form_valid(self, form):
        if not form.cleaned_data["allow"]:
            return super().form_valid(form)
        user = self.request.user
        available = available_factors(user)
        method = self.request.POST.get("confirm_with") or available[0]
        if method not in available:
            return HttpResponseForbidden("Diese Bestätigung ist nicht eingerichtet.")
        now = time.time()
        PendingConsent.objects.filter(started__lt=now - 300).delete()
        pending = PendingConsent.objects.create(user=user, session=self.request.session.session_key,
            fields={name: form.data[name] for name in form.fields if name in form.data},
            method=method, started=now)
        # One outstanding ceremony per session, including across browser tabs.
        self.request.session["confirm_consent"] = str(pending.pk)
        return redirect(confirmation_url(pending))

    def get_context_data(self, **kwargs):
        context = super().get_context_data(**kwargs)
        context["factors"] = list(Authenticator.objects.filter(user=self.request.user)
                                  .values_list("type", flat=True))
        if consent_email(self.request.user):
            context["factors"].append("email")
        return context


@receiver(authentication_step_completed)
def bind_confirmation(sender, request, method, user, reauthenticated=False, **kwargs):
    if not reauthenticated:
        return
    pending_id = request.session.get("confirm_consent")
    if not pending_id:
        return
    factor = kwargs.get("type") if method == "mfa" else method
    target = reverse("finish_consent", args=[pending_id])
    if request.POST.get("next") != target:
        return
    PendingConsent.objects.filter(pk=pending_id, user=user, session=request.session.session_key,
        method=factor, started__gte=time.time() - 300).update(confirmed=True)


@login_required
@never_cache
@transaction.atomic
def finish(request, pk):
    denied = HttpResponseForbidden("Freigabe abgelaufen. Starte die Anmeldung in der App erneut.")
    if request.session.get("confirm_consent") != str(pk):
        return denied
    pending = PendingConsent.objects.filter(pk=pk, user=request.user,
        session=request.session.session_key, started__gte=time.time() - 300).first()
    if not pending:
        return denied
    if not pending.confirmed:
        return denied
    pending.delete()
    del request.session["confirm_consent"]
    # Revalidate the original POST using DOT before issuing its short-lived code.
    request.method = "POST"
    request.POST = pending.fields
    return AuthorizationView.as_view()(request)
