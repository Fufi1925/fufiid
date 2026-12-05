from allauth.account.models import EmailAddress
from oauth2_provider.oauth2_validators import OAuth2Validator

from .models import AppPolicy


class AccountValidator(OAuth2Validator):
    def validate_scopes(self, client_id, scopes, client, request, *args, **kwargs):
        allowed = AppPolicy.objects.filter(application_id=client.pk).values_list("scopes", flat=True).first()
        return bool(allowed and set(scopes) <= set(allowed.split())) and super().validate_scopes(
            client_id, scopes, client, request, *args, **kwargs
        )

    def get_discovery_claims(self, request):
        return ["sub", "preferred_username", "email", "email_verified"]

    def get_additional_claims(self, request):
        claims = {}
        if request is None:
            return claims
        if "profile" in request.scopes:
            claims["preferred_username"] = request.user.get_username()
        if "email" in request.scopes:
            verified = EmailAddress.objects.filter(user=request.user, primary=True, verified=True).first()
            if verified:
                claims.update(email=verified.email, email_verified=True)
        return claims
