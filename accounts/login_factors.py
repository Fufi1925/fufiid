import secrets
from smtplib import SMTPException
from datetime import timedelta

from allauth.account.decorators import reauthentication_required
from allauth.account.internal.decorators import login_stage_required
from allauth.account.internal.flows.login import record_authentication
from allauth.account.models import EmailAddress
from allauth.account.stages import LoginStage
from allauth.core import ratelimit
from allauth.mfa.models import Authenticator
from allauth.mfa.recovery_codes.internal.auth import RecoveryCodes
from allauth.mfa.stages import AuthenticateStage
from django.conf import settings
from django.contrib import messages
from django.contrib.auth.decorators import login_required
from django.core.mail import send_mail
from django.db import transaction
from django.http import HttpResponseBadRequest
from django.shortcuts import redirect, render
from django.utils import timezone
from django.utils.crypto import constant_time_compare, salted_hmac
from django.views.decorators.cache import never_cache
from django.views.decorators.http import require_http_methods

from .models import EmailLoginChallenge, EmailSecondFactor, SecurityEvent

LIFETIME = timedelta(minutes=5)


def factors(user):
    return set(Authenticator.objects.filter(user=user).values_list("type", flat=True))


def verified_primary(user):
    return EmailAddress.objects.filter(user=user, primary=True, verified=True).values_list("email", flat=True).first()


class SecondFactorStage(LoginStage):
    key = "fuff_second_factor"
    urlname = "second_factor"

    def handle(self):
        user = self.login.user
        if user and ("totp" in factors(user) or EmailSecondFactor.objects.filter(user=user).exists()):
            return redirect(self.urlname), True
        return None, True


def digest(challenge_id, code):
    return salted_hmac(f"fuff.email-mfa.{challenge_id}", code, algorithm="sha256").hexdigest()


def send_code(request, user, address):
    if not ratelimit.consume(request, action="login_failed", key=f"email-mfa-send-{user.pk}"):
        return "Zu viele Anfragen. Warte kurz und versuche es erneut."
    if not request.session.session_key:
        request.session.save()
    now = timezone.now()
    session = request.session.session_key
    code = f"{secrets.randbelow(1000000):06d}"
    with transaction.atomic():
        user.__class__._default_manager.select_for_update().get(pk=user.pk)
        EmailLoginChallenge.objects.filter(user=user, sent__lt=now - LIFETIME).delete()
        if EmailLoginChallenge.objects.filter(user=user, sent__gt=now - timedelta(seconds=45)).exists():
            return "Warte 45 Sekunden, bevor du einen neuen Code anforderst."
        challenge = EmailLoginChallenge(user=user, session_key=session, sent=now)
        challenge.digest = digest(challenge.pk, code)
        challenge.save()
    try:
        send_mail("Fuff ID · Anmeldecode", f"Dein Fuff-ID-Code: {code}\n\nEr gilt fünf Minuten und kann einmal verwendet werden.",
                  settings.DEFAULT_FROM_EMAIL, [address], fail_silently=False)
    except (OSError, SMTPException):
        challenge.delete()
        return "Die E-Mail konnte gerade nicht gesendet werden."
    EmailLoginChallenge.objects.filter(user=user, session_key=session).exclude(pk=challenge.pk).delete()
    return ""


@transaction.atomic
def verify_email(request, user, code):
    challenge = EmailLoginChallenge.objects.select_for_update().filter(
        user=user, session_key=request.session.session_key, sent__gte=timezone.now() - LIFETIME,
    ).order_by("-sent").first()
    if not challenge or challenge.attempts >= 5:
        return False
    if constant_time_compare(challenge.digest, digest(challenge.pk, code)):
        challenge.delete()
        return True
    challenge.attempts += 1
    challenge.save(update_fields=["attempts"])
    return False


