from django.db.models import Count, Q
from django.utils import timezone
from oauth2_provider.models import AccessToken, refresh_token_expire_timedelta

from .models import AppRecord


SCOPE_LABELS = {
    "openid": "Mit Fuff ID anmelden",
    "profile": "Benutzernamen lesen",
    "email": "Bestätigte E-Mail-Adresse lesen",
    "data": "Daten dieser App verwalten",
}


def connected_apps(user):
    now = timezone.now()
    renewable = Q(refresh_token__revoked__isnull=True, refresh_token__isnull=False)
    lifetime = refresh_token_expire_timedelta()
    if lifetime:
        renewable &= Q(expires__gt=now - lifetime)
    tokens = AccessToken.objects.filter(
        Q(expires__gt=now) | renewable, user=user, application__isnull=False,
    ).select_related("application", "application__apppolicy").order_by("-created")
    connections = {}
    for token in tokens:
        app = token.application
        connection = connections.setdefault(app.pk, {
            "app": app, "latest_token": token.created, "scopes": set(), "records": 0,
        })
        connection["scopes"].update(token.scope.split())
    counts = AppRecord.objects.filter(
        user=user, deleted=False, application_id__in=connections,
    ).values("application_id").annotate(total=Count("pk"))
    for entry in counts:
        connections[entry["application_id"]]["records"] = entry["total"]
    for entry in connections.values():
        entry["permissions"] = [
            SCOPE_LABELS.get(scope, scope) for scope in sorted(entry.pop("scopes"))
        ]
    return connections


def session_label(request):
    agent = request.headers.get("User-Agent", "").lower()
    if "fuffidandroid/" in agent:
        return "Fuff ID · Android"
    browser = next((title for marker, title in (
        ("edg", "Edge"), ("firefox", "Firefox"), ("crios", "Chrome"),
        ("chrome", "Chrome"), ("safari", "Safari"),
    ) if marker in agent), "Browser")
    platform = next((title for marker, title in (
        ("android", "Android"), ("iphone", "iPhone"), ("ipad", "iPad"),
        ("windows", "Windows"), ("macintosh", "macOS"), ("linux", "Linux"),
    ) if marker in agent), "")
    return f"{browser} · {platform}" if platform else browser
