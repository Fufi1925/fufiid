from allauth.mfa.models import Authenticator
from django.core.management.base import BaseCommand
from django.db import connection, transaction

from accounts.mfa_protection import PREFIX, protect, unprotect


def encrypted_fields(authenticator):
    data = authenticator.data.copy()
    for name in ("secret", "seed"):
        if name in data:
            value = data[name]
            unprotect(value)
            if not value.startswith(PREFIX):
                data[name] = protect(value)
    if "migrated_codes" in data:
        codes = []
        for value in data["migrated_codes"]:
            unprotect(value)
            codes.append(value if value.startswith(PREFIX) else protect(value))
        data["migrated_codes"] = codes
    return data


class Command(BaseCommand):
    help = "Encrypt existing TOTP and recovery secrets, preserving authenticator state."

    @transaction.atomic
    def handle(self, *args, **options):
        if connection.vendor == "sqlite":
            with connection.cursor() as cursor:
                cursor.execute("PRAGMA secure_delete = ON")
        updated = 0
        authenticators = Authenticator.objects.filter(
            type__in=(Authenticator.Type.TOTP, Authenticator.Type.RECOVERY_CODES),
        ).select_for_update().order_by("pk")
        for authenticator in authenticators.iterator(chunk_size=100):
            data = encrypted_fields(authenticator)
            if data != authenticator.data:
                authenticator.data = data
                authenticator.save(update_fields=["data"])
                updated += 1
        self.stdout.write(f"MFA storage checked. Updated authenticators: {updated}.")
