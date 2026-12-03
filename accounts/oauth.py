from oauth2_provider.oauth2_validators import OAuth2Validator

from .models import AppPolicy


class AccountValidator(OAuth2Validator):
    def validate_scopes(self, client_id, scopes, client, request, *args, **kwargs):
        allowed = AppPolicy.objects.filter(application_id=client.pk).values_list("scopes", flat=True).first()
        return bool(allowed and set(scopes) <= set(allowed.split())) and super().validate_scopes(
            client_id, scopes, client, request, *args, **kwargs
        )

    def get_additional_claims(self, request):
        if request is not None and "profile" in request.scopes:
            return {"preferred_username": request.user.get_username()}
        return {}
