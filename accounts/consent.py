"""Issue a grant only after confirmation of this particular consent request."""
import time
from urllib.parse import urlencode

from allauth.account.signals import authentication_step_completed
from django.dispatch import receiver
from django.core.exceptions import PermissionDenied
from allauth.mfa.models import Authenticator
from django.contrib.auth.decorators import login_required
from django.db import transaction
from django.http import HttpResponseForbidden
from django.shortcuts import redirect
from django.urls import reverse
from django.views.decorators.cache import never_cache
from oauth2_provider.views import AuthorizationView

from .models import PendingConsent

METHODS = {"webauthn": "mfa_reauthenticate_webauthn", "totp": "mfa_reauthenticate",
           "password": "account_reauthenticate"}


class ConfirmedAuthorization(AuthorizationView):
    def get(self, request, *args, **kwargs):
        request.GET = request.GET.copy()
        request.GET["approval_prompt"] = "force"
        return super().get(request, *args, **kwargs)

    def create_authorization_response(self, request, scopes, credentials, allow):
        if request.method == "GET" and allow:
            raise PermissionDenied
        return super().create_authorization_response(request, scopes, credentials, allow)

    def form_valid(self, form):
        if not form.cleaned_data["allow"]:
            return super().form_valid(form)
        user = self.request.user
        factors = set(Authenticator.objects.filter(user=user).values_list("type", flat=True))
        available = [method for method in ("webauthn", "totp") if method in factors] or ["password"]
        method = self.request.POST.get("confirm_with") or available[0]
        if method not in available:
            return HttpResponseForbidden("Diese Bestätigung ist nicht eingerichtet.")
        now = time.time()
        PendingConsent.objects.filter(started__lt=now - 300).delete()
        pending = PendingConsent.objects.create(user=user, session=self.request.session.session_key,
            fields=form.data.dict(), method=method, started=now)
        # One outstanding ceremony per session, including across browser tabs.
        self.request.session["confirm_consent"] = str(pending.pk)
        target = reverse("finish_consent", args=[pending.pk])
        return redirect(reverse(METHODS[method]) + "?" + urlencode({"next": target}))

    def get_context_data(self, **kwargs):
        context = super().get_context_data(**kwargs)
        context["factors"] = list(Authenticator.objects.filter(user=self.request.user)
                                  .values_list("type", flat=True))
        return context


@receiver(authentication_step_completed)
def bind_confirmation(sender, request, method, user, reauthenticated=False, **kwargs):
    if not reauthenticated:
        return
    pending_id = request.session.get("confirm_consent")
    if not pending_id:
        return
    factor = kwargs.get("type") if method == "mfa" else method
    target = reverse("finish_consent", args=[pending_id])
    if request.POST.get("next") != target:
        return
    PendingConsent.objects.filter(pk=pending_id, user=user, session=request.session.session_key,
        method=factor, started__gte=time.time() - 300).update(confirmed=True)


@login_required
@never_cache
@transaction.atomic
def finish(request, pk):
    denied = HttpResponseForbidden("Freigabe abgelaufen. Starte die Anmeldung in der App erneut.")
    if request.session.get("confirm_consent") != str(pk):
        return denied
    pending = PendingConsent.objects.filter(pk=pk, user=request.user,
        session=request.session.session_key, started__gte=time.time() - 300).first()
    if not pending:
        return denied
    if not pending.confirmed:
        return denied
    pending.delete()
    del request.session["confirm_consent"]
    # Revalidate the original POST using DOT before issuing its short-lived code.
    request.method = "POST"
    request.POST = pending.fields
    return AuthorizationView.as_view()(request)
