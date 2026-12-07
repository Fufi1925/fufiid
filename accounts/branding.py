from urllib.parse import parse_qs, urlsplit

from django.http import Http404, HttpResponse, JsonResponse
from django.shortcuts import get_object_or_404
from django.urls import reverse
from django.views.decorators.http import require_safe

from .models import AppPolicy


def branding(request):
    if request.path not in {reverse("account_login"), reverse("account_signup")}:
        return {}
    try:
        origin = urlsplit(request.build_absolute_uri("/"))
        target = urlsplit(request.POST.get("next") or request.GET.get("next") or "")
    except ValueError:
        return {}
    if (target.scheme, target.netloc) not in {("", ""), (origin.scheme, origin.netloc)}:
        return {}
    if target.path != reverse("oauth2_provider:authorize"):
        return {}
    query = parse_qs(target.query)
    client = query.get("client_id", [""])[0]
    redirect = query.get("redirect_uri", [""])[0]
    policy = AppPolicy.objects.select_related("application").filter(application__client_id=client).first()
    if policy:
        registered = policy.application.redirect_uris.split()
        if redirect in registered or (not redirect and len(registered) == 1):
            return {"app_brand": policy.application}
    return {}


@require_safe
def metadata(request, client_id):
    policy = get_object_or_404(AppPolicy.objects.select_related("application"), application__client_id=client_id)
    return JsonResponse({
        "name": policy.application.name,
        "logo_url": request.build_absolute_uri(reverse("app_logo", args=[client_id])) if policy.icon else None,
    })


@require_safe
def logo(request, client_id):
    policy = get_object_or_404(AppPolicy, application__client_id=client_id)
    if not policy.icon:
        raise Http404
    return HttpResponse(bytes(policy.icon), content_type="image/jpeg")
