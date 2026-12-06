from allauth.account import signals
from allauth.mfa import signals as mfa_signals
from django.contrib import messages
from django.contrib.auth.signals import user_logged_in, user_logged_out
from django.dispatch import receiver

from .account_overview import session_label
from .models import DeviceSession, SecurityEvent


@receiver(user_logged_in)
def log_login(sender, request, user, **kwargs):
    DeviceSession.objects.update_or_create(
        key=request.session.session_key,
        defaults={"user": user, "label": request.headers.get("User-Agent", "Unbekannt")[:150]},
    )
    SecurityEvent.objects.create(user=user, action="Anmeldung", detail=session_label(request))


@receiver(signals.user_logged_in)
def show_app_login_confirmation(sender, request, **kwargs):
    if "FuffIDAndroid/2" in request.headers.get("User-Agent", ""):
        messages.success(request, "Du bist erfolgreich angemeldet.")


@receiver(user_logged_out)
def log_logout(sender, request, user, **kwargs):
    if user:
        DeviceSession.objects.filter(user=user, key=request.session.session_key).delete()
        SecurityEvent.objects.create(user=user, action="Abmeldung", detail=session_label(request))


@receiver(signals.password_set)
@receiver(signals.password_changed)
@receiver(signals.password_reset)
def log_password(sender, request, user, **kwargs):
    from .views import revoke_sessions, revoke_tokens

    revoke_sessions(user)
    revoke_tokens(user)
    SecurityEvent.objects.create(user=user, action="Passwort geändert")



@receiver(mfa_signals.authenticator_added)
@receiver(mfa_signals.authenticator_removed)
@receiver(mfa_signals.authenticator_reset)
def log_authenticator_change(sender, user, signal, **kwargs):
    actions = {
        mfa_signals.authenticator_added: "Authentifikator hinzugefügt",
        mfa_signals.authenticator_removed: "Authentifikator entfernt",
        mfa_signals.authenticator_reset: "Authentifikator zurückgesetzt",
    }
    SecurityEvent.objects.create(user=user, action=actions[signal])
