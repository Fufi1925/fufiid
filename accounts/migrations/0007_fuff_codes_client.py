from django.db import migrations

CLIENT = "fuff-codes-android"
CALLBACK = "https://fufi.eu.pythonanywhere.com/fuff-codes/callback/"


def register(apps, schema_editor):
    app = apps.get_model("oauth2_provider", "Application").objects.create(
        client_id=CLIENT, client_secret="", name="Fuff Codes", client_type="public",
        authorization_grant_type="authorization-code", algorithm="RS256", redirect_uris=CALLBACK,
    )
    apps.get_model("accounts", "AppPolicy").objects.create(application_id=app.pk, scopes="openid profile")


def unregister(apps, schema_editor):
    apps.get_model("oauth2_provider", "Application").objects.filter(client_id=CLIENT).delete()


class Migration(migrations.Migration):
    dependencies = [("accounts", "0006_emailloginchallenge_emailsecondfactor"),
                    ("oauth2_provider", "0022_refreshtoken_token_family_index")]
    operations = [migrations.RunPython(register, unregister)]
