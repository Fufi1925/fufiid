from django import forms
from django.conf import settings
from django.contrib import admin, messages
from django.contrib.auth.admin import UserAdmin
from django.db import transaction
from django.core.exceptions import ValidationError
from oauth2_provider.models import AccessToken, Grant, IDToken, RefreshToken, get_application_model

from .views import ProfileForm
from .models import AppPolicy, TestParticipant, User


Application = get_application_model()
admin.site.site_header = "fufid · Entwicklerbereich"


class PolicyForm(forms.ModelForm):
    picture = forms.ImageField(label="App-Icon", required=False)

    clean_picture = ProfileForm.clean_picture

    class Meta:
        model = AppPolicy
        fields = ["scopes"]

    def save(self, commit=True):
        policy = super().save(commit=False)
        if self.cleaned_data["picture"]:
            policy.icon = self.cleaned_data["picture"]
        if commit:
            policy.save()
        return policy

    def clean_scopes(self):
        scopes = self.cleaned_data["scopes"].split()
        if "openid" not in scopes or not set(scopes) <= settings.OAUTH2_PROVIDER["SCOPES"].keys():
            raise ValidationError("Erlaubt sind openid (Pflicht), profile, picture, email und data.")
        return " ".join(dict.fromkeys(scopes))


class PolicyInline(admin.StackedInline):
    model = AppPolicy
    form = PolicyForm
    min_num = 1
    max_num = 1
    can_delete = False


class ClientForm(forms.ModelForm):
    class Meta:
        model = Application
        fields = ["name", "redirect_uris", "client_type", "algorithm"]

    def clean(self):
        result = super().clean()
        self.instance.authorization_grant_type = Application.GRANT_AUTHORIZATION_CODE
        self.instance.skip_authorization = False
        if result.get("algorithm") != Application.RS256_ALGORITHM:
            self.add_error("algorithm", "Wähle RS256 für signierte ID-Tokens.")
        if not result.get("redirect_uris"):
            self.add_error("redirect_uris", "Registriere mindestens eine Redirect-URL.")
        return result


if admin.site.is_registered(Application):
    admin.site.unregister(Application)


@admin.register(Application)
class ClientAdmin(admin.ModelAdmin):
    form = ClientForm
    list_display = ["name", "client_id", "client_type"]
    readonly_fields = ["client_id"]
    inlines = [PolicyInline]
    actions = ["revoke_client"]

    def get_readonly_fields(self, request, obj=None):
        return [*self.readonly_fields, "client_type"] if obj else self.readonly_fields

    def save_model(self, request, obj, form, change):
        secret = obj.client_secret
        super().save_model(request, obj, form, change)
        if not change and obj.client_type == Application.CLIENT_CONFIDENTIAL:
            self.message_user(
                request,
                f"Client-Secret (einmalige Anzeige): {secret}",
                level=messages.WARNING,
            )


    @admin.action(description="Alle Zugriffe der ausgewählten Apps widerrufen")
    @transaction.atomic
    def revoke_client(self, request, queryset):
        for model in (RefreshToken, AccessToken, Grant, IDToken):
            model.objects.filter(application_id__in=queryset.values("pk")).delete()


@admin.register(User)
class AccountAdmin(UserAdmin):
    add_fieldsets = UserAdmin.add_fieldsets + (("Kontakt", {"fields": ("email",)}),)


@admin.register(TestParticipant)
class ParticipantAdmin(admin.ModelAdmin):
    search_fields = ["email"]
    list_display = ["email"]
