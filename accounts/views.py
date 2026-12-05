from io import BytesIO

from allauth.account.models import EmailAddress
from allauth.account.decorators import reauthentication_required
from allauth.account.views import password_reset as allauth_password_reset
from django import forms
from django.conf import settings
from django.contrib import messages
from django.core.paginator import Paginator
from django.contrib.auth import logout
from django.contrib.auth.decorators import login_required
from django.contrib.sessions.models import Session
from django.db import DatabaseError, connection, transaction
from django.http import Http404, HttpResponse, JsonResponse
from django.shortcuts import get_object_or_404, redirect, render
from django.utils import timezone
from django.views.decorators.cache import never_cache
from django.views.decorators.http import require_POST, require_safe
from oauth2_provider.models import AccessToken, Grant, IDToken, RefreshToken
from PIL import Image, ImageOps

from .account_overview import connected_apps
from .models import AppRecord, DeviceSession, SecurityEvent, User


class ProfileForm(forms.ModelForm):
    first_name = forms.CharField(label="Vorname", max_length=150, required=False)
    last_name = forms.CharField(label="Nachname", max_length=150, required=False)
    picture = forms.ImageField(label="Profilbild", required=False)

    class Meta:
        model = User
        fields = ["first_name", "last_name"]
        labels = {"first_name": "Vorname", "last_name": "Nachname"}

    def clean_picture(self):
        picture = self.cleaned_data["picture"]
        if not picture:
            return None
        image = picture.image
        if picture.size > 256000 or image.width * image.height > 4_000_000:
            raise forms.ValidationError("Das Bild darf höchstens 250 KiB und 4 Megapixel groß sein.")
        picture.seek(0)
        with Image.open(picture) as original:
            thumbnail = ImageOps.exif_transpose(original).convert("RGB")
            thumbnail.thumbnail((256, 256))
            result = BytesIO()
            thumbnail.save(result, "JPEG", quality=85)
        return result.getvalue()


def revoke_sessions(user):
    devices = DeviceSession.objects.filter(user=user)
    Session.objects.filter(session_key__in=list(devices.values_list("key", flat=True))).delete()
    devices.delete()


def revoke_tokens(user, app_id=None):
    for model in (RefreshToken, AccessToken, Grant, IDToken):
        tokens = model.objects.filter(user=user)
        if app_id:
            tokens = tokens.filter(application_id=app_id)
        tokens.delete()


def home(request):
    if request.method == "POST" and request.user.is_authenticated:
        return dashboard(request)
    return render(request, "home.html")


@login_required
def dashboard(request, section="uebersicht"):
    user = request.user
    context = {"section": section}
    if request.method == "POST" and section == "uebersicht":
        section = context["section"] = "profil"
    if section == "profil":
        form = ProfileForm(
            request.POST if request.method == "POST" else None,
            request.FILES if request.method == "POST" else None,
            instance=user,
        )
        if request.method == "POST" and form.is_valid():
            if form.cleaned_data["picture"]:
                user.avatar = form.cleaned_data["picture"]
            form.save()
            messages.success(request, "Profil gespeichert.")
            return redirect("account_profile")
        context["form"] = form
    elif section == "geraete":
        active_sessions = Session.objects.filter(expire_date__gt=timezone.now()).values("session_key")
        context["devices"] = DeviceSession.objects.filter(
            user=user, key__in=active_sessions,
        ).order_by("-created")
    elif section == "apps":
        context["connections"] = connected_apps(user).values()
        context["records"] = AppRecord.objects.filter(
            user=user, deleted=False,
        ).select_related("application").order_by("key")
    elif section == "sicherheit":
        context["events"] = SecurityEvent.objects.filter(user=user).order_by("-created")[:30]
    elif section == "einstellungen":
        context["mail_configured"] = bool(settings.EMAIL_HOST)
        if "FuffIDAndroid/2" in request.headers.get("User-Agent", ""):
            from allauth.mfa.models import Authenticator

            methods = list(Authenticator.objects.filter(user=user).values_list("type", flat=True))
            context["passkeys_count"] = methods.count("webauthn")
            context["has_totp"] = "totp" in methods
            context["has_recovery_codes"] = "recovery_codes" in methods
            context["email_verified"] = EmailAddress.objects.filter(user=user, email__iexact=user.email, verified=True).exists()
            context["connection_count"] = len(connected_apps(user))
            context["last_login"] = user.last_login
    return render(request, "dashboard.html", context)


