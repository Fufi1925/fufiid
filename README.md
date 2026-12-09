# fufid

Django-Identitätsanbieter mit OIDC, Passkeys und einer nach Account und Client getrennten Daten-API. Der Zugang zur Registrierung ist standardmäßig geschlossen. Der Textspeicher ist eine eigenständige Django-Anwendung und greift ausschließlich über OIDC und HTTPS beziehungsweise lokales HTTP auf das Backend zu.

## Fuff Labs

Dieses Repository enthält Fuff ID mit Server, Website, Android-App und Login-Dokumentation. Die eigenständigen Apps findest du in ihren eigenen Repositories.

- [Fuff Codes](https://github.com/fufflabs/fuff-codes) für Offline-Einmalcodes.
- [Fusch](https://github.com/fufflabs/Fusch) mit eigenem Android-Quellcode und Releases.

## Geschlossener Test

Die [Kontoverwaltung](https://fufi.eu.pythonanywhere.com/account/) läuft auf PythonAnywhere EU. Bestehende Konten können sich anmelden. Für neue Konten trägt ein berechtigter Betreiber die Adresse unter [Entwicklerbereich → Testfreigaben](https://fufi.eu.pythonanywhere.com/developer/accounts/testparticipant/) ein. Danach kann die Person ihr Konto selbst erstellen und die Adresse über den zugesandten Link bestätigen. Mit `ACCOUNTS_OPEN_SIGNUP=0` ist die Registrierung auch für freigegebene Adressen geschlossen. Lokale Wegwerftests mit `ACCOUNTS_LOCAL=1` benötigen keine Freigabeliste.

## Lokal starten

Python 3.12 und OpenSSL sind erforderlich. Führe die Befehle im Projektverzeichnis aus.

```bash
python3.12 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
umask 077
mkdir -p state
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out state/oidc.pem
export DJANGO_SECRET_KEY="$(openssl rand -hex 48)"
export ACCOUNTS_OIDC_KEY="$PWD/state/oidc.pem"
export ACCOUNTS_LOCAL=1
python manage.py migrate
python manage.py createcachetable
python manage.py createsuperuser
python manage.py collectstatic --noinput
python manage.py runserver localhost:3000
```

- Account-Verwaltung unter `http://localhost:3000/`.
- Entwicklerbereich unter `http://localhost:3000/developer/`. Ein Staff-Account ist erforderlich.
- Für lokale Registrierung mit Wegwerfkonten setze beim Serverstart `ACCOUNTS_OPEN_SIGNUP=1`. Entferne diese Variable für geschlossene Tests und lege Teilnehmer im Entwicklerbereich an.
- Passkeys benötigen eine sichere Origin. Für den lokalen Test verwende durchgängig den Hostnamen `localhost`. Das Gerät bestätigt den Zugriff lokal per Biometrie oder PIN. Der Server erhält die kryptografische Bestätigung.

### Test-App

Öffne ein zweites Terminal im gleichen Projektordner. Setze dort dieselben Backend-Variablen für den Registrierungsschritt. Registriere den Test-Client genau einmal und notiere seine Client-ID.

```bash
source .venv/bin/activate
python manage.py register_testapp
export TESTAPP_CLIENT_ID='<ausgegebene Client-ID>'
export TESTAPP_SECRET_KEY="$(openssl rand -hex 48)"
export TESTAPP_ISSUER=http://localhost:3000
export DJANGO_SETTINGS_MODULE=testapp.settings
python -m django migrate
python -m django runserver 127.0.0.1:3100
```

Öffne `http://127.0.0.1:3100/`. Melde dich an, erlaube den Zugriff, speichere einen Text und melde dich erneut an. Über die zentrale Account-Verwaltung kannst du einen Passkey anlegen und für die nächste zentrale Anmeldung verwenden. Die Abmeldung aus dem Textspeicher beendet dessen Sitzung. Für eine neue zentrale Anmeldeaufforderung melde dich zusätzlich am Konto ab.

## Eigene Apps integrieren

Für Android gibt es eine [vollständige Integrationsanleitung](docs/android-login-integration.md) mit Erststart, App Links, Freigabe, Rücksprung, Sitzungen und Schlüsseln.

1. Registriere im Entwicklerbereich pro App einen Client mit RS256, einer festen Redirect-URL und den gewünschten Berechtigungen. Die Test-App verwendet einen öffentlichen Client. Native Apps starten den Login im Systembrowser und verwenden eine registrierte App-Link-URL.
2. Lade die Discovery-Konfiguration von `/.well-known/openid-configuration` am Issuer. Verwende Authorization Code mit PKCE S256, zufälligem `state` und `nonce`. Lass eine etablierte OIDC-Bibliothek Issuer, Signatur über JWKS, Algorithmus, Audience, Ablauf und Nonce prüfen.
3. Verwende `openid` für die Identität, `profile` für den Anzeigenamen und `data` für den Datenspeicher. Identifiziere Nutzer mit dem Paar aus `iss` und `sub`. Verschlüssele native Tokens mit einem Schlüssel aus dem Android Keystore oder verwahre sie im jeweiligen Plattform-Tresor. Serverseitige Clients halten Tokens auf ihrem Server.
4. Übermittle Access-Tokens im Header `Authorization: Bearer …`. Access-Tokens laufen nach fünf Minuten ab. Neu ausgegebene Refresh-Tokens ersetzen die alten. Bei Abmeldung kannst du den Widerrufsendpunkt `/revoke_token/` verwenden.

| Methode | Pfad | Verhalten |
|---|---|---|
| GET | `/api/v1/records/` | Aktueller Datensatz pro Schlüssel inklusive Löschmarkierungen |
| GET | `/api/v1/records/<key>/` | Aktueller Wert und Version eines vorhandenen Eintrags |
| PUT | `/api/v1/records/<key>/` | JSON mit `value`. Sende `If-Match: "0"` zum Anlegen oder die bekannte Version zum Ändern |
| DELETE | `/api/v1/records/<key>/` | Sende die bekannte Version in `If-Match`. Erzeugt eine Löschmarkierung mit erhöhter Version |

Bei HTTP 412 lädt der Client den aktuellen Stand und löst den Konflikt. Pro Benutzer und App gelten 128 Schlüssel inklusive Löschmarkierungen und 8 KiB pro gespeichertem Wert. Datenversionen sind für Synchronisation und Konflikterkennung. Ein gelöschter Wert ist über die API nicht mehr abrufbar. Aufbewahrte Backups können ältere Daten enthalten.

## PythonAnywhere EU

Der dokumentierte Gratis-Tarif hat eine Web-App mit einem Worker, 512 MiB Speicherplatz, ein CPU-Kontingent und eine monatliche Ablaufzeit. Die separate Test-App läuft deshalb lokal oder auf einem eigenen autorisierten Host. Prüfe ausgehende Verbindungen und installierbare Wheels im EU-Konto. Die REST-Aufrufe stammen aus der offiziellen Dokumentation. Die API wurde auf dem EU-Konto für Dateiübertragung, Bash-Konsole, WSGI, HTTPS und Reload verwendet.

1. Lege ein kostenloses EU-Konto an und erzeuge einen API-Token. Stelle `PYTHONANYWHERE_USERNAME`, `PYTHONANYWHERE_API_TOKEN` und optional `PYTHONANYWHERE_HOST=eu.pythonanywhere.com` im geschützten Terminal bereit.
2. Führe `python deploy/pythonanywhere.py probe` und `python deploy/pythonanywhere.py stage` aus. Der zweite Befehl lädt die Deployment-Dateien des letzten Commits als ein Archiv hoch und gibt den Bash-Befehl für dieses Release aus.
3. Führe den ausgegebenen Befehl einmal in einer PythonAnywhere-Bash-Konsole aus. Er verwaltet Schlüssel, virtuelle Umgebung, Sicherung, Migration und statische Dateien. API-erstellte Konsolen starten laut Dokumentation erst beim Verbinden im Browser.
4. Führe lokal `python deploy/pythonanywhere.py activate` aus. Das Skript setzt WSGI und HTTPS, lädt die App neu und prüft `/health/`. Die Account-Verwaltung liegt danach unter `https://<Benutzername>.eu.pythonanywhere.com/`.
5. Lege den ersten Betreiber einmal in der eigenen PythonAnywhere-Bash-Konsole an. Dieser Befehl nutzt das aktive Release. Wähle einen neuen Benutzernamen und eine freie E-Mail-Adresse. Das Passwort gibst du direkt beim Hoster ein.

   ```bash
   (set -e; source ~/fufid/state/settings.env; cd "$(sed -n "s/^sys.path.insert(0, '\([^']*\)').*/\1/p" /var/www/"${USER,,}"_eu_pythonanywhere_com_wsgi.py)"; ~/fufid/venvs/"$(sha256sum requirements.txt | cut -d ' ' -f1)"/bin/python manage.py createsuperuser)
   ```

Mit einer bereits geöffneten PythonAnywhere-Bash-Konsole erledigt `python deploy/pythonanywhere.py deploy --console <Konsolen-ID>` Upload, Vorbereitung, Aktivierung und Prüfung in einem Aufruf. Installiere Releases mit inkompatiblen Migrationen erst nach einem Wiederherstellungstest. Bei einer fehlgeschlagenen Aktivierung versucht das Skript, vorhandene WSGI-Konfiguration und Web-App-Einstellungen zurückzusetzen. Eine Datenbankmigration wird dabei nicht rückgängig gemacht. Lies die Backup-Anleitung, bevor du eine neue Datenbankdatei einsetzt.

Quellen [PythonAnywhere REST API](https://help.pythonanywhere.com/pages/API/) · [Gratis-Tarif](https://help.pythonanywhere.com/pages/FreeAccountsFeatures/) · [Deployment-Beispiel](https://help.pythonanywhere.com/pages/IntegratingWithPythonAnywhere/).

### Backup, Wiederherstellung und Betrieb

Authenticator- und Wiederherstellungsgeheimnisse werden mit Fernet verschlüsselt.
`ACCOUNTS_MFA_KEY_FILE` verweist auf eine private Datei außerhalb der Datenbank.
Das Bootstrap-Skript erzeugt sie beim ersten Deployment. Für lokale Datenbanken
mit dauerhaft eingerichteter MFA sollte dieselbe Schlüsseldatei bei jedem Start
verwendet werden. Ohne Datei nutzt der lokale Modus einen temporären Schlüssel.

Aktiviere zuerst die neue Serverversion und führe danach `python manage.py protect_mfa`
aus, damit ältere Serverprozesse keine verschlüsselten Werte lesen müssen. Der
Befehl kann wiederholt werden und prüft beim Durchlauf vorhandene Chiffrate.
Bewahre den MFA-Schlüssel getrennt von Datenbank und Backup-Schlüssel auf. Eine
Wiederherstellung verschlüsselter MFA-Einträge benötigt zusätzlich diesen Schlüssel.
Bei Schlüsselwechsel steht der neue Fernet-Schlüssel in der ersten Zeile der
Schlüsseldatei, gefolgt von allen Schlüsseln, die für bestehende Daten gebraucht
werden. Ältere Schlüssel erst entfernen, wenn ihre Daten und Sicherungen nicht
mehr benötigt werden.

Setze `ACCOUNTS_BACKUP_KEY` auf eine geschützte Datei mit einem Fernet-Schlüssel und lagere eine Kopie des Schlüssels getrennt. Das Bootstrap-Skript erzeugt diesen Schlüssel für das Hosting.

```bash
python deploy/backup.py backup /pfad/db.sqlite3 /pfad/backup.enc
python deploy/backup.py restore /pfad/backup.enc /pfad/restored.sqlite3
```

Teste die wiederhergestellte Datei separat. Stoppe vor einem Wechsel alle Schreiber und bewahre die bisherige Datei auf. Verwende für den neuen Datenbankstand einen neuen Dateipfad, passe `ACCOUNTS_DATABASE` an und starte die Web-App neu. Nach einer Wiederherstellung aus einer älteren Sicherung widerrufe wiederhergestellte Sessions und Tokens, bevor du die App erneut öffnest. Überwache Plattenverbrauch und Ablaufdatum beim Hoster. Es läuft kein Hintergrunddienst für automatische Bereinigung.

E-Mail-Verifizierung und Passwort-Reset per Mail benötigen einen geeigneten SMTP-Dienst und einen echten Zustelltest. Allauth-Wiederherstellungscodes ersetzen einen verlorenen zweiten Faktor, wenn das Passwort noch bekannt ist. Beim Verlust aller Faktoren ohne konfigurierten Mailversand ist ein betreuter, separat identitätsgeprüfter Wiederherstellungsprozess nötig.

SQLite-Dateien enthalten Testdaten und müssen auf dem Host vor fremdem Zugriff geschützt werden. Konfiguriere und prüfe zusätzlich die Plattform-Logs, da Webserver trotz datenarmen Anwendungslogs Anfragepfade und Query-Parameter erfassen können. Berechtigungen und Backups müssen vor dem Einsatz mit sensiblen Daten geprüft werden. Der Textspeicher bietet keine Ende-zu-Ende-Verschlüsselung für Passworttresore.

## Prüfungen

```bash
python manage.py test
python -m unittest discover -s tests -p test_deploy.py
python manage.py makemigrations --check --dry-run
python -m pip check
```

Die automatisierten Tests decken Registrierungssperre, Passwortlogin, Sitzungswiderruf, OIDC Discovery und JWKS, PKCE-Codeaustausch, Refresh-Rotation, Scope-Prüfung, Datentrennung und Versionskonflikte ab. Der SQLite-Cache für Login-Drosselung wird durch `createcachetable` eingerichtet. Mit `pip-audit -r requirements.txt` kannst du die gepinnten Paketversionen gegen bekannte Schwachstellen prüfen.

Der Browser-Test `node tests/browser.cjs` benötigt Node.js, Playwright und Chromium sowie beide lokalen Server. Installiere Playwright mit `npm install --no-save playwright` und Chromium mit `npx playwright install chromium`. Aktiviere dafür die Registrierung nur in einer Wegwerf-Datenbank. Optional lässt sich ein vorhandener Chromium-Pfad über `CHROMIUM_PATH` angeben. Der Test legt ein zufälliges Testkonto an und registriert einen virtuellen CTAP2-Passkey.

### Ergebnisse dieser Umsetzung

- Elf Django-Tests bestanden. Konsistenz der Migrationen und Django-Produktionsprüfungen waren fehlerfrei.
- Chromium bestätigte Registrierung, Passwortlogin, den separaten OIDC-Client, Single Sign-on, Textspeicherung und erneutes Abrufen nach Abmeldung aus der Test-App. Registrierung und passwortloses Anmelden mit einem virtuellen CTAP2-Passkey bestanden.
- Eine verschlüsselte SQLite-Sicherung wurde in eine neue Datei zurückgespielt. Die logischen Inhalte der Originaldatei und der Wiederherstellung stimmten überein.
- 20 lokale Argon2id-Verifikationen hatten einen Median von 22,2 ms und ein Maximum von 26,8 ms. Auf PythonAnywhere EU dauerten zehn Prüfungen eines synthetischen Passworts im Median 85,8 ms und maximal 136,0 ms. Das misst ausschließlich Argon2id.
- `pip check` fand keine defekten Abhängigkeiten. `pip-audit` meldete keine bekannten Schwachstellen für die gepinnten Versionen.
- Drei lokale Deployment-Tests prüfen die Release-Kennung beim Neustart und die OIDC-Issuer-URL mit simulierten HTTP-Antworten.
- Das EU-Backend wurde nach Updates über Health und OIDC-Discovery geprüft. Der Betreiber bestätigte Passkey-Anmeldung auf seinem Gerät sowie zugestellte E-Mails und funktionierende Links. Ein lokaler Chromium-Test prüft zusätzlich die Anmeldung mit Passwort und Wiederherstellungscode.

## Website und Live-Status

Die Oberfläche verwendet [Pico CSS 2.1.1](https://picocss.com/) und das
[Fingerprint-Icon aus Lucide 0.468.0](https://lucide.dev/icons/fingerprint).
Die Originaldateien und ihre Lizenzen liegen in `static/vendor/`.

Unter [fufid](https://fufi.eu.pythonanywhere.com/) können Benutzer ein Konto
erstellen und sich anmelden. Die [Statusseite](https://fufi.eu.pythonanywhere.com/status/)
prüft bei jedem Abruf die Datenbank. Bestätigungs- und Rücksetzmails werden über das eingerichtete SMTP-Konto versendet.

Das schwarz-weiße Design folgt der Fufi-ID-Vorlage. Die Website lädt die Design-Assets vom eigenen Server.
