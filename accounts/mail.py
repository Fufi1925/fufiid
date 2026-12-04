"""German copy for account and MFA mail sent by django-allauth."""

from dataclasses import dataclass


@dataclass(frozen=True)
class Mail:
    title: str
    body: str
    button: str = ""
    url_key: str = ""


CONFIRM = Mail("E-Mail-Adresse bestätigen", "Bestätige diese Adresse für dein Fufi ID Konto.", "Adresse bestätigen", "activate_url")
ACTIONS = {
    "account/email/email_confirmation": CONFIRM,
    "account/email/email_confirmation_signup": CONFIRM,
    "account/email/password_reset_key": Mail("Passwort zurücksetzen", "Für dein Konto wurde ein neues Passwort angefordert. Über den Link kannst du es selbst festlegen.", "Neues Passwort festlegen", "password_reset_url"),
    "account/email/password_reset_code": Mail("Passwort zurücksetzen", "Gib diesen Code im geöffneten Fenster ein, um ein neues Passwort festzulegen."),
    "account/email/login_code": Mail("Dein Anmeldecode", "Gib diesen Code im geöffneten Anmeldefenster ein."),
    "account/email/account_already_exists": Mail("Du hast bereits ein Konto", "Für diese Adresse gibt es bereits ein Fufi ID Konto. Falls du dein Passwort vergessen hast, kannst du ein neues anfordern.", "Passwort anfordern", "password_reset_url"),
    "account/email/unknown_account": Mail("Konto erstellen", "Zu dieser E-Mail-Adresse haben wir kein Konto gefunden. Du kannst sie für ein neues Fufi ID Konto verwenden.", "Konto erstellen", "signup_url"),
}

NOTICES = {
    "account/email/email_changed": Mail("E-Mail-Adresse geändert", "Deine Adresse wurde von {from_email} auf {to_email} geändert."),
    "account/email/email_confirm": Mail("E-Mail-Adresse bestätigt", "Deine E-Mail-Adresse ist jetzt bestätigt."),
    "account/email/email_deleted": Mail("E-Mail-Adresse entfernt", "{deleted_email} wurde aus deinem Konto entfernt."),
    "account/email/password_changed": Mail("Passwort geändert", "Für dein Konto wurde ein neues Passwort gespeichert."),
    "account/email/password_set": Mail("Passwort eingerichtet", "Du kannst dich jetzt mit deinem Passwort anmelden."),
    "account/email/password_reset": Mail("Passwort zurückgesetzt", "Das Zurücksetzen deines Passworts ist abgeschlossen."),
    "mfa/email/webauthn_added": Mail("Passkey hinzugefügt", "Ein neuer Passkey wurde für dein Konto registriert."),
    "mfa/email/webauthn_removed": Mail("Passkey entfernt", "Ein Passkey wurde aus deinem Konto entfernt."),
    "mfa/email/recovery_codes_generated": Mail("Neue Wiederherstellungscodes", "Für dein Konto wurde ein neuer Satz Wiederherstellungscodes erstellt."),
    "mfa/email/totp_activated": Mail("Authenticator aktiviert", "Eine Authenticator-App wurde mit deinem Konto verbunden."),
    "mfa/email/totp_deactivated": Mail("Authenticator deaktiviert", "Die Authenticator-App wurde aus deinem Konto entfernt."),
}
