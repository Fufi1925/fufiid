# Mit Fuff ID anmelden · Android-Integration

Diese Anleitung richtet sich an Android-Entwickler und Coding-Assistenten. Sie beschreibt die bestehende Schnittstelle und zeigt, wie eine Partner-App Fuff ID vor dem eigenen Onboarding einbindet. Der Ablauf verwendet OpenID Connect (OIDC), Authorization Code und PKCE S256. Windows ist für eine spätere Integration vorgesehen.

## 1. Was du für die Integration brauchst

1. **Partner-App:** Android-Paketname, eigener Release-Signaturschlüssel, zwei Aktionen im ersten Bildschirm und ein HTTPS App Link für die Rückkehr.
2. **Partner-Backend:** ein Endpunkt zum Starten der Anmeldung, ein Endpunkt zum Abschließen und eine eigene Sitzungsverwaltung. Verwende für HTTP, OIDC und JWT etablierte Bibliotheken.
3. **Fuff-ID-Registrierung:** Bitte den Fuff-ID-Betreiber um einen Eintrag im [Entwicklerbereich](https://fufi.eu.pythonanywhere.com/developer/). Gib Anzeigename, optionales Logo, exakte HTTPS-Redirect-URL und benötigte Berechtigungen an. Der Client verwendet Authorization Code und RS256. Bei einem vertraulichen Client kommt das einmal ausgegebene Client-Secret in den Secret-Speicher des Partner-Backends. Ein öffentlicher nativer Client verwendet PKCE ohne Client-Secret.
4. **Rücksprungdomain:** Eine eigene Domain wie `login.partner.example`, auf der du `/.well-known/assetlinks.json` ausliefern kannst. Alle `.example`-Adressen und Paketnamen unten sind Platzhalter.

Der öffentliche Issuer lautet `https://fufi.eu.pythonanywhere.com`. Lade die [OIDC-Konfiguration](https://fufi.eu.pythonanywhere.com/.well-known/openid-configuration) ausgehend von diesem fest hinterlegten Issuer. Für einen lokalen Testserver siehe [README](../README.md#lokal-starten).

## 2. Die erste App-Öffnung

Entscheide anhand einer vom eigenen Backend bestätigten Sitzung, welchen Bildschirm du zeigst. Das gilt beim Start nach einer Installation und bei späteren App-Starts.

| Zustand | Anzeige |
| --- | --- |
| Keine Sitzung | Startbildschirm mit **Anmelden** und **Konto erstellen** vor dem eigenen Onboarding |
| Anmeldung läuft | Warteanzeige mit Möglichkeit zum Abbrechen. Nach Rückkehr verarbeitet die App den Callback |
| Sitzung ist gültig | Beim ersten erfolgreichen Login folgt das eigene Onboarding, danach der geschützte App-Bereich |
| Sitzung abgelaufen oder widerrufen | Erneute Anmeldung anbieten |

Zeige den Namen und das Logo deiner App. Eine Änderung am Branding darf den fest konfigurierten Issuer, Client oder Callback nicht verändern. Für das von Fuff ID registrierte Branding liefert `GET /api/v1/clients/<client_id>/` ein JSON-Objekt mit `name` und `logo_url`. Bei fehlendem Logo ist `logo_url` gleich `null`. Zugangsdaten, Passkeys und Sicherheitscodes werden nur in der Oberfläche von Fuff ID eingegeben.

Fuff ID liefert Anmeldung, Registrierung und Freigabe direkt vom Server aus. Bestehende Partner erhalten das aktuelle Layout beim nächsten Aufruf ihres bisherigen HTTPS-Autorisierungslinks. Client-ID, Callback und Token-Austausch bleiben gleich. Ein selbst gebauter Startbildschirm vor der Weiterleitung ist Teil der Partner-App und wird mit deren App-Update geändert.

### Anmelden

1. Die Partner-App fordert beim eigenen Backend einen neuen Anmeldeversuch für `login` an.
2. Sie öffnet die vom Backend zurückgegebene HTTPS-Adresse `https://fufi.eu.pythonanywhere.com/authorize/?…` per ungebundenem Android-`ACTION_VIEW`-Intent. Android kann den verifizierten App Link in der installierten Fuff-ID-App öffnen. Ohne Fuff-ID-App oder bei deaktivierten App Links übernimmt der Browser. Ein fest eingetragener Paketname würde diesen Fallback verhindern.
3. Hat Fuff ID eine App-Sperre aktiviert, prüft die Fuff-ID-App zuerst die lokale Entsperrung. Je nach Einstellung nutzt sie Fingerabdruck oder Geräte-PIN. Die serverseitige Freigabe folgt separat.
4. Fuff ID zeigt den registrierten App-Namen sowie die beantragten Daten. Die Person wählt **Zulassen** oder **Ablehnen**. Nach **Zulassen** bestätigt sie diese Freigabe mit einem eingerichteten Passkey, Authenticator-Code oder E-Mail-Code. Wenn keine dieser Methoden eingerichtet ist, verwendet Fuff ID das Kontopasswort.
5. Fuff ID leitet an die registrierte HTTPS-Rücksprungadresse weiter. Android kann darüber die Partner-App öffnen. Erst nach Prüfung durch das Partner-Backend beginnt die Sitzung.

### Konto erstellen

Fordere einen neuen Versuch für `signup` an. Das Backend baut dieselbe Autorisierungsanfrage mit `prompt=create`. Öffne sie gezielt im Browser, etwa in einem Custom Tab mit explizit gesetztem Browserpaket. Damit bleibt die Kontoerstellung im Web, auch wenn Fuff ID installiert ist. Nach Registrierung und gegebenenfalls E-Mail-Bestätigung läuft derselbe Freigabe- und Rücksprungablauf.

Die produktive Registrierung unterliegt den [Regeln für den geschlossenen Test](../README.md#geschlossener-test). Für neue Testkonten muss der Betreiber die Adresse freigeben. Bei geschlossener Registrierung bleibt **Anmelden** für bestehende Konten erreichbar. Ist im Browser bereits ein Fuff-ID-Konto angemeldet, setzt `prompt=create` die Freigabe mit diesem Konto fort. Für ein neues Konto muss die Person zuerst die bestehende Fuff-ID-Sitzung im Browser beenden.

## 3. Android App Link und Startcode

Registriere bei Fuff ID exakt `https://login.partner.example/oidc/callback`. Ein Beispiel für den Empfänger im Android-Manifest:

```xml
<activity android:name=".OidcCallbackActivity" android:exported="true">
    <intent-filter android:autoVerify="true">
        <action android:name="android.intent.action.VIEW" />
        <category android:name="android.intent.category.DEFAULT" />
        <category android:name="android.intent.category.BROWSABLE" />
        <data android:scheme="https"
              android:host="login.partner.example"
              android:path="/oidc/callback" />
    </intent-filter>
</activity>
```

Liefere auf derselben Domain `/.well-known/assetlinks.json` mit HTTP 200, HTTPS und dem MIME-Typ `application/json` aus. Verwende den Fingerabdruck des tatsächlich installierten Release-Builds. Bei Play App Signing ist das der App-Signaturschlüssel aus der Play Console.

```json
[
  {
    "relation": ["delegate_permission/common.handle_all_urls"],
    "target": {
      "namespace": "android_app",
      "package_name": "com.example.partner",
      "sha256_cert_fingerprints": ["HIER_DEN_SHA256_FINGERABDRUCK_EINTRAGEN"]
    }
  }
]
```

Der folgende Kotlin-Ausschnitt benötigt `androidx.browser`. Übergib für die Registrierung ein Paket, das du anhand der verfügbaren Browser ermittelt hast, beispielsweise über die Browserauswahl deiner App. Falls dieses Paket nicht verfügbar ist, zeige eine Meldung mit erneuter Browserauswahl.

```kotlin
import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent

fun openFuffLogin(
    activity: Activity,
    authorizationUrl: String,
    createAccount: Boolean,
    browserPackage: String?
) {
    val uri = Uri.parse(authorizationUrl)
    require(uri.scheme == "https" &&
        uri.encodedAuthority == "fufi.eu.pythonanywhere.com" &&
        uri.encodedPath == "/authorize/")
    if (createAccount) {
        require(!browserPackage.isNullOrBlank())
        val tab = CustomTabsIntent.Builder().build()
        tab.intent.setPackage(browserPackage)
        tab.launchUrl(activity, uri)
    } else {
        activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }
}
```

Verarbeite den Rücksprung in `onCreate` und bei Wiederverwendung einer Activity auch in `onNewIntent`. Prüfe vor dem Weiterreichen Scheme, exakten Host, Pfad und einmaliges Vorhandensein der erwarteten Query-Felder. Ein Intent ist Eingabe von außen. Auch mit verifiziertem App Link muss der Server den Loginversuch und seine Daten prüfen. Nutze eine Fallback-Seite auf deiner Callback-Domain, die bei fehlender App-Zuordnung verständlich erklärt, wie der Nutzer zur App zurückkehrt oder die Anmeldung neu startet. Protokolliere auf dieser Route keine Query-Parameter und binde keine Drittanbieter-Ressourcen ein.

## 4. Partner-Backend · der Vertrag zwischen App und Server

Die folgenden `/auth/fuff/…`-Routen sind Vorschläge für **dein** Backend. Die tatsächlichen Fuff-ID-Routen stehen in Abschnitt 5. Verwende HTTPS und binde jeden Loginversuch an die App-Instanz, die ihn gestartet hat.

### Start · `POST /auth/fuff/start`

- Akzeptiere ausschließlich den Modus `login` oder `signup`. Client-ID, Redirect-URL und Scopes stehen fest in der Serverkonfiguration.
- Erzeuge eine Versuchs-ID, ein zufälliges `state`, ein zufälliges `nonce` und einen unabhängigen PKCE-`code_verifier` mit einem kryptografischen Zufallsgenerator. Mit 32 Zufallsbytes pro Wert und Base64url ohne Padding hat der Verifier 43 Zeichen.
- Speichere diese Daten kurzzeitig serverseitig. Binde den Versuch an die anfragende App-Instanz, etwa mit einem unabhängigen, einmaligen Transaktionsgeheimnis. Übertrage dieses Geheimnis ausschließlich über deine HTTPS-API. Es gehört weder in die Autorisierungs-URL noch in den Callback.
- Berechne `code_challenge = base64url(SHA256(ASCII(code_verifier)))`. Füge die Parameter per URL-Builder hinzu. Die App erhält Versuchs-ID, das Transaktionsgeheimnis, falls du diese Bindung verwendest und die vollständige Autorisierungs-URL. Der Verifier bleibt bei dieser Architektur im Backend.

```text
GET https://fufi.eu.pythonanywhere.com/authorize/
  ?client_id=PARTNER_CLIENT_ID
  &redirect_uri=https%3A%2F%2Flogin.partner.example%2Foidc%2Fcallback
  &response_type=code
  &scope=openid%20profile%20email
  &state=ZUFALLSWERT
  &nonce=ZUFALLSWERT
  &code_challenge=PKCE_CHALLENGE
  &code_challenge_method=S256
```

Die Zeilenumbrüche dienen der Darstellung. Für **Konto erstellen** ergänze `&prompt=create`. Speichere auf dem Gerät den Bezug zum laufenden Versuch so, dass ein kurzer Prozessneustart den Callback nicht unbrauchbar macht.

### Abschluss · `POST /auth/fuff/complete`

1. Empfange Versuchs-ID, den Nachweis der Start-Instanz, `state` und entweder `code` oder `error` aus dem Callback. Prüfe bei einer Autorisierungsantwort auch das übergebene `iss` gegen den erwarteten Issuer. Verwerfe abgelaufene, fremde oder bereits beanspruchte Versuche. Führe diesen Schritt atomar aus, damit parallele Callbacks keinen Code doppelt verwenden.
2. Bei `error=access_denied` beende den Versuch und zeige wieder den Anmeldebildschirm. Erzeuge erst nach erfolgreicher Prüfung eine Sitzung.
3. Tausche den Code am fest konfigurierten Token-Endpunkt gegen Tokens. Die Fuff-ID-Codelaufzeit beträgt 60 Sekunden. Verwende denselben Redirect und den gespeicherten PKCE-Verifier.
4. Validiere das ID-Token mit einer OIDC-Bibliothek. Prüfe RS256 und die Signatur gegen JWKS, erwarteten Issuer, Audience, gegebenenfalls `azp`, Ablaufzeit, vorhandenes `sub` und das gespeicherte `nonce`. Verwende als stabilen Schlüssel für dein Nutzerkonto das Paar `(iss, sub)`. E-Mail und Benutzername können sich ändern.
5. Erzeuge oder erneuere deine eigene serverseitige Sitzung und liefere der App nur das dafür nötige Sitzungsmerkmal. Behandle jede spätere API-Anfrage separat. Rechte und Kontozuordnung stammen aus der geprüften Server-Sitzung.

### Sitzung nach einem Neustart

Die Partner-App speichert ihr Sitzungsmerkmal verschlüsselt, etwa mit einem Schlüssel aus dem Android Keystore. Beim nächsten Start fragt sie das Partner-Backend, ob die Sitzung gültig ist. Das Backend speichert Fuff-ID-Tokens verschlüsselt und rotiert sie, wenn es einen Refresh-Token verwendet. Schreibe erneuerte Tokens atomar und serialisiere Refresh-Vorgänge pro Sitzung. Ein beim Refresh abgelehnter oder widerrufener Zugriff führt zur erneuten Anmeldung. Bei Verbindungsfehlern zeige einen Versuch zum erneuten Verbinden.

Fuff ID stellt Access-Tokens für fünf Minuten aus. Refresh-Tokens rotieren und haben eine konfigurierte Inaktivitätsgrenze von sieben Tagen nach Ablauf des zugehörigen Access-Tokens. So kann eine App angemeldet bleiben, solange ihre Sitzung gültig ist. Abmeldung, Widerruf, ein Sicherheitsereignis oder Inaktivität können eine neue Anmeldung erfordern. Falls dein Dienst bei einem zentralen Widerruf automatisch seine eigene Sitzung beenden soll, prüfe den zentralen Zugriff regelmäßig und bei wichtigen Aktionen. Eine eigenständige langlebige Partner-Sitzung würde einen Widerruf sonst erst beim nächsten zentralen Check bemerken.

## 5. Fuff-ID-Endpunkte und Berechtigungen

| Methode und Pfad am Issuer | Zweck |
| --- | --- |
| `GET /.well-known/openid-configuration` | OIDC-Metadaten |
| `GET /.well-known/jwks.json` | Öffentliche Schlüssel zum Prüfen der ID-Token-Signatur |
| `GET /authorize/` | Start von Login, Registrierung und Freigabe |
| `POST /token/` | Code gegen Tokens tauschen oder Access-Token aktualisieren |
| `GET /userinfo/` | Freigegebene Identitätsdaten per `Authorization: Bearer …` |
| `POST /revoke_token/` | Token beim Abmelden oder Trennen widerrufen |

Sende den Token-Austausch als `application/x-www-form-urlencoded`. Für einen öffentlichen Client sind `grant_type=authorization_code`, `client_id`, `redirect_uri`, `code` und `code_verifier` erforderlich. Ein vertraulicher Client authentifiziert sich zusätzlich serverseitig, beispielsweise per HTTP Basic mit Client-ID und Client-Secret. Für Refresh verwende `grant_type=refresh_token` und den aktuellen `refresh_token` mit der passenden Client-Authentifizierung. Für den Widerruf sende `token` und dieselbe Client-Identifikation beziehungsweise Authentifizierung. Der aktuelle Discovery-Datensatz veröffentlicht derzeit keinen `revocation_endpoint`; verwende für Fuff ID daher den dokumentierten Pfad `/revoke_token/`.

| Scope | Ergebnis |
| --- | --- |
| `openid` | Pflicht für OIDC. Stabile Konto-ID im Claim `sub` |
| `profile` | `preferred_username` |
| `email` | `email` und `email_verified`, falls eine bestätigte Hauptadresse vorliegt |
| `picture` | Optionaler Zugriff auf das Profilbild über `GET /api/v1/profile-picture/` mit Bearer-Access-Token |
| `data` | Optionaler Zugriff auf die Daten-API der registrierten App, siehe [README](../README.md#eigene-apps-integrieren) |

Das Profilbild wird nach ausdrücklicher Freigabe des Scopes `picture` über `GET /api/v1/profile-picture/` als JPEG bereitgestellt. Sende den gültigen Access-Token im Authorization-Header. HTTP 404 bedeutet, dass kein Bild hinterlegt ist. Ohne Berechtigung oder nach Widerruf schlägt die Anfrage fehl. Das abrufbare App-Logo gehört zur Partner-App. Die Freigabe kann unter **Verbundene Apps** widerrufen werden. Beim Abmelden beendet dein Backend zusätzlich die eigene Sitzung und die App löscht ihr gespeichertes Sitzungsmerkmal.

## 6. Welche Schlüssel wohin gehören

| Schlüssel oder Nachweis | Speicherort und Zweck |
| --- | --- |
| APK-Signaturschlüssel der Partner-App | Privater Release-Speicher der Partner-App oder Play App Signing. Der öffentliche Zertifikat-Fingerabdruck steht in der Digital-Asset-Links-Datei |
| Android Keystore der Partner-App | Hält den privaten Geräteschlüssel oder lokalen Verschlüsselungsschlüssel für die Partner-Sitzung |
| Partner-Backend-Schlüssel und optionales OIDC-Client-Secret | Privater Secret-Speicher des Partner-Backends |
| Privater OIDC-Signaturschlüssel von Fuff ID | Bleibt bei Fuff ID. Partner prüfen mit den öffentlichen JWKS-Schlüsseln |
| Passkey | Der private Schlüssel bleibt beim Passkey-Anbieter des Nutzers. Fuff ID prüft die signierte Antwort anhand des öffentlichen Schlüssels |
| PKCE-Verifier | Einmalwert für einen Loginversuch. In diesem Aufbau serverseitig gespeichert und ausschließlich für den Token-Austausch verwendet |

Für eine zusätzliche Gerätebindung kann die Partner-App ein nicht exportierbares Schlüsselpaar im Android Keystore erzeugen und nur den öffentlichen Schlüssel beim **eigenen** Backend registrieren. Dieses kann eine frische, einmalig verwendbare Challenge vorgeben, die die App signiert und das Backend anschließend prüft. Das ist eine optionale Erweiterung des Partner-Backends. Der aktuelle Fuff-ID-OIDC-Endpunkt registriert dafür keinen Partner-Geräteschlüssel. Fuff ID und Partner-App teilen keine privaten Signaturschlüssel.

## 7. Beispiele und Abnahme

- [Serverseitiges OIDC-Beispiel mit Authlib](../testapp/urls.py) für Start, Callback und Widerruf. Ergänze für Android die native Rückleitung und deine Sitzungs-API.
- [Fuff-ID-App](../android/fuff-id/README.md) für den Android-Link und die lokale App-Sperre.
- Die alte Fusch-Anbindung verwendet die spezielle Brücke `/fusch/callback/` und `fuschid://login/callback`. Für neue Partner verwende einen HTTPS App Link auf der eigenen Domain mit eigener Client-ID.

Prüfe vor der Freigabe:

- Erststart zeigt Login vor dem Onboarding. Neustart mit gültiger Sitzung öffnet den richtigen Bereich.
- **Anmelden** öffnet mit verifiziertem App Link die Fuff-ID-App. Ohne App oder bei deaktivierten unterstützten Links läuft der Browserweg. **Konto erstellen** öffnet auch mit installierter Fuff-ID-App den Browser.
- Lokale App-Sperre mit PIN und Fingerabdruck sowie serverseitige Freigabe jeweils separat prüfen.
- Bestätigung und Abbruch führen korrekt zurück. Ein abgelehnter, abgelaufener oder wiederholter Versuch erzeugt keine Sitzung.
- Falsches `state`, falsches `nonce`, fremde Audience, unpassender Issuer und ungültige Signatur werden abgelehnt.
- Eine App sieht nur ihre genehmigten Claims. Eine unbestätigte E-Mail wird nicht als bestätigte Adresse ausgegeben. Widerruf, Refresh-Rotation und Abmeldung beenden oder erneuern die Sitzung wie vorgesehen.

### Offizielle Grundlagen

[OAuth für native Apps · RFC 8252](https://www.rfc-editor.org/rfc/rfc8252) · [PKCE · RFC 7636](https://www.rfc-editor.org/rfc/rfc7636) · [OAuth Security BCP · RFC 9700](https://www.rfc-editor.org/rfc/rfc9700) · [OpenID Connect Core](https://openid.net/specs/openid-connect-core-1_0.html) · [Android App Links](https://developer.android.com/training/app-links) · [Android Keystore](https://developer.android.com/privacy-and-security/keystore)
