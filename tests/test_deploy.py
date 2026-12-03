import json
import os
from unittest import TestCase
from unittest.mock import patch

from requests import Response

from deploy.pythonanywhere import PythonAnywhere


def response(payload, *, release=None):
    result = Response()
    result.status_code = 200
    result._content = json.dumps(payload).encode()
    if release:
        result.headers["X-Accounts-Release"] = release
    return result


class DeploymentChecks(TestCase):
    def setUp(self):
        with patch.dict(os.environ, {
            "PYTHONANYWHERE_USERNAME": "testuser",
            "PYTHONANYWHERE_API_TOKEN": "unused",
            "PYTHONANYWHERE_HOST": "eu.pythonanywhere.com",
        }):
            self.api = PythonAnywhere()

    def test_waits_until_reload_is_serving_the_requested_release(self):
        origin = f"https://{self.api.domain}"
        with (
            patch("deploy.pythonanywhere.time.sleep"),
            patch("deploy.pythonanywhere.requests.get", side_effect=[
                response({"status": "ok"}, release="old"),
                response({"status": "ok"}, release="new"),
                response({"issuer": origin}),
            ]) as get,
        ):
            self.api.verify_release("new")
        self.assertEqual(get.call_count, 3)

    def test_healthy_old_release_cannot_pass_activation(self):
        with (
            patch("deploy.pythonanywhere.time.sleep"),
            patch("deploy.pythonanywhere.requests.get", return_value=response({"status": "ok"}, release="old")),
            self.assertRaisesRegex(RuntimeError, "newly activated release"),
        ):
            self.api.verify_release("new")

    def test_wrong_issuer_fails_activation(self):
        with (
            patch("deploy.pythonanywhere.requests.get", side_effect=[
                response({"status": "ok"}, release="new"),
                response({"issuer": "https://other.example"}),
            ]),
            self.assertRaisesRegex(RuntimeError, "issuer"),
        ):
            self.api.verify_release("new")
