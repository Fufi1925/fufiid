from allauth.account.decorators import reauthentication_required
from allauth.mfa.models import Authenticator
from allauth.mfa.recovery_codes.internal.flows import generate_recovery_codes
from django.contrib.auth.decorators import login_required
from django.db import transaction
from django.shortcuts import redirect, render
from django.views.decorators.cache import never_cache
from django.views.decorators.http import require_http_methods, require_safe

from .models import EmailSecondFactor


def code_set(user):
    return Authenticator.objects.filter(user=user, type=Authenticator.Type.RECOVERY_CODES)


def can_generate(user):
    return (
        Authenticator.objects.filter(user=user, type__in=("totp", "webauthn")).exists()
        or EmailSecondFactor.objects.filter(user=user).exists()
    )


@login_required
@require_safe
@never_cache
def overview(request):
    current = code_set(request.user).first()
    return render(request, "account/recovery_codes.html", {
        "section": "einstellungen",
        "configured": current is not None,
        "unseen": current is not None and not current.wrap().did_view,
        "remaining": len(current.wrap().get_unused_codes()) if current else 0,
        "can_generate": can_generate(request.user),
    })


@login_required
@require_http_methods(["GET", "POST"])
@never_cache
@reauthentication_required(app="allauth.mfa")
@transaction.atomic
def reveal(request):
    agent = request.headers.get("User-Agent", "")
    if "FuffIDAndroid/2" in agent and "FuffIDRecoveryFile/1" not in agent:
        return redirect("mfa_view_recovery_codes")
    current = code_set(request.user).select_for_update().first()
    if current is None or current.wrap().did_view:
        return redirect("mfa_view_recovery_codes")
    if request.method == "POST":
        request.session["recovery_reveal"] = current.pk
        return redirect("reveal_recovery_codes")
    if request.session.pop("recovery_reveal", None) != current.pk:
        return redirect("mfa_view_recovery_codes")
    backup = current.wrap()
    codes = backup.get_unused_codes()
    backup.mark_as_viewed()
    return render(request, "account/recovery_codes_once.html", {"codes": codes})


@login_required
@require_http_methods(["GET", "POST"])
@never_cache
@reauthentication_required(app="allauth.mfa", allow_get=True)
@transaction.atomic
def reset(request):
    if request.method == "POST":
        if can_generate(request.user):
            generate_recovery_codes(request)
        return redirect("mfa_view_recovery_codes")
    return render(request, "account/recovery_codes_reset.html", {
        "configured": code_set(request.user).exists(),
        "can_generate": can_generate(request.user),
    })


@login_required
@require_safe
@never_cache
def legacy_download(request):
    return redirect("mfa_view_recovery_codes")
