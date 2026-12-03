from django.core.management.base import BaseCommand
from django.db import transaction
from oauth2_provider.models import get_application_model

from accounts.models import AppPolicy


class Command(BaseCommand):
    help = "Register the independent test application"

    def add_arguments(self, parser):
        parser.add_argument("--callback", default="http://127.0.0.1:3100/callback")

    @transaction.atomic
    def handle(self, *args, **options):
        model = get_application_model()
        application = model(
            name="Textspeicher", redirect_uris=options["callback"],
            client_type=model.CLIENT_PUBLIC, authorization_grant_type=model.GRANT_AUTHORIZATION_CODE,
            algorithm=model.RS256_ALGORITHM, client_secret="",
        )
        application.full_clean()
        application.save()
        AppPolicy.objects.create(application=application, scopes="openid profile data")
        self.stdout.write(application.client_id)
