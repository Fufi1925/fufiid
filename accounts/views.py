from datetime import timedelta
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
from django.db.models import Q
from django.http import Http404, HttpResponse, JsonResponse
from django.shortcuts import get_object_or_404, redirect, render
from django.utils import timezone
from django.views.decorators.cache import never_cache
from django.views.decorators.http import require_POST, require_safe
from oauth2_provider.models import AccessToken, Grant, IDToken, RefreshToken
from PIL import Image, ImageOps

from .account_overview import connected_apps, mask_email
from .models import AppRecord, DeviceSession, EmailSecondFactor, SecurityEvent, User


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
    mobile_app = "FuffIDAndroid/2" in request.headers.get("User-Agent", "")
    context = {"section": section, "mobile_app": mobile_app}
    if mobile_app:
        context["masked_email"] = mask_email(user.email)
        context["display_username"] = mask_email(user.username) if "@" in user.username else user.username
    if request.method == "POST" and section == "uebersicht":
        section = context["section"] = "profil"
    if section == "profil":
        form = ProfileForm(
            request.POST if request.method == "POST" else None,
            request.FILES if request.method == "POST" else None,
            instance=user,
        )
        if request.method == "POST" and form.is_valid():
            if mobile_app and request.GET.get("edit") == "picture":
                picture = form.cleaned_data["picture"]
                if not picture:
                    form.add_error("picture", "Wähle ein Bild aus.")
                    return render(request, "dashboard.html", {
                        **context, "form": form, "email_verified": verified_email(user),
                    })
                User.objects.filter(pk=user.pk).update(avatar=picture)
            elif mobile_app and request.GET.get("edit") == "name":
                User.objects.filter(pk=user.pk).update(
                    first_name=form.cleaned_data["first_name"], last_name=form.cleaned_data["last_name"],
                )
            else:
                if form.cleaned_data["picture"]:
                    user.avatar = form.cleaned_data["picture"]
                form.save()
            messages.success(request, "Profil gespeichert.")
            return redirect("account_profile")
        context["form"] = form
        if mobile_app:
            context["email_verified"] = verified_email(user)
    elif section == "geraete":
        devices = active_devices(user)
        device_filter = request.GET.get("filter", "")
        if device_filter == "current":
            devices = devices.filter(key=request.session.session_key)
        elif device_filter == "other":
            devices = devices.exclude(key=request.session.session_key)
        context.update(devices=devices, device_filter=device_filter)
    elif section == "apps":
        connections = list(connected_apps(user).values())
        if mobile_app:
            query = request.GET.get("q", "").strip()[:100]
            order = request.GET.get("sort", "recent")
            has_data = request.GET.get("data") == "1"
            connections = [
                entry for entry in connections
                if query.casefold() in entry["app"].name.casefold() and (not has_data or entry["records"])
            ]
            if order == "name":
                connections.sort(key=lambda entry: (entry["app"].name.casefold(), entry["app"].pk))
            context.update(app_query=query, app_order=order, app_has_data=has_data)
        context["connections"] = connections
        context["records"] = AppRecord.objects.filter(
            user=user, deleted=False,
        ).select_related("application").order_by("key")
    elif section == "sicherheit":
        context["events"] = SecurityEvent.objects.filter(user=user).order_by("-created")[:30]
    elif section == "einstellungen":
        context["mail_configured"] = bool(settings.EMAIL_HOST)
        if mobile_app:
            methods = authentication_methods(user)
            context["passkeys_count"] = methods.count("webauthn")
            context["has_totp"] = "totp" in methods
            context["has_recovery_codes"] = "recovery_codes" in methods
            context["email_verified"] = verified_email(user)
            context["connection_count"] = len(connected_apps(user))
            context["last_login"] = user.last_login
    return render(request, "dashboard.html", context)


def activity_filters(request):
    category = request.GET.get("filter", "")
    query = request.GET.get("q", "").strip()[:100]
    period = request.GET.get("period", "")
    events = SecurityEvent.objects.filter(user=request.user).order_by("-created", "-pk")
    login = Q(action__in=("Anmeldung", "Abmeldung"))
    sessions = Q(action__in=("Sitzung beendet", "Alle Geräte abgemeldet", "Andere Sitzungen beendet"))
    if category == "login":
        events = events.filter(login)
    elif category == "security":
        events = events.exclude(login)
    elif category == "sessions":
        events = events.filter(sessions)
    elif category == "apps":
        events = events.filter(action="App-Zugriff widerrufen")
    else:
        category = ""
    if period in ("7", "30", "90"):
        events = events.filter(created__gte=timezone.now() - timedelta(days=int(period)))
    else:
        period = ""
    if query:
        events = events.filter(Q(action__icontains=query) | Q(detail__icontains=query))
    return events, {"category": category, "query": query, "period": period}


