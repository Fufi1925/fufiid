from allauth.account.forms import LoginForm, SignupForm
from django import forms
from django.conf import settings

from .models import TestParticipant


class AccountLoginForm(LoginForm):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        self.fields["login"].widget.attrs["placeholder"] = "z. B. alex@beispiel.de"
        self.fields["login"].widget.attrs.update(autocapitalize="off", spellcheck="false", enterkeyhint="next")
        self.fields["password"].widget.attrs.pop("placeholder", None)
        self.fields["password"].widget.attrs["enterkeyhint"] = "go"


class ParticipantSignupForm(SignupForm):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        for name, example in (("email", "z. B. alex@beispiel.de"),
                              ("username", "z. B. alex_mond")):
            if name in self.fields:
                self.fields[name].widget.attrs["placeholder"] = example
        if "email" in self.fields:
            self.fields["email"].widget.attrs.update(autocapitalize="off", spellcheck="false")
        if "username" in self.fields:
            self.fields["username"].widget.attrs.update(autocapitalize="off", spellcheck="false")
        for name in ("password1", "password2"):
            if name in self.fields:
                self.fields[name].widget.attrs.pop("placeholder", None)


    @property
    def invite_only(self):
        return settings.ACCOUNTS_INVITE_ONLY

    def clean_email(self):
        email = super().clean_email()
        if settings.ACCOUNTS_INVITE_ONLY and not TestParticipant.objects.filter(email__iexact=email).exists():
            raise forms.ValidationError("Diese Adresse ist für den geschlossenen Test noch nicht freigegeben.")
        return email
