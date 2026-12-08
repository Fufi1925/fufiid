# Fuff ID für Android

Die Android-App ab Android 11 öffnet die Kontoseiten der Fuff-ID-Instanz. Die App-Oberfläche nutzt eigene mobile Ansichten mit einer festen Icon-Navigation. Die optionale Gerätesperre und verifizierte App Links sind nativ. Die Kontodaten und Freigaben kommen vom Server. Passkeys in der App benötigen eine aktuelle Android System WebView mit Web Authentication. TOTP lässt sich unter Einstellungen → Passkeys und Authentifizierungscodes mit einer Authenticator-App einrichten.

Der Android App Link gilt für https://fufi.eu.pythonanywhere.com/authorize/. Der Server veröffentlicht den Fingerabdruck des Release-Zertifikats unter /.well-known/assetlinks.json. Die Freigabe erfordert einen neuen Nachweis nach dem Antippen von Zulassen.

## Einführung

Beim ersten normalen App-Start erklärt Fuffel die sichtbaren Bedienelemente. Die Tour lässt sich überspringen. Android-Widgets wurden ab Version 1.0.21 entfernt.

## Updates

Unter Einstellungen → App → Benachrichtigungen lassen sich Hinweise für dieses Gerät aktivieren. Android prüft mit der vorhandenen Sitzung regelmäßig auf neue Kontoaktivität (geplantes Intervall 15 Minuten, bei Energiesparmodus oder fehlender Verbindung später). Die erste erfolgreiche Prüfung setzt den Ausgangspunkt. Mehrere neue Ereignisse ergeben einen gemeinsamen Hinweis. Namen, E-Mail-Adressen und Einzelheiten werden erst in der App angezeigt.

Beim Öffnen prüft die installierte App automatisch den Server auf Updates. Kontoseiten, Layouts, Texte und serverseitige Funktionen erscheinen nach dem Deployment in der App. Die [Release-Regel im Repo](../../AGENTS.md) gilt für alle künftigen Änderungen.

Eine neue APK wird nur veröffentlicht, wenn sich das installierte Paket ändern muss, etwa für den nativen Startbildschirm oder die Android-Gerätesperre. Die App lädt solche Updates im Hintergrund herunter. Sie prüft Paketname, Versionscode, Dateigröße, SHA-256 und Signaturzertifikat. Android fragt vor der Installation nach Bestätigung. Unter Einstellungen → App-Updates lässt sich die Prüfung auch direkt starten.

Erhöhe bei einer nötigen APK den Versionscode im Android-Manifest. Das Build-Skript erzeugt `dist/update.json` aus der signierten APK. Veröffentliche beide Dateien gemeinsam und prüfe anschließend die Live-Version unter `/android/update.json`.

## Build

Benötigt werden ein JDK 17, Python 3, Android Build Tools mit aapt2 und zipalign sowie Android Platform 34. Setze ANDROID_PLATFORM_JAR auf android.jar, ANDROID_BUILD_TOOLS auf den Build-Tools-Ordner und FUFF_SIGNING_DIR auf einen privaten Ordner mit key.pkcs8 und cert.pem. Starte dann ./build.sh. Das Skript überprüft die heruntergeladenen Bibliotheken und die Signatur der APK in dist/. Updates benötigen den ursprünglichen Signaturschlüssel.
