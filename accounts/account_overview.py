from django.db.models import Count, Q
from django.utils import timezone
from oauth2_provider.models import AccessToken, refresh_token_expire_timedelta

from .models import AppRecord


SCOPE_LABELS = {
    "openid": "Mit Fuff ID anmelden",
    "profile": "Benutzernamen lesen",
    "picture": "Profilbild lesen",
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
        entry["shares_email"] = "email" in entry["scopes"]
        entry["permissions"] = [
            SCOPE_LABELS.get(scope, scope) for scope in sorted(entry.pop("scopes"))
        ]
    return connections


def session_label(request):
    return device_label(request.headers.get("User-Agent", ""))


def device_label(user_agent):
    agent = user_agent.lower()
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

def mask_email(address):
    local, separator, domain = address.rpartition("@")
    if not separator or not local or not domain:
        return "•••"
    # Keep at least one hidden character in each portion, including short addresses.
    first = local[:2] if len(local) >= 4 else local[:1] if len(local) >= 3 else ""
    last = local[-1:] if len(local) >= 3 else ""
    domain_first = domain[:1] if len(domain) >= 3 else ""
    domain_last = domain[-1:] if len(domain) >= 3 else ""
    return f"{first}•••{last}@{domain_first}•••{domain_last}"