@login_required
@require_safe
@never_cache
def activity(request):
    events, filters = activity_filters(request)
    return render(request, "mobile/activity.html", {
        **filters,
        "section": "einstellungen",
        "activity_categories": (("", "Alle"), ("login", "Anmeldungen"), ("security", "Sicherheit"),
                                ("sessions", "Sitzungen"), ("apps", "App-Zugriff")),
        "activity_periods": ("7", "30", "90"),
        "events": Paginator(events, 20).get_page(request.GET.get("page")),
    })


def json_download(filename, data):
    return JsonResponse(data, json_dumps_params={"ensure_ascii": False}, headers={
        "Content-Disposition": f'attachment; filename="{filename}"',
    })


@login_required
@require_safe
@never_cache
def activity_export(request):
    events, filters = activity_filters(request)
    limit = 1000
    rows = list(events.values("action", "detail", "created")[:limit + 1])
    return json_download("fuff-id-aktivitaet.json", {
        "filter": filters, "events": rows[:limit], "truncated": len(rows) > limit,
    })


def active_devices(user):
    active_sessions = Session.objects.filter(expire_date__gt=timezone.now()).values("session_key")
    return DeviceSession.objects.filter(user=user, key__in=active_sessions).order_by("-created")


def verified_email(user):
    return EmailAddress.objects.filter(user=user, email__iexact=user.email, verified=True).exists()


def authentication_methods(user):
    from allauth.mfa.models import Authenticator

    return list(Authenticator.objects.filter(user=user).values_list("type", flat=True))


@login_required
@require_safe
@never_cache
def account_check(request):
    user = request.user
    methods = authentication_methods(user)
    connections = connected_apps(user).values()
    privacy = request.GET.get("view") == "privacy"
    return render(request, "mobile/account_check.html", {
        "section": "einstellungen", "privacy": privacy,
        "email_verified": verified_email(user), "passkeys": methods.count("webauthn"),
        "totp": "totp" in methods, "recovery": "recovery_codes" in methods,
        "email_factor": EmailSecondFactor.objects.filter(user=user, address__iexact=user.email).exists(),
        "devices": active_devices(user).count(),
        "connections": [entry for entry in connections if entry["shares_email"]],
    })


@login_required
@require_safe
@never_cache
def account_export(request):
    user = request.user
    return json_download("fuff-id-konto.json", {
        "id": user.pk, "username": mask_email(user.username) if "@" in user.username else user.username,
        "name": user.get_full_name(), "email": mask_email(user.email),
        "joined": user.date_joined, "email_verified": verified_email(user),
        "methods": authentication_methods(user), "active_devices": active_devices(user).count(),
        "apps": [entry["app"].name for entry in connected_apps(user).values()],
    })


@login_required
@require_POST
@transaction.atomic
def end_other_devices(request):
    devices = DeviceSession.objects.filter(user=request.user).exclude(key=request.session.session_key)
    keys = list(devices.values_list("key", flat=True))
    Session.objects.filter(session_key__in=keys).delete()
    devices.filter(key__in=keys).delete()
    if keys:
        SecurityEvent.objects.create(user=request.user, action="Andere Sitzungen beendet")
    messages.success(request, "Andere Sitzungen wurden abgemeldet." if keys else "Keine anderen Sitzungen vorhanden.")
    return redirect("account_devices")


@login_required
@require_POST
def remove_avatar(request):
    User.objects.filter(pk=request.user.pk).update(avatar=b"")
    messages.success(request, "Profilbild entfernt.")
    return redirect("account_profile")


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
    if request.GET.get("format") == "json":
        return json_download("fuff-id-app-zugriff.json", {
            "app": entry["app"].name, "latest_access": entry["latest_token"],
            "permissions": entry["permissions"], "record_count": entry["records"],
        })
    return render(request, "mobile/app_detail.html", {
        "section": "apps", "entry": entry, "app_records": records,
    })


@login_required
@require_safe
@never_cache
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
