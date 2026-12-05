# Fuff ID für Android

Die Android-App ab Android 11 öffnet die Kontoseiten der Fuff-ID-Instanz. Die App-Oberfläche nutzt eigene mobile Ansichten mit einer festen Icon-Navigation. Die optionale Gerätesperre und verifizierte App Links sind nativ. Die Kontodaten und Freigaben kommen vom Server. Passkeys in der App benötigen eine aktuelle Android System WebView mit Web Authentication. TOTP lässt sich unter Einstellungen → Passkeys und Authentifizierungscodes mit einer Authenticator-App einrichten.

Der Android App Link gilt für https://fufi.eu.pythonanywhere.com/authorize/. Der Server veröffentlicht den Fingerabdruck des Release-Zertifikats unter /.well-known/assetlinks.json. Die Freigabe erfordert einen neuen Nachweis nach dem Antippen von Zulassen.

## Build

Benötigt werden ein JDK 17, Android Build Tools mit aapt2 und zipalign sowie Android Platform 34. Setze ANDROID_PLATFORM_JAR auf android.jar, ANDROID_BUILD_TOOLS auf den Build-Tools-Ordner und FUFF_SIGNING_DIR auf einen privaten Ordner mit key.pkcs8 und cert.pem. Starte dann ./build.sh. Das Skript überprüft die heruntergeladenen Bibliotheken und die Signatur der APK in dist/. Updates benötigen den ursprünglichen Signaturschlüssel.
