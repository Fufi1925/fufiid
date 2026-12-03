import os

from allauth.account.adapter import DefaultAccountAdapter


class AccountAdapter(DefaultAccountAdapter):
    def is_open_for_signup(self, request):
        return os.getenv("ACCOUNTS_OPEN_SIGNUP") == "1"
