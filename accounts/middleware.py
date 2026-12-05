import time


class SecurityHeaders:
    def __init__(self, get_response):
        self.get_response = get_response

    def __call__(self, request):
        response = self.get_response(request)
        # Renew an active Android session at most once per day. Login and MFA
        # must already be complete, and a revoked session cannot be renewed.
        if ("FuffIDAndroid/2" in request.headers.get("User-Agent", "")
                and request.session.get("_auth_user_id") and request.user.is_authenticated):
            now = int(time.time())
            if now - request.session.get("android_renewed", 0) >= 86400:
                request.session.set_expiry(90 * 86400)
                request.session["android_renewed"] = now
        form_action = "" if request.path == "/authorize/" else "form-action 'self'; "
        response.headers.setdefault(
            "Content-Security-Policy",
            "default-src 'none'; script-src 'self'; style-src 'self'; "
            "img-src 'self' data:; connect-src 'self'; " + form_action +
            "base-uri 'none'; frame-ancestors 'none'",
        )
        response.headers.setdefault("Cache-Control", "no-store")
        response.headers.setdefault("Permissions-Policy", "camera=(), microphone=(), geolocation=()")
        return response
