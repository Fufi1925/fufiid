# Fuff ID Android updates

- Aktiviere jeden freigegebenen Fuff-ID-Release standardmäßig auf dem bestehenden Produktionsserver bei PythonAnywhere EU. Ein Push auf GitHub allein erreicht die installierte App nicht. Prüfe nach der Aktivierung den Live-Server.
- Veröffentliche Änderungen an der Oberfläche, an Texten, an Fuffels Bewegungen und an Serverfunktionen als Server-Release, soweit die installierte App sie laden kann. Nutze dafür die vom Server gelieferten Seiten und statischen Dateien. Beim Öffnen der App sollen die Änderungen automatisch sichtbar werden.
- Baue und veröffentliche eine neue APK nur, wenn dafür das installierte Android-Paket geändert werden muss. Das betrifft zum Beispiel den nativen Startbildschirm, die Gerätesperre, Berechtigungen und Android-Schnittstellen.
- Liefere nötige native Updates mit dem bestehenden Signaturschlüssel über den integrierten Updater aus. Die App lädt das Paket selbst und öffnet die Android-Installationsbestätigung. Verweise im normalen Update-Ablauf auf die App und ihre Update-Anzeige.
- Prüfe nach dem Deployment den Live-Endpunkt `/android/update.json`. Bei einem reinen Server-Release muss sich `webRelease` ändern, während `versionCode` und der APK-Hash gleich bleiben. Bei einem nativen Release müssen Versionscode und Hash zur veröffentlichten APK passen.
