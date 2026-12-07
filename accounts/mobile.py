from urllib.parse import urlencode

from allauth.account.adapter import get_adapter
from allauth.account.decorators import reauthentication_required
from allauth.account.views import EmailView
from django.contrib.auth.decorators import login_required
from django.shortcuts import redirect, render
from django.urls import Resolver404, resolve, reverse
from django.utils.http import url_has_allowed_host_and_scheme
from django.utils.decorators import method_decorator
from django.views.decorators.cache import never_cache
from django.views.decorators.http import require_GET


METHOD_DETAILS = {
    "reauthenticate": ("Passwort", "Mit deinem Kontopasswort bestätigen", "lock-keyhole"),
    "reauthenticate_by_code": ("E-Mail-Code", "Sechsstelligen Code per E-Mail erhalten", "mail"),
    "mfa_reauthenticate": ("Authentifizierungscode", "Code aus der Authenticator-App eingeben", "smartphone"),
    "mfa_reauthenticate:webauthn": ("Passkey", "Mit deinem Gerät bestätigen", "key-round"),
}


@require_GET
@login_required
@never_cache
def confirmation_methods(request):
    target = request.GET.get("next", "")
    if not url_has_allowed_host_and_scheme(target, allowed_hosts={request.get_host()},
                                           require_https=request.is_secure()):
        target = ""
    try:
        match = resolve(target) if target.startswith("/") else None
    except Resolver404:
        match = None
    if match and match.url_name == "finish_consent":
        return redirect("consent_methods", pk=match.kwargs["pk"])
    methods = []
    for method in get_adapter(request).get_reauthentication_methods(request.user):
        label, description, icon = METHOD_DETAILS[method["id"]]
        href = method["url"] + ("?" + urlencode({"next": target}) if target else "")
        methods.append({"label": label, "description": description, "icon": icon, "href": href})
    return render(request, "mobile/methods.html", {
        "methods": methods,
        "back_url": reverse("account_settings"),
        "heading": "Bestätigungsmethode wählen",
    })


@require_GET
@login_required
@reauthentication_required
def begin_email_change(request):
    return redirect(reverse("account_email") + "?edit=1")

class ProtectedEmailView(EmailView):
    @method_decorator(reauthentication_required(enabled=lambda request: any(
        name in request.POST for name in ("action_add", "action_primary", "action_remove")
    )))
    def post(self, request, *args, **kwargs):
        return super().post(request, *args, **kwargs)
