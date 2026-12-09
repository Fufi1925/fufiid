import base64
import hashlib
import os
import re
import secrets
from unittest.mock import patch
from urllib.parse import parse_qs, urlencode, urlsplit

from django.contrib.auth import get_user_model
from django.core import mail
from django.core.management import call_command
from django.test import Client, TestCase, override_settings
from django.urls import reverse
from django.utils import timezone
from oauth2_provider.models import AccessToken, get_application_model

from .models import AppPolicy


@override_settings(ALLOWED_HOSTS=["testserver"])
class AccountTests(TestCase):
    def setUp(self):
        call_command("createcachetable")
        self.password = secrets.token_urlsafe(28)
        self.user = get_user_model().objects.create_user("testperson", "test@example.test", self.password)
        self.app = self.application("Test")
        self.other = self.application("Other")

    def application(self, name):
        model = get_application_model()
        application = model.objects.create(
            name=name, client_type=model.CLIENT_PUBLIC, redirect_uris="http://127.0.0.1:3100/callback",
            authorization_grant_type=model.GRANT_AUTHORIZATION_CODE, algorithm=model.RS256_ALGORITHM,
        )
        AppPolicy.objects.create(application=application, scopes="openid profile data")
        return application

    def issue(self, user, app, scope="data"):
        token = secrets.token_urlsafe()
        AccessToken.objects.create(
            user=user, application=app, token=token, scope=scope,
            expires=timezone.now() + timezone.timedelta(minutes=5),
        )
        return {"Authorization": f"Bearer {token}"}

    def test_password_and_session_revocation(self):
        second = Client()
        for client in (self.client, second):
            response = client.post(reverse("account_login"), {"login": self.user.username, "password": self.password})
            self.assertEqual(response.status_code, 302)
            self.assertContains(client.get(reverse("dashboard")), "Hallo, testperson")
        response = self.client.post(reverse("end_all"))
        self.assertEqual(response.status_code, 302)
        self.assertRedirects(second.get("/account/"), "/accounts/login/?next=/account/")
        self.assertTrue(self.user.password.startswith("argon2$argon2id"))

    @patch.dict(os.environ, {"ACCOUNTS_OPEN_SIGNUP": "0"})
    def test_signup_gate(self):
        self.assertContains(self.client.get(reverse("account_signup")), "geschlossen", status_code=200)

    def test_data_isolation_versions_and_revocation(self):
        headers = self.issue(self.user, self.app)
        url = "/api/v1/records/note/"
        create = self.client.put(url, {"value": "persist"}, content_type="application/json",
                                 headers={**headers, "If-Match": '"0"'})
        self.assertEqual(create.status_code, 201)
        self.assertEqual(create.json()["version"], 1)
        self.assertEqual(self.client.get(url, headers=headers).json()["value"], "persist")
        another_user = get_user_model().objects.create_user("another", "another@example.test", self.password)
        for token in (self.issue(another_user, self.app), self.issue(self.user, self.other)):
            self.assertEqual(self.client.get(url, headers=token).status_code, 404)
        self.assertEqual(self.client.get(url, headers=self.issue(self.user, self.app, "openid")).status_code, 403)
        self.assertEqual(self.client.delete(url, headers={**headers, "If-Match": '"0"'}).status_code, 412)
        deleted = self.client.delete(url, headers={**headers, "If-Match": '"1"'})
        self.assertEqual(deleted.json()["version"], 2)
        self.assertIsNone(deleted.json()["value"])
        self.assertEqual(self.client.get(url, headers=headers).status_code, 404)
        self.client.force_login(self.user)
        self.client.post(reverse("disconnect", args=[self.app.pk]))
        self.assertEqual(self.client.get(url, headers=headers).status_code, 401)

    def test_expired_access_token(self):
        headers = self.issue(self.user, self.app)
        AccessToken.objects.filter(user=self.user, application=self.app).update(
            expires=timezone.now() - timezone.timedelta(seconds=1),
        )
        self.assertEqual(self.client.get("/api/v1/records/", headers=headers).status_code, 401)

    def test_password_change_ends_sessions_and_tokens(self):
        self.client.force_login(self.user)
        second = Client()
        second.force_login(self.user)
        token = self.issue(self.user, self.app)
        new_password = secrets.token_urlsafe(28)
        response = self.client.post(reverse("account_change_password"), {
            "oldpassword": self.password, "password1": new_password, "password2": new_password,
        })
        self.assertEqual(response.status_code, 302)
        self.user.refresh_from_db()
        self.assertTrue(self.user.check_password(new_password))
        self.assertRedirects(second.get("/account/"), "/accounts/login/?next=/account/")
        self.assertEqual(self.client.get("/api/v1/records/", headers=token).status_code, 401)

    def test_registration_creates_user_with_uuid(self):
        with patch.dict(os.environ, {"ACCOUNTS_OPEN_SIGNUP": "1"}):
            response = self.client.post(reverse("account_signup"), {
                "username": "new-account", "email": "new@example.test",
                "password1": self.password, "password2": self.password,
            })
        self.assertEqual(response.status_code, 302)
        user = get_user_model().objects.get(username="new-account")
        self.assertEqual(user.pk.version, 4)
        self.assertTrue(user.check_password(self.password))

    @override_settings(ACCOUNT_EMAIL_VERIFICATION="mandatory", EMAIL_HOST="mail.example.test",
                       EMAIL_BACKEND="django.core.mail.backends.locmem.EmailBackend")
    @patch.dict(os.environ, {"ACCOUNTS_OPEN_SIGNUP": "1"})
    def test_verification_and_password_reset(self):
        email = "verify@example.test"
        self.client.post(reverse("account_signup"), {
            "username": "verify-user", "email": email,
            "password1": self.password, "password2": self.password,
        })
        confirmation = re.search(r"https?://[^/\s]+(/accounts/confirm-email/[^\s]+)", mail.outbox[-1].body)
        html, mime = mail.outbox[-1].alternatives[0]
        self.assertEqual(mime, "text/html")
        self.assertIn(f'href="{confirmation.group(0)}"', html)
        self.client.post(confirmation.group(1))
        user = get_user_model().objects.get(email=email)
        self.assertTrue(user.emailaddress_set.get(email=email).verified)
        self.client = Client()
        self.client.post(reverse("account_reset_password"), {"email": email})
        reset = re.search(r"https?://[^/\s]+(/accounts/password/reset/key/[^\s]+)", mail.outbox[-1].body)
        html, mime = mail.outbox[-1].alternatives[0]
        self.assertEqual(mime, "text/html")
        self.assertIn(f'href="{reset.group(0)}"', html)
        page = self.client.get(reset.group(1), follow=True)
        password = secrets.token_urlsafe(27)
        self.client.post(page.redirect_chain[-1][0], {"password1": password, "password2": password})
        user.refresh_from_db()
        self.assertTrue(user.check_password(password))

    def test_end_single_remote_session(self):
        other = Client()
        for client in (self.client, other):
            client.force_login(self.user)
        device = self.user.devicesession_set.get(key=other.session.session_key)
        self.assertRedirects(self.client.post(reverse("end_device", args=[device.pk])), reverse("account_devices"))
        self.assertEqual(self.client.get(reverse("dashboard")).status_code, 200)
        self.assertEqual(other.get(reverse("dashboard")).status_code, 302)

    def test_delete_own_account_revokes_access(self):
        token = self.issue(self.user, self.app)
        self.client.post(reverse("account_login"), {"login": self.user.username, "password": self.password})
        confirmation = self.client.get(reverse("delete_account"))
        if confirmation.status_code == 302:
            self.client.post(confirmation.url, {"password": self.password})
        self.assertEqual(self.client.post(reverse("delete_account")).status_code, 302)
        self.assertFalse(get_user_model().objects.filter(pk=self.user.pk).exists())
        self.assertEqual(self.client.get("/api/v1/records/", headers=token).status_code, 401)

    def test_fuff_codes_connects_with_pkce_and_minimal_profile(self):
        client = get_application_model().objects.get(client_id="fuff-codes-android")
        self.client.force_login(self.user)
        verifier = secrets.token_urlsafe(48)
        challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
        params = {
            "client_id": client.client_id, "redirect_uri": client.redirect_uris,
            "response_type": "code", "scope": "openid profile", "state": "expected-state",
            "code_challenge": challenge, "code_challenge_method": "S256",
        }
        consent = self.client.get("/authorize/?" + urlencode(params))
        self.assertContains(consent, "Fuff Codes")
        fields = {key: value for key, value in consent.context["form"].initial.items() if value is not None}
        verify = self.client.post("/authorize/", {**fields, "allow": "Authorize"}).url
        finish = parse_qs(urlsplit(verify).query)["next"][0]
        self.assertEqual(self.client.post(verify, {"password": self.password, "next": finish}).url, finish)
        callback = self.client.get(finish)
        self.assertTrue(callback.url.startswith(client.redirect_uris + "?"))
        result = parse_qs(urlsplit(callback.url).query)
        self.assertEqual(result["state"], ["expected-state"])
        self.assertIn("iss", result)
        request = {
            "grant_type": "authorization_code", "code": result["code"][0],
            "client_id": client.client_id, "redirect_uri": client.redirect_uris, "code_verifier": verifier,
        }
        token = self.client.post("/token/", request)
        self.assertEqual(token.status_code, 200, token.content)
        profile = self.client.get("/userinfo/", headers={
            "Authorization": "Bearer " + token.json()["access_token"],
        }).json()
        self.assertEqual(profile, {"sub": str(self.user.pk), "preferred_username": self.user.username})
        bridge = self.client.get(reverse("codes_callback"), {"state": "expected-state", "iss": result["iss"][0]})
        self.assertContains(bridge, "fuffcodes://login/callback?")
        self.assertEqual(bridge["Referrer-Policy"], "no-referrer")

    def test_oidc_discovery_and_code_exchange(self):
        metadata = self.client.get("/.well-known/openid-configuration").json()
        self.assertEqual(metadata["code_challenge_methods_supported"], ["S256"])
        self.assertTrue(self.client.get("/.well-known/jwks.json").json()["keys"])
        self.client.force_login(self.user)
        verifier = secrets.token_urlsafe(48)
        challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
        params = {
            "client_id": self.app.client_id, "redirect_uri": self.app.redirect_uris,
            "response_type": "code", "scope": "openid profile data", "state": "teststate",
            "nonce": "testnonce", "code_challenge": challenge, "code_challenge_method": "S256",
        }
        consent = self.client.get("/authorize/?" + urlencode(params))
        self.assertContains(consent, self.app.name)
        fields = {key: value for key, value in consent.context["form"].initial.items() if value is not None}
        response = self.client.post("/authorize/", {**fields, "allow": "Authorize"})
        self.assertEqual(response.status_code, 302, response.content)
        verify = response.url
        finish = parse_qs(urlsplit(verify).query)["next"][0]
        self.assertEqual(self.client.get(finish).status_code, 403)
        proof = self.client.post(verify, {"password": self.password, "next": finish})
        self.assertEqual(proof.url, finish)
        response = self.client.get(finish)
        self.assertEqual(self.client.get(finish).status_code, 403)
        result = parse_qs(urlsplit(response.url).query)
        self.assertIn("code", result, response.url)
        self.assertEqual(result["state"], ["teststate"])
        request = {
            "grant_type": "authorization_code", "code": result["code"][0],
            "client_id": self.app.client_id, "redirect_uri": self.app.redirect_uris, "code_verifier": verifier,
        }
        token = self.client.post("/token/", request)
        self.assertEqual(token.status_code, 200, token.content)
        self.assertIn("id_token", token.json())
        self.assertEqual(self.client.get("/userinfo/", headers={
            "Authorization": "Bearer " + token.json()["access_token"],
        }).json()["sub"], str(self.user.pk))
        refresh = self.client.post("/token/", {
            "grant_type": "refresh_token", "client_id": self.app.client_id,
            "refresh_token": token.json()["refresh_token"],
        })
        self.assertEqual(refresh.status_code, 200, refresh.content)
        self.assertNotEqual(refresh.json()["refresh_token"], token.json()["refresh_token"])

    @override_settings(ACCOUNTS_INVITE_ONLY=True)
    @patch.dict(os.environ, {"ACCOUNTS_OPEN_SIGNUP": "1"})
    def test_registration_requires_operator_approval(self):
        from .models import TestParticipant

        fields = {"username": "participant", "email": "approved@example.test",
                  "password1": self.password, "password2": self.password}
        self.assertContains(self.client.post(reverse("account_signup"), fields), "nicht freigegeben")
        self.assertFalse(get_user_model().objects.filter(username="participant").exists())
        TestParticipant.objects.create(email="Approved@example.test")
        self.assertEqual(self.client.post(reverse("account_signup"), fields).status_code, 302)
        self.assertTrue(get_user_model().objects.filter(username="participant").exists())

    def test_branded_signup_and_optional_verified_email(self):
        from types import SimpleNamespace
        from allauth.account.models import EmailAddress
        from .oauth import AccountValidator

        policy = self.app.apppolicy
        policy.scopes = "openid email"
        policy.save()
        EmailAddress.objects.create(user=self.user, email=self.user.email, primary=True, verified=True)
        validator = AccountValidator()
        self.assertNotIn("email", validator.get_additional_claims(SimpleNamespace(user=self.user, scopes=["openid"])))
        self.assertEqual(validator.get_additional_claims(SimpleNamespace(user=self.user, scopes=["openid", "email"]))["email"], self.user.email)
        result = self.client.get("/authorize/?" + urlencode({
            "client_id": self.app.client_id, "redirect_uri": self.app.redirect_uris,
            "response_type": "code", "scope": "openid email", "prompt": "create",
            "nonce": "test-nonce", "code_challenge": "a" * 43, "code_challenge_method": "S256",
        }))
        self.assertTrue(result.url.startswith("/accounts/signup/?"))
        with patch.dict(os.environ, {"ACCOUNTS_OPEN_SIGNUP": "1"}):
            signup = self.client.get(result.url)
            self.assertContains(signup, "Konto für Test erstellen")
            self.assertContains(signup, "partner-login.css?v=hosted-2")
        self.assertEqual(self.client.get(reverse("app_metadata", args=[self.app.client_id])).json(),
                         {"name": "Test", "logo_url": None})

    def test_existing_oauth_clients_get_hosted_login_on_old_android_and_web(self):
        authorization = reverse("oauth2_provider:authorize") + "?" + urlencode({
            "client_id": self.app.client_id, "response_type": "code", "scope": "openid profile",
            "code_challenge": "a" * 43, "code_challenge_method": "S256",
        })
        for agent in ("FuffIDAndroid/1", "FuffIDAndroid/2", "Mozilla/5.0"):
            with self.subTest(agent=agent):
                result = self.client.get(authorization, follow=True, HTTP_USER_AGENT=agent)
                self.assertContains(result, "Bei Test anmelden")
                self.assertContains(result, "partner-login.css?v=hosted-2")
                self.assertIn("no-store", result["Cache-Control"])

        self.client.force_login(self.user)
        consent = self.client.get(authorization, HTTP_USER_AGENT="FuffIDAndroid/1")
        self.assertContains(consent, "partner-login.css?v=hosted-2")
        self.assertContains(consent, 'name="allow"')

    def test_totp_consent_requires_new_code_for_chosen_request(self):
        import time
        from allauth.mfa.totp.internal.auth import TOTP, generate_totp_secret, hotp_value
        from oauth2_provider.models import Grant

        secret = generate_totp_secret()
        TOTP.activate(self.user, secret)
        self.client.force_login(self.user)
        fields = {"client_id": self.app.client_id, "redirect_uri": self.app.redirect_uris,
                  "response_type": "code", "scope": "openid profile", "state": "consent",
                  "code_challenge": "A" * 43, "code_challenge_method": "S256", "allow": "1"}
        self.assertEqual(self.client.post("/authorize/", {**fields, "confirm_with": "password"}).status_code, 403)
        proof = self.client.post("/authorize/", fields).url
        target = parse_qs(urlsplit(proof).query)["next"][0]
        self.assertEqual(self.client.get(target).status_code, 403)
        self.client.post(proof, {"code": "invalid", "next": target})
        self.assertFalse(Grant.objects.exists())
        code = f"{hotp_value(secret, int(time.time()) // 30):06d}"
        result = self.client.post(proof, {"code": code, "next": target})
        self.assertEqual(result.url, target)
        self.assertIn("code=", self.client.get(target).url)
        self.assertEqual(self.client.get(target).status_code, 403)

    def test_mobile_consent_alternative_stays_bound_to_the_same_request(self):
        import time

        from allauth.mfa.models import Authenticator
        from allauth.mfa.totp.internal.auth import TOTP, generate_totp_secret, hotp_value
        from oauth2_provider.models import Grant

        secret = generate_totp_secret()
        TOTP.activate(self.user, secret)
        Authenticator.objects.create(user=self.user, type=Authenticator.Type.WEBAUTHN, data={})
        self.client.force_login(self.user)
        fields = {"client_id": self.app.client_id, "redirect_uri": self.app.redirect_uris,
                  "response_type": "code", "scope": "openid profile", "state": "consent",
                  "code_challenge": "A" * 43, "code_challenge_method": "S256", "allow": "1"}
        proof = self.client.post("/authorize/", fields).url
        target = parse_qs(urlsplit(proof).query)["next"][0]
        self.assertIn("webauthn", proof)
        choices = self.client.get(reverse("mobile_confirmation_methods"), {"next": target}).url
        self.assertContains(self.client.get(choices, HTTP_USER_AGENT="FuffIDAndroid/2"), "Authentifizierungscode")
        self.assertEqual(self.client.post(choices, {"method": "password"}).status_code, 403)
        proof = self.client.post(choices, {"method": "totp"}).url
        self.assertEqual(urlsplit(proof).path, reverse("mfa_reauthenticate"))
        self.assertFalse(Grant.objects.exists())
        code = f"{hotp_value(secret, int(time.time()) // 30):06d}"
        result = self.client.post(proof, {"code": code, "next": target})
        self.assertEqual(result.url, target)
        self.assertIn("code=", self.client.get(target).url)
        self.assertEqual(self.client.get(choices).status_code, 403)

    @override_settings(EMAIL_HOST="smtp.example.test", EMAIL_BACKEND="django.core.mail.backends.locmem.EmailBackend")
    def test_consent_email_code_is_bound_to_request_and_single_use(self):
        from allauth.account.models import EmailAddress
        from allauth.mfa.totp.internal.auth import TOTP, generate_totp_secret
        from oauth2_provider.models import Grant
        from .models import EmailSecondFactor

        EmailAddress.objects.create(user=self.user, email=self.user.email, primary=True, verified=True)
        EmailSecondFactor.objects.create(user=self.user, address=self.user.email)
        TOTP.activate(self.user, generate_totp_secret())
        self.client.force_login(self.user)
        fields = {"client_id": self.app.client_id, "redirect_uri": self.app.redirect_uris,
                  "response_type": "code", "scope": "openid profile", "state": "consent",
                  "code_challenge": "A" * 43, "code_challenge_method": "S256", "allow": "1"}
        proof = self.client.post("/authorize/", fields).url
        target = parse_qs(urlsplit(proof).query)["next"][0]
        choices = self.client.get(reverse("mobile_confirmation_methods"), {"next": target}).url
        self.assertContains(self.client.get(choices, HTTP_USER_AGENT="FuffIDAndroid/2"), "E-Mail-Code")
        email_url = self.client.post(choices, {"method": "email"}).url
        self.assertContains(self.client.get(email_url, HTTP_USER_AGENT="FuffIDAndroid/2"), "Mit E-Mail bestätigen")
        self.client.post(email_url, {"action": "send"})
        code = re.search(r"Code: (\d{6})", mail.outbox[-1].body).group(1)
        self.assertContains(self.client.post(email_url, {"action": "verify", "code": "xxxxxx"}), "falsch")
        self.assertFalse(Grant.objects.exists())
        self.assertEqual(self.client.post(email_url, {"action": "verify", "code": code}).url, target)
        self.assertIn("code=", self.client.get(target).url)
        self.assertEqual(self.client.post(email_url, {"action": "verify", "code": code}).status_code, 403)

    @override_settings(EMAIL_HOST="smtp.example.test")
    def test_consent_email_requires_verified_configured_address(self):
        from .models import EmailSecondFactor
        from .consent import available_factors
        EmailSecondFactor.objects.create(user=self.user, address=self.user.email)
        self.assertNotIn("email", available_factors(self.user))

    def test_existing_mfa_is_encrypted_without_resetting_codes(self):
        from io import StringIO

        from allauth.mfa.models import Authenticator
        from allauth.mfa.recovery_codes.internal.auth import RecoveryCodes
        from allauth.mfa.totp.internal.auth import generate_totp_secret

        secret = generate_totp_secret()
        seed = RecoveryCodes.generate_seed()
        totp = Authenticator.objects.create(user=self.user, type="totp", data={"secret": secret})
        recovery = Authenticator.objects.create(
            user=self.user, type="recovery_codes", data={"seed": seed, "used_mask": 1},
        )
        expected_codes = recovery.wrap().get_unused_codes()

        call_command("protect_mfa", stdout=StringIO())
        totp.refresh_from_db()
        recovery.refresh_from_db()
        self.assertTrue(totp.data["secret"].startswith("fernet:v1:"))
        self.assertTrue(recovery.data["seed"].startswith("fernet:v1:"))
        self.assertNotEqual(totp.data["secret"], secret)
        self.assertEqual(recovery.wrap().get_unused_codes(), expected_codes)
        self.assertEqual(recovery.data["used_mask"], 1)
        encrypted = totp.data.copy()
        call_command("protect_mfa", stdout=StringIO())
        totp.refresh_from_db()
        self.assertEqual(totp.data, encrypted)

    def test_mfa_reauthentication_disallows_password_only(self):
        from allauth.mfa.totp.internal.auth import TOTP, generate_totp_secret

        TOTP.activate(self.user, generate_totp_secret())
        self.client.force_login(self.user)
        response = self.client.post(reverse("account_reauthenticate"), {"password": self.password})
        self.assertEqual(urlsplit(response.url).path, reverse("mfa_reauthenticate"))

    def test_password_and_passkey_both_stop_for_totp(self):
        import time

        from allauth.account.models import Login
        from allauth.mfa.models import Authenticator
        from allauth.mfa.totp.internal.auth import TOTP, generate_totp_secret, hotp_value
        from allauth.mfa.webauthn.internal.flows import perform_passwordless_login
        from django.urls import path

        secret = generate_totp_secret()
        TOTP.activate(self.user, secret)
        key = Authenticator.objects.create(user=self.user, type="webauthn", data={})
        response = self.client.post(reverse("account_login"), {"login": self.user.username, "password": self.password})
        self.assertEqual(response.url, reverse("second_factor"))
        self.assertNotIn("_auth_user_id", self.client.session)
        self.client.post(response.url, {"method": "webauthn", "code": "000000"})
        self.assertNotIn("_auth_user_id", self.client.session)

        # Enter the real post-verification branch used by a validated WebAuthn assertion.
        from config import urls

        def verified_passkey(request):
            return perform_passwordless_login(request, key, Login(user=self.user))

        with patch.object(urls, "urlpatterns", [path("test-verified-passkey/", verified_passkey), *urls.urlpatterns]):
            from django.urls import clear_url_caches
            clear_url_caches()
            try:
                response = self.client.get("/test-verified-passkey/")
            finally:
                clear_url_caches()
        self.assertEqual(response.url, reverse("second_factor"))
        self.assertNotIn("_auth_user_id", self.client.session)
        code = f"{hotp_value(secret, int(time.time()) // 30):06d}"
        self.client.post(response.url, {"method": "totp", "code": code})
        self.assertIn("_auth_user_id", self.client.session)

    @override_settings(EMAIL_HOST="smtp.example.test", EMAIL_BACKEND="django.core.mail.backends.locmem.EmailBackend")
    def test_email_second_factor_code_is_bound_and_single_use(self):
        from allauth.account.models import EmailAddress

        from .models import EmailLoginChallenge, EmailSecondFactor

        EmailAddress.objects.create(user=self.user, email=self.user.email, primary=True, verified=True)
        EmailSecondFactor.objects.create(user=self.user, address=self.user.email)
        login = {"login": self.user.username, "password": self.password}
        response = self.client.post(reverse("account_login"), login)
        self.assertEqual(response.url, reverse("second_factor"))
        self.client.post(response.url, {"method": "email", "action": "send"})
        code = re.search(r"Code: (\d{6})", mail.outbox[-1].body).group(1)
        self.assertNotEqual(EmailLoginChallenge.objects.get().digest, code)
        other = Client()
        other.post(reverse("account_login"), login)
        other.post(response.url, {"method": "email", "code": code})
        self.assertNotIn("_auth_user_id", other.session)
        self.client.post(response.url, {"method": "email", "code": code})
        self.assertIn("_auth_user_id", self.client.session)
        self.assertFalse(EmailLoginChallenge.objects.exists())

    def test_recovery_code_completes_second_step_only_once(self):
        from allauth.mfa.recovery_codes.internal.auth import RecoveryCodes
        from allauth.mfa.totp.internal.auth import TOTP, generate_totp_secret

        TOTP.activate(self.user, generate_totp_secret())
        recovery = RecoveryCodes.activate(self.user)
        code = recovery.get_unused_codes()[0]
        login = {"login": self.user.username, "password": self.password}
        response = self.client.post(reverse("account_login"), login)
        self.assertContains(self.client.get(response.url + "?options"), "Wiederherstellungscode")
        self.client.post(response.url, {"method": "recovery_codes", "code": code})
        self.assertIn("_auth_user_id", self.client.session)
        other = Client()
        other.post(reverse("account_login"), login)
        other.post(response.url, {"method": "recovery_codes", "code": code})
        self.assertNotIn("_auth_user_id", other.session)

    def test_android_settings_link_to_new_security_features(self):
        self.client.force_login(self.user)
        headers = {"HTTP_USER_AGENT": "Mozilla/5.0 FuffIDAndroid/2"}
        settings_page = self.client.get(reverse("account_settings"), **headers)
        self.assertContains(settings_page, reverse("two_factor_settings"))
        self.assertContains(settings_page, "Fingerabdruck und PIN")
        self.assertContains(settings_page, "fuff-interactions.js")
        self.assertContains(settings_page, reverse("delete_account"))
        self.assertNotContains(settings_page, "Kontodetails")
        self.assertNotContains(settings_page, "JSON-Datei")
        self.assertEqual(self.client.get("/account/einstellungen/export/", **headers).status_code, 404)
        self.assertNotContains(settings_page, 'href="/android/biometrics/"')
        two_factor = self.client.get(reverse("two_factor_settings"), **headers)
        self.assertContains(two_factor, "Authenticator-App")
        self.assertContains(two_factor, "E-Mail-Code")

    def test_android_download_is_an_apk_attachment(self):
        response = self.client.get(reverse("android_download"))
        self.addCleanup(response.close)
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response["Content-Type"], "application/vnd.android.package-archive")
        self.assertEqual(response["Content-Disposition"], 'attachment; filename="Fuff-ID.apk"')
        self.assertTrue(next(iter(response.streaming_content)).startswith(b"PK\x03\x04"))

    def test_android_activity_notice_only_reflects_current_accounts_events(self):
        from .models import SecurityEvent
        url = reverse("android_activity_notice")
        self.assertEqual(self.client.get(url).status_code, 401)
        self.client.force_login(self.user)
        initial = self.client.get(url).json()
        other = get_user_model().objects.create_user("notice-stranger")
        SecurityEvent.objects.create(user=other, action="Anmeldung")
        self.assertEqual(self.client.get(url).json(), initial)
        event = SecurityEvent.objects.create(user=self.user, action="Passwort geändert")
        response = self.client.get(url)
        self.assertEqual(response.json(), {"account": initial["account"], "latest": event.pk})
        self.assertIn("no-store", response["Cache-Control"])
        second_device = Client()
        second_device.force_login(other)
        self.assertNotEqual(second_device.get(url).json()["account"], initial["account"])

    def test_android_update_describes_the_public_apk(self):
        response = self.client.get(reverse("android_update"))
        self.assertEqual(response.status_code, 200)
        metadata = response.json()
        self.assertGreaterEqual(metadata["versionCode"], 14)
        self.assertTrue(metadata["webRelease"])
        self.assertIn("no-store", response["Cache-Control"])

        apk = self.client.get(reverse("android_download"))
        self.addCleanup(apk.close)
        digest = hashlib.sha256()
        size = 0
        for chunk in apk.streaming_content:
            digest.update(chunk)
            size += len(chunk)
        self.assertGreaterEqual(size, 10_000_000)
        self.assertEqual(metadata["size"], size)
        self.assertEqual(metadata["sha256"], digest.hexdigest())
        self.assertEqual(self.client.post(reverse("android_update")).status_code, 405)

    def test_mobile_profile_masks_email_and_isolates_picture_update(self):
        from io import BytesIO

        from django.core.files.uploadedfile import SimpleUploadedFile
        from PIL import Image

        self.client.force_login(self.user)
        headers = {"HTTP_USER_AGENT": "Mozilla/5.0 FuffIDAndroid/2"}
        profile = reverse("account_profile")
        for page in ("account_profile", "dashboard", "account_settings"):
            response = self.client.get(reverse(page), **headers)
            self.assertContains(response, "te•••t@e•••t")
            self.assertNotContains(response, self.user.email)
        self.user.first_name = "Testname"
        self.user.save(update_fields=["first_name"])
        buffer = BytesIO()
        Image.new("RGB", (18, 12), "orange").save(buffer, "PNG")
        picture = SimpleUploadedFile("avatar.png", buffer.getvalue(), "image/png")
        response = self.client.post(profile + "?edit=picture", {"picture": picture}, **headers)
        self.assertRedirects(response, profile)
        self.user.refresh_from_db()
        self.assertEqual(self.user.first_name, "Testname")
        self.assertTrue(self.user.avatar)
        self.assertContains(self.client.get(profile, **headers), 'class="profile-portrait" src="/avatar/"')
        removal = reverse("remove_avatar")
        self.assertEqual(self.client.get(removal).status_code, 405)
        self.assertRedirects(self.client.post(removal), profile)
        self.assertEqual(self.client.get(reverse("avatar")).status_code, 404)

    def test_mobile_filters_are_account_scoped(self):
        from datetime import timedelta

        from .models import AppRecord, SecurityEvent

        self.client.force_login(self.user)
        headers = {"HTTP_USER_AGENT": "Mozilla/5.0 FuffIDAndroid/2"}
        stranger = get_user_model().objects.create_user("stranger", "stranger@example.test")
        old = SecurityEvent.objects.create(user=self.user, action="Sitzung beendet", detail="September")
        SecurityEvent.objects.filter(pk=old.pk).update(created=timezone.now() - timedelta(days=40))
        SecurityEvent.objects.create(user=self.user, action="Sitzung beendet", detail="Aktuelles Gerät")
        SecurityEvent.objects.create(user=self.user, action="Anmeldung", detail="Aktuelles Gerät")
        SecurityEvent.objects.create(user=stranger, action="Sitzung beendet", detail="Fremdes Gerät")
        filters = {"filter": "sessions", "period": 7, "q": "Gerät"}
        response = self.client.get(reverse("account_activity"), filters, **headers)
        self.assertContains(response, "Aktuelles Gerät")
        self.assertNotContains(response, "Fremdes Gerät")
        self.assertNotContains(response, "September")
        self.assertNotContains(response, "als JSON herunterladen")
        self.assertEqual(self.client.get("/account/aktivitaeten/export/", **headers).status_code, 404)

        self.issue(self.user, self.app, "openid email")
        self.issue(self.user, self.other, "openid")
        AppRecord.objects.create(user=self.user, application=self.app, key="demo", value={"secret": "excluded"})
        response = self.client.get(reverse("account_apps"), {"data": 1, "q": "test", "sort": "name"}, **headers)
        self.assertContains(response, reverse("account_app_detail", args=[self.app.pk]))
        self.assertNotContains(response, reverse("account_app_detail", args=[self.other.pk]))
        privacy = self.client.get(reverse("account_check"), {"view": "privacy"}, **headers)
        self.assertContains(privacy, reverse("account_app_detail", args=[self.app.pk]))
        detail = self.client.get(reverse("account_app_detail", args=[self.app.pk]), {"format": "json"}, **headers)
        self.assertContains(detail, "Gespeicherte App-Daten")
        self.assertNotContains(detail, "als JSON herunterladen")
        self.assertNotContains(detail, "excluded")

    def test_end_other_devices_keeps_current_login(self):
        current, other = self.client, Client()
        for client in (current, other):
            client.force_login(self.user)
        endpoint = reverse("end_other_devices")
        self.assertEqual(current.get(endpoint).status_code, 405)
        self.assertRedirects(current.post(endpoint), reverse("account_devices"))
        self.assertContains(current.get(reverse("dashboard")), "Hallo, testperson")
        self.assertEqual(other.get(reverse("dashboard")).status_code, 302)

    def test_mobile_login_confirmation_is_shown_once(self):
        headers = {"HTTP_USER_AGENT": "Mozilla/5.0 FuffIDAndroid/2"}
        result = self.client.post(reverse("account_login"), {
            "login": self.user.username, "password": self.password,
        }, follow=True, **headers)
        self.assertContains(result, "Du bist erfolgreich angemeldet.")
        self.assertContains(result, 'data-message-level="success"', count=1)
        self.assertNotContains(self.client.get(reverse("dashboard"), **headers),
                               "Du bist erfolgreich angemeldet.")

    @override_settings(ACCOUNT_EMAIL_VERIFICATION="mandatory")
    def test_mobile_email_change_requires_proof_and_a_confirmation_link(self):
        from allauth.account.models import EmailAddress

        headers = {"HTTP_USER_AGENT": "Mozilla/5.0 FuffIDAndroid/2"}
        self.client.force_login(self.user)
        EmailAddress.objects.create(user=self.user, email=self.user.email, primary=True, verified=True)
        email_page = reverse("account_email")
        begin = reverse("begin_email_change")
        overview = self.client.get(email_page, **headers)
        self.assertContains(overview, "te•••t@e•••t")
        self.assertNotContains(overview, self.user.email)
        self.assertEqual(urlsplit(self.client.get(begin, **headers).url).path,
                         reverse("account_reauthenticate"))
        new_email = "new-address@example.test"
        response = self.client.post(email_page, {"email": new_email, "action_add": "1"}, **headers)
        self.assertEqual(urlsplit(response.url).path, reverse("account_reauthenticate"))
        self.assertFalse(EmailAddress.objects.filter(email=new_email).exists())
        self.assertEqual(len(mail.outbox), 0)

        self.client.get(begin, **headers)
        proof = self.client.post(reverse("account_reauthenticate"),
                                 {"password": self.password, "next": begin}, **headers)
        self.assertRedirects(proof, begin, fetch_redirect_response=False)
        self.assertRedirects(self.client.get(begin, **headers), email_page + "?edit=1")
        self.assertEqual(self.client.post(email_page, {"email": new_email, "action_add": "1"}, **headers).status_code, 302)
        candidate = EmailAddress.objects.get(user=self.user, email=new_email)
        self.assertFalse(candidate.verified)
        self.assertFalse(candidate.primary)
        self.assertEqual(len(mail.outbox), 1)
        confirmation = re.search(r"https?://[^/\s]+(/accounts/confirm-email/[^\s]+)", mail.outbox[0].body)
        self.assertIsNotNone(confirmation)
        self.client.post(confirmation.group(1), **headers)
        candidate.refresh_from_db()
        self.assertTrue(candidate.verified)
        self.client.post(email_page, {"email": new_email, "action_primary": "1"}, **headers)
        candidate.refresh_from_db()
        self.assertTrue(candidate.primary)

    def test_backup_pack_is_revealed_once_and_can_be_reset_with_email_factor(self):
        from allauth.mfa.models import Authenticator
        from allauth.mfa.recovery_codes.internal.auth import RecoveryCodes

        from .models import EmailSecondFactor

        EmailSecondFactor.objects.create(user=self.user, address=self.user.email)
        previous_codes = RecoveryCodes.activate(self.user).get_unused_codes()
        self.client.force_login(self.user)
        overview = reverse("mfa_view_recovery_codes")
        reveal = reverse("reveal_recovery_codes")
        reset = reverse("mfa_generate_recovery_codes")
        self.assertNotContains(self.client.get(overview), previous_codes[0])
        self.assertEqual(urlsplit(self.client.post(reveal).url).path, reverse("account_reauthenticate"))
        self.client.post(reverse("account_reauthenticate"), {"password": self.password, "next": reveal})
        response = self.client.get(reveal)
        self.assertContains(response, previous_codes[0])
        self.assertIn("no-store", response["Cache-Control"])
        self.assertRedirects(self.client.get(reveal), overview)
        self.assertRedirects(self.client.post(reveal), overview)
        self.assertRedirects(self.client.get(reverse("mfa_download_recovery_codes")), overview)
        self.assertRedirects(self.client.post(reset), overview)
        fresh = Authenticator.objects.get(user=self.user, type="recovery_codes").wrap()
        self.assertFalse(fresh.did_view)
        self.assertNotEqual(fresh.get_unused_codes(), previous_codes)
        self.assertFalse(fresh.validate_code(previous_codes[0]))

    def test_profile_picture_requires_explicit_scope_and_client_policy(self):
        self.user.avatar = b"example-image"
        self.user.save(update_fields=["avatar"])
        endpoint = reverse("api_profile_picture")
        self.assertIn(self.client.get(endpoint).status_code, (401, 403))
        self.assertEqual(self.client.get(endpoint, **self.issue(self.user, self.app, "profile")).status_code, 403)
        AppPolicy.objects.filter(application=self.app).update(scopes="openid profile picture")
        token = self.issue(self.user, self.app, "picture")
        response = self.client.get(endpoint, **token)
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.content, b"example-image")
        AppPolicy.objects.filter(application=self.app).update(scopes="openid profile")
        self.assertEqual(self.client.get(endpoint, **token).status_code, 403)
        self.user.avatar = b""
        self.user.save(update_fields=["avatar"])
        AppPolicy.objects.filter(application=self.app).update(scopes="openid picture")
        self.assertEqual(self.client.get(endpoint, **token).status_code, 404)
