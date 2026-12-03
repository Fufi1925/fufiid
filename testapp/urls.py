import secrets

import requests
from authlib.integrations.base_client import OAuthError
from authlib.integrations.django_client import OAuth
from django.conf import settings
from django.http import HttpResponse
from django.shortcuts import redirect, render
from django.urls import path
from django.views.decorators.http import require_POST
from joserfc.errors import JoseError

oauth = OAuth()
oidc = oauth.register(
    "accounts", client_id=settings.CLIENT_ID,
    server_metadata_url=settings.ISSUER + "/.well-known/openid-configuration",
    client_kwargs={
        "scope": "openid profile data", "code_challenge_method": "S256",
        "token_endpoint_auth_method": "none", "default_timeout": 10,
    },
)


def login(request):
    request.session.cycle_key()
    return oidc.authorize_redirect(request, settings.ORIGIN + "/callback", nonce=secrets.token_urlsafe(32))


def callback(request):
    try:
        token = oidc.authorize_access_token(request)
        profile = dict(token["userinfo"])
        if profile["iss"] != settings.ISSUER:
            raise ValueError("Unexpected identity provider")
    except (OAuthError, JoseError, ValueError, KeyError, requests.RequestException):
        return HttpResponse("Die Anmeldung konnte nicht bestätigt werden.", status=400)
    request.session.cycle_key()
    request.session["profile"] = profile
    request.session["token"] = token
    return redirect("/")


def home(request):
    token = request.session.get("token")
    if not token:
        return render(request, "textspeicher.html")
    endpoint = settings.ISSUER + "/api/v1/records/note/"
    headers = {"Authorization": "Bearer " + token["access_token"]}
    error = ""
    try:
        if request.method == "POST":
            result = requests.put(endpoint, json={"value": request.POST.get("note", "")}, headers={
                **headers, "If-Match": '"' + request.POST.get("version", "") + '"',
            }, timeout=10)
            if result.ok:
                return redirect("/")
            error = "Der Text konnte nicht gespeichert werden. Prüfe den aktuellen Stand."
        result = requests.get(endpoint, headers=headers, timeout=10)
        if result.status_code in (401, 403):
            request.session.flush()
            return redirect("/login")
        if result.status_code == 404:
            records = requests.get(settings.ISSUER + "/api/v1/records/", headers=headers, timeout=10)
            records.raise_for_status()
            note = next((record for record in records.json() if record["key"] == "note"), {"version": 0})
        else:
            result.raise_for_status()
            note = result.json()
    except requests.RequestException:
        return HttpResponse("Der Datendienst ist vorübergehend nicht erreichbar.", status=502)
    return render(request, "textspeicher.html", {
        "profile": request.session["profile"], "note": note, "error": error,
    })


@require_POST
def sign_out(request):
    token = request.session.get("token", {})
    try:
        value = token.get("refresh_token") or token.get("access_token")
        if value:
            response = requests.post(settings.ISSUER + "/revoke_token/", data={
                "token": value, "client_id": settings.CLIENT_ID,
            }, timeout=10)
            response.raise_for_status()
    except requests.RequestException:
        request.session.flush()
        return HttpResponse("Lokal abgemeldet. Der zentrale Token-Widerruf ist fehlgeschlagen.", status=502)
    request.session.flush()
    return redirect("/")


urlpatterns = [
    path("", home), path("login", login), path("callback", callback), path("logout", sign_out),
]