@login_stage_required(stage=SecondFactorStage.key, redirect_urlname="account_login")
@require_http_methods(["GET", "POST"])
def verify(request):
    stage = request._login_stage
    user = stage.login.user
    types = factors(user)
    configured = EmailSecondFactor.objects.filter(user=user).first()
    address = None
    if configured and settings.EMAIL_HOST:
        address = EmailAddress.objects.filter(
            user=user, email__iexact=configured.address, verified=True,
        ).values_list("email", flat=True).first()
    methods = []
    if "totp" in types:
        methods.append(("totp", "Authenticator-App"))
    if address:
        methods.append(("email", "E-Mail-Code"))
    if "recovery_codes" in types:
        methods.append(("recovery_codes", "Wiederherstellungscode"))
    available = dict(methods)
    method = request.GET.get("method", methods[0][0] if methods else "")
    error = ""
    if request.method == "POST":
        method = request.POST.get("method", "")
        code = request.POST.get("code", "").strip()
        if method not in available:
            error = "Wähle eine verfügbare Methode."
        elif request.POST.get("action") == "send" and method == "email":
            error = send_code(request, user, address)
            if not error:
                messages.success(request, "Code gesendet. Er gilt fünf Minuten.")
        elif not code or len(code) > 64:
            error = "Gib einen gültigen Code ein."
        elif not ratelimit.consume(request, action="login_failed", key=f"fuff-second-{user.pk}"):
            error = "Zu viele Versuche. Versuche es später erneut."
        else:
            credential = Authenticator.objects.filter(user=user, type=method).first()
            try:
                valid = (verify_email(request, user, code) if method == "email"
                         else credential is not None and credential.wrap().validate_code(code))
            except Authenticator.DoesNotExist:
                # The code set may have been reset between lookup and verification.
                valid = False
            if valid:
                if credential:
                    credential.record_usage()
                record_authentication(request, user, "mfa", type=method)
                stage.controller.set_handled(AuthenticateStage.key)
                return stage.exit()
            error = "Der Code ist falsch, abgelaufen oder bereits verwendet."
    return render(request, "account/second_factor.html", {
        "methods": methods, "method": method, "method_label": available.get(method), "error": error,
        "show_choices": "options" in request.GET,
    })


@login_required
@never_cache
@require_http_methods(["GET"])
def settings_page(request):
    user = request.user
    address = verified_primary(user)
    configured = EmailSecondFactor.objects.filter(user=user).first()
    types = factors(user)
    return render(request, "account/two_factor_settings.html", {
        "email_active": bool(configured), "available_email": address and bool(settings.EMAIL_HOST),
        "can_update_email": bool(configured and address and settings.EMAIL_HOST and
                                 configured.address.casefold() != address.casefold()),
        "has_totp": "totp" in types, "has_recovery": "recovery_codes" in types,
        "section": "einstellungen",
    })


@login_required
@reauthentication_required
@require_http_methods(["POST"])
@transaction.atomic
def update_email(request):
    user = request.user
    user.__class__._default_manager.select_for_update().get(pk=user.pk)
    operation = request.POST.get("action")
    if operation not in {"enable", "disable"}:
        return HttpResponseBadRequest()
    if operation == "enable":
        address = verified_primary(user)
        if not address or not settings.EMAIL_HOST:
            messages.error(request, "Bestätige zuerst deine Hauptadresse.")
            return redirect("two_factor_settings")
        EmailSecondFactor.objects.update_or_create(user=user, defaults={"address": address})
        RecoveryCodes.activate(user)
        action = "E-Mail-Zwei-Faktor aktiviert"
    else:
        EmailSecondFactor.objects.filter(user=user).delete()
        if not factors(user).intersection({"totp", "webauthn"}):
            Authenticator.objects.filter(user=user, type="recovery_codes").delete()
        action = "E-Mail-Zwei-Faktor deaktiviert"
    EmailLoginChallenge.objects.filter(user=user).delete()
    SecurityEvent.objects.create(user=user, action=action)
    messages.success(request, action + ".")
    return redirect("two_factor_settings")
