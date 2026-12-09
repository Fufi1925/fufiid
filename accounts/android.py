import base64
import json

from allauth.mfa.adapter import get_adapter
from django.conf import settings
from fido2.rpid import verify_rp_id
from fido2.server import Fido2Server

from django.http import FileResponse, Http404, JsonResponse
from django.shortcuts import render
from django.views.decorators.cache import never_cache
from urllib.parse import urlencode
from django.views.decorators.http import require_safe
from django.utils.crypto import salted_hmac

from .models import SecurityEvent


@require_safe
def activity_notice(request):
    if not request.user.is_authenticated:
        return JsonResponse({}, status=401)
    latest = SecurityEvent.objects.filter(user=request.user).order_by("-pk").values_list("pk", flat=True).first()
    # Scope the device's cursor to this account without exposing identity or event details.
    scope = salted_hmac("android-activity-notice", str(request.user.pk), algorithm="sha256").hexdigest()
    return JsonResponse({"account": scope, "latest": latest or 0})


CERTIFICATE = "DA:E9:48:F4:12:4C:74:AE:E3:0D:3E:90:4E:11:21:AC:73:29:97:EB:91:E3:A6:6B:D2:BC:3B:28:18:1F:57:84"
NATIVE_ORIGIN = "android:apk-key-hash:" + base64.urlsafe_b64encode(
    bytes.fromhex(CERTIFICATE.replace(":", ""))
).decode().rstrip("=")


def passkey_server():
    rp = get_adapter().get_public_key_credential_rp_entity()

    def trusted(origin):
        return verify_rp_id(rp["id"], origin) or (
            settings.ISSUER == "https://fufi.eu.pythonanywhere.com" and origin == NATIVE_ORIGIN
        )

    return Fido2Server(rp, verify_origin=trusted)


@require_safe
def asset_links(request):
    return JsonResponse([{
        "relation": ["delegate_permission/common.handle_all_urls",
                     "delegate_permission/common.get_login_creds"],
        "target": {
            "namespace": "android_app", "package_name": "id.fuff.account",
            "sha256_cert_fingerprints": [CERTIFICATE],
        },
    }, {
        "relation": ["delegate_permission/common.handle_all_urls"],
        "target": {
            "namespace": "android_app", "package_name": "id.fuff.authenticator",
            "sha256_cert_fingerprints": [CERTIFICATE],
        },
    }], safe=False)


@require_safe
@never_cache
def codes_callback(request):
    values = {key: request.GET[key] for key in ("code", "state", "error", "iss") if key in request.GET}
    uri = "fuffcodes://login/callback?" + urlencode(values)
    response = render(request, "codes_callback.html", {"return_uri": uri})
    response.headers["Referrer-Policy"] = "no-referrer"
    return response


def update_directory():
    return settings.BASE_DIR / "android" / "fuff-id" / "dist"


@require_safe
def update_info(request):
    try:
        info = json.loads((update_directory() / "update.json").read_text(encoding="utf-8"))
    except FileNotFoundError as error:
        raise Http404 from error
    return JsonResponse({**info, "webRelease": settings.BASE_DIR.name})


@require_safe
def download(request):
    apk = update_directory() / "Fuff-ID.apk"
    return FileResponse(apk.open("rb"), as_attachment=True, filename="Fuff-ID.apk",
                        content_type="application/vnd.android.package-archive")
