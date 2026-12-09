# Fuff Authenticator

Eigenständige Android-App ab Android 11. Die App erzeugt TOTP-Codes offline, scannt lokale Einrichtungs-QR-Codes und akzeptiert manuell eingegebene Base32-Schlüssel. Der Tresor liegt im privaten No-Backup-Verzeichnis. Sein AES-GCM-Schlüssel liegt im Android Keystore. Die optionale App-Sperre nutzt Android-Biometrie oder die Gerätesperre.

Ein Gerätewechsel erfolgt über eine explizit exportierte, passwortgeschützte Datei. Die Dateien verwenden AES-GCM und eine mit PBKDF2-HMAC-SHA-256 abgeleitete Schlüssellänge von 256 Bit. Import prüft die Authentizität der Datei, bevor Einträge angezeigt oder gespeichert werden. Vorhandene Einträge mit gleicher ID oder gleichen TOTP-Parametern bleiben erhalten.

Die separate Paketkennung lautet `id.fuff.authenticator`. Das Konto von Fuff ID bleibt für alle Tresorfunktionen optional. Die App-Version 0.1.0 enthält noch keine Fuff-ID-Verknüpfung und kein offizielles Label in der Fuff-ID-Freigabe. Für diese Etappe sind ein registrierter OIDC-Client, ein verifizierter HTTPS-App-Link und ein belastbarer Nachweis der aufrufenden App nötig. Die App verwendet in dieser Version keine Internetberechtigung.

## Bauen

Wie beim bestehenden Android-Build sind JDK 17, Android Platform 34 und die Android Build Tools erforderlich. Setze `ANDROID_PLATFORM_JAR`, `ANDROID_BUILD_TOOLS` und `FUFF_SIGNING_DIR`, dann führe `./build.sh` aus. Die signierte APK liegt in `dist/Fuff-Authenticator.apk`.

Die JVM-Tests unter `tests/` benötigen für den Backup-Test zusätzlich eine eigenständige `org.json`-Implementierung. Die Referenzwerte stammen aus [RFC 6238, Anhang B](https://www.rfc-editor.org/rfc/rfc6238#appendix-B). Kamera, Android Keystore, Biometrie und Dateiauswahl benötigen für die Abnahme ein Android-Gerät.