@login_required
@require_safe
@never_cache
def activity(request):
    category = request.GET.get("filter", "")
    if category not in ("login", "security"):
        category = ""
    events = SecurityEvent.objects.filter(user=request.user).order_by("-created", "-pk")
    if category == "login":
        events = events.filter(action__in=("Anmeldung", "Abmeldung"))
    elif category == "security":
        events = events.exclude(action__in=("Anmeldung", "Abmeldung"))
    return render(request, "mobile/activity.html", {
        "section": "einstellungen",
        "category": category,
        "events": Paginator(events, 20).get_page(request.GET.get("page")),
    })


@login_required
@require_safe
@never_cache
def app_detail(request, pk):
    entry = connected_apps(request.user).get(pk)
    if entry is None:
        raise Http404
    records = AppRecord.objects.filter(
        user=request.user, application_id=pk, deleted=False,
    ).order_by("key").only("key", "updated")
    return render(request, "mobile/app_detail.html", {
        "section": "apps", "entry": entry, "app_records": records,
    })


@login_required
def avatar(request):
    if not request.user.avatar:
        raise Http404
    return HttpResponse(bytes(request.user.avatar), content_type="image/jpeg")


@login_required
@require_POST
@transaction.atomic
def end_device(request, pk):
    device = get_object_or_404(DeviceSession, pk=pk, user=request.user)
    if device.key == request.session.session_key:
        logout(request)
        return redirect("account_login")
    Session.objects.filter(session_key=device.key).delete()
    device.delete()
    SecurityEvent.objects.create(user=request.user, action="Sitzung beendet")
    messages.success(request, "Sitzung beendet.")
    return redirect("account_devices")


@login_required
@require_POST
@transaction.atomic
def end_all(request):
    revoke_sessions(request.user)
    revoke_tokens(request.user)
    SecurityEvent.objects.create(user=request.user, action="Alle Geräte abgemeldet")
    logout(request)
    return redirect("account_login")


@login_required
@require_POST
@transaction.atomic
def disconnect(request, pk):
    revoke_tokens(request.user, pk)
    SecurityEvent.objects.create(user=request.user, action="App-Zugriff widerrufen")
    messages.success(request, "App-Zugriff widerrufen.")
    return redirect("account_apps")


@login_required
@reauthentication_required
def delete_account(request):
    if request.method == "POST":
        with transaction.atomic():
            user = request.user
            revoke_sessions(user)
            logout(request)
            user.delete()
        return redirect("account_login")
    return render(request, "delete.html")


def database_available():
    try:
        with connection.cursor() as cursor:
            cursor.execute("SELECT id FROM accounts_user LIMIT 1")
    except DatabaseError:
        return False
    return True


@require_safe
@never_cache
def health(request):
    available = database_available()
    return JsonResponse({"status": "ok" if available else "unavailable"}, status=200 if available else 503)


@require_safe
@never_cache
def status_page(request):
    available = database_available()
    return render(request, "status.html", {
        "available": available,
        "checked_at": timezone.now(),
    }, status=200 if available else 503)


def password_reset(request):
    if settings.EMAIL_HOST:
        return allauth_password_reset(request)
    return redirect("/recovery/")


@require_safe
def recovery(request):
    if settings.EMAIL_HOST:
        return redirect("account_reset_password")
    return render(request, "recovery.html")


@require_safe
@never_cache
def fusch_callback(request):
    from urllib.parse import urlencode

    values = {key: request.GET[key] for key in ("code", "state", "error") if key in request.GET}
    uri = "fuschid://login/callback?" + urlencode(values)
    response = render(request, "fusch_callback.html", {"return_uri": uri})
    response.headers["Referrer-Policy"] = "no-referrer"
    return response
