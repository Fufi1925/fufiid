"""Stage or activate a release using the documented PythonAnywhere EU API."""

import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import time
from urllib.parse import quote

import requests


ROOT = Path(__file__).resolve().parents[1]


class PythonAnywhere:
    def __init__(self):
        username = os.environ["PYTHONANYWHERE_USERNAME"]
        host = os.getenv("PYTHONANYWHERE_HOST", "eu.pythonanywhere.com")
        if host != "eu.pythonanywhere.com" or not re.fullmatch(r"[a-zA-Z0-9]+", username):
            raise ValueError("Expected PythonAnywhere EU and a valid username")
        self.base = f"https://{host}/api/v0/user/{username}/"
        self.domain = f"{username.lower()}.eu.pythonanywhere.com"
        self.webapp = f"webapps/{self.domain}/"
        self.wsgi = f"/var/www/{username.lower()}_eu_pythonanywhere_com_wsgi.py"
        self.root = f"/home/{username}/fufid"
        self.session = requests.Session()
        self.session.headers["Authorization"] = "Token " + os.environ["PYTHONANYWHERE_API_TOKEN"]

    def call(self, method, path, expected=(200,), **kwargs):
        response = self.session.request(method, self.base + path, timeout=30, allow_redirects=False, **kwargs)
        if response.status_code not in expected:
            raise RuntimeError(f"PythonAnywhere {method} {path}: HTTP {response.status_code}")
        return response

    def files_path(self, path):
        return "files/path" + quote(path, safe="/")

    def upload(self, path, content):
        self.call("POST", self.files_path(path), (200, 201), files={"content": ("content", content)})

    def upload_release(self, release):
        # Archive only tracked deployment sources from the committed revision.
        tree = subprocess.check_output(["git", "ls-tree", "-r", "--name-only", "-z", "HEAD"], cwd=ROOT)
        sources = []
        for name in tree.decode().split("\0"):
            if name in {"requirements.txt", "manage.py", "android/fuff-id/dist/Fuff-ID.apk",
                        "android/fuff-id/dist/update.json"} or (
                name.startswith(("accounts/", "config/", "static/", "templates/", "deploy/"))
                and Path(name).suffix in {".py", ".sh", ".html", ".js", ".css", ".svg", ".md", ".txt"}
                and not any(part.startswith(".") for part in Path(name).parts)
            ):
                sources.append(name)
        archive = subprocess.check_output(["git", "archive", "--format=tar.gz", "HEAD", "--", *sources], cwd=ROOT)
        self.upload(f"{self.root}/state/{release}.tar.gz", archive)
        directory = f"{self.root}/releases/{release}"
        return (
            f"mkdir -p {directory} && tar -xzf {self.root}/state/{release}.tar.gz -C {directory} "
            f"&& bash {directory}/deploy/bootstrap.sh {release}"
        )

    def prepare_in_console(self, release, command, console):
        self.call("POST", f"consoles/{console}/send_input/", (200, 201), data={"input": command + "\n"})
        for attempt in range(120):
            marker = self.call("GET", self.files_path(f"{self.root}/state/ready-{release}"), (200, 404, 429))
            if marker.ok:
                return
            time.sleep(5)
        raise RuntimeError("Release preparation timed out. Check the PythonAnywhere console.")

    def provision(self):
        webapps = self.call("GET", "webapps/").json()
        if not any(app["domain_name"] == self.domain for app in webapps):
            self.call("POST", "webapps/", (200, 201), data={
                "domain_name": self.domain, "python_version": "python312",
            })
            self.upload(f"{self.root}/state/managed-domain", self.domain.encode())
        else:
            self.require_managed_domain()

    def require_managed_domain(self):
        marker = self.call("GET", self.files_path(f"{self.root}/state/managed-domain"), (200, 404))
        if not marker.ok or marker.text.strip() != self.domain:
            raise RuntimeError("The web app slot is not marked as managed by this project")

    def activate(self, release):
        ready = f"{self.root}/state/ready-{release}"
        requirements_hash = self.call("GET", self.files_path(ready)).text.strip()
        if not re.fullmatch("[a-f0-9]{64}", requirements_hash):
            raise RuntimeError("Release marker has an invalid dependency hash")
        venv = f"{self.root}/venvs/{requirements_hash}"
        self.require_managed_domain()
        existing = self.call("GET", self.files_path(self.wsgi), (200, 404))
        source = f"{self.root}/releases/{release}"
        wsgi = f"""# fufid-managed
import os
import shlex
import sys
from pathlib import Path

for line in Path({(self.root + '/state/settings.env')!r}).read_text().splitlines():
    if line.startswith("export "):
        key, value = line[7:].split("=", 1)
        os.environ[key] = shlex.split(value)[0]
sys.path.insert(0, {source!r})
from config.wsgi import application as django_application

def application(environ, start_response):
    def identify_release(status, headers, exc_info=None):
        if environ.get("PATH_INFO") == "/health/":
            headers.append(("X-Fufid-Release", {release!r}))
        return start_response(status, headers, exc_info)

    return django_application(environ, identify_release)
"""
        old_config = self.call("GET", self.webapp).json()
        try:
            self.upload(self.wsgi, wsgi.encode())
            self.call("PATCH", self.webapp, data={
                "source_directory": source, "virtualenv_path": venv, "force_https": "true",
            })
            try:
                self.reload()
            except requests.exceptions.ReadTimeout:
                # The host can finish the reload after the API request times out.
                # Verify the running release before deciding whether to roll back.
                pass
            self.verify_release(release)
        except (RuntimeError, ValueError, requests.RequestException):
            if existing.ok:
                self.upload(self.wsgi, existing.content)
                self.call("PATCH", self.webapp, data={
                    key: old_config[key] for key in ("source_directory", "virtualenv_path", "force_https")
                    if old_config.get(key) is not None
                })
                self.reload()
            raise

    def verify_release(self, release):
        origin = f"https://{self.domain}"
        for attempt in range(5):
            try:
                health = requests.get(f"{origin}/health/", timeout=5, allow_redirects=False)
                health.raise_for_status()
                if (
                    health.status_code == 200
                    and health.headers.get("X-Fufid-Release") == release
                    and health.json().get("status") == "ok"
                ):
                    break
            except (ValueError, requests.RequestException):
                pass
            if attempt < 4:
                time.sleep(2)
        else:
            raise RuntimeError("The newly activated release did not become healthy")

        discovery = requests.get(
            f"{origin}/.well-known/openid-configuration", timeout=10, allow_redirects=False,
        )
        discovery.raise_for_status()
        if discovery.status_code != 200 or discovery.json().get("issuer") != origin:
            raise RuntimeError("OIDC issuer does not match the deployed domain")

    def reload(self):
        self.call("POST", self.webapp + "reload/", (200, 202, 204))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("phase", choices=["probe", "stage", "activate", "deploy"])
    parser.add_argument("--release")
    parser.add_argument("--console", type=int, help="ID of an open PythonAnywhere Bash console")
    args = parser.parse_args()
    if args.phase == "deploy" and not args.console:
        parser.error("deploy requires --console")
    api = PythonAnywhere()
    if args.phase == "probe":
        api.call("GET", "cpu/")
        api.call("GET", "default_python3_version/")
        api.call("GET", "webapps/")
        print("Authentication, CPU, Python version and web app listing verified.")
        return
    revision = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT)
    release = args.release or hashlib.sha256(revision).hexdigest()[:16]
    if not re.fullmatch("[a-f0-9]{16}", release):
        parser.error("Expected a 16-character release ID")
    if args.phase in {"stage", "deploy"}:
        if args.release:
            parser.error("Stage derives the release ID from the current commit")
        api.provision()
        command = api.upload_release(release)
        if args.phase == "stage":
            print(command)
            return
        api.prepare_in_console(release, command, args.console)
    if args.phase in {"deploy", "activate"}:
        api.activate(release)
        print(f"https://{api.domain}/")


if __name__ == "__main__":
    main()
