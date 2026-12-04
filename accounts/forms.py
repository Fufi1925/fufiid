from allauth.account.forms import SignupForm
from django import forms
from django.conf import settings

from .models import TestParticipant


class ParticipantSignupForm(SignupForm):
    @property
    def invite_only(self):
        return settings.ACCOUNTS_INVITE_ONLY

    def clean_email(self):
        email = super().clean_email()
        if settings.ACCOUNTS_INVITE_ONLY and not TestParticipant.objects.filter(email__iexact=email).exists():
            raise forms.ValidationError("Diese Adresse ist für den geschlossenen Test noch nicht freigegeben.")
        return email
