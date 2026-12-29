# Sunus TV für PEAQ PGB 4000 und eine SYMFONISK-Lampe

Experimentelle Android-TV-App ab Android 13. Paket `de.kugelblytz.sunustv.test2`. Ziel ist Android TV 14. Dieses Modul verwendet aus der ursprünglichen App den ADB-Schlüsselmanager, den Aufnahmehelfer, Grafiken und Lizenztexte. Die ursprüngliche App bleibt separat.

## Verbindungsprüfung in Test 2

**Sunus TV Test 2** kann neben der ersten Version installiert werden. Eine alte Übertragung vorher ausschalten. Lampe auswählen, Standard wählen und **Verbindung prüfen** drücken. Die Prüfung liest Gerätekennung, Lautstärke und Wiedergabestatus. Sie startet keine Aufnahme und ändert weder Quelle noch Lautstärke. Die Anzeige nennt bei einem Fehler die fehlgeschlagene Abfrage und gegebenenfalls HTTP- und UPnP-Fehlernummern. Nur diese Zeile zur Diagnose weitergeben. Bei Erfolg auf **Einschalten** drücken. Die eigentliche Audiowiedergabe benötigt zusätzlich eine Verbindung von der Lampe zurück zur Box.

## Erstes Ausprobieren

1. Lampe in Sonos als einzelnen Raum betreiben. Box und Lampe ins gleiche vertrauenswürdige Heimnetz bringen. Die Lampe ruft den Ton unverschlüsselt per HTTP ab.
2. Sunus TV öffnen, **Lampe suchen** drücken und den passenden Raum wählen. Die Lautstärke bleibt beim Verbindungsaufbau unverändert.
3. **Lokales ADB koppeln** wählen und die Benachrichtigung zulassen. In den Entwickleroptionen der Box „Drahtloses Debugging“ öffnen und „Gerät mit Kopplungscode koppeln“ wählen. Den Dialog offen lassen und die sechs Ziffern in der Sunus-Benachrichtigung eingeben. Die Antwort muss innerhalb von zwei Minuten erfolgen. Kein Code gehört in ein Ticket.
4. Zurück zu Sunus TV, den Modus prüfen und **Einschalten** drücken. Mit Home die normale ARD-, ZDF-, ARTE- oder YouTube-App starten. Beim App-Wechsel bleibt der Dienst aktiv. Nur der von der Box gelieferte Ton ist verfügbar. Geschützte Inhalte können stumm bleiben.
5. In Sunus TV mit Links und Rechts am Hauptschalter oder mit − und + die Lampenlautstärke ändern. **Ausschalten** oder **Stopp** in der Benachrichtigung beendet den Stream und löscht den Startwunsch.

### Wenn die Box keine Antwort auf Benachrichtigungen unterstützt

Über **Modus** den **Standard** wählen und die Audio- sowie die Android-Bildschirmfreigabe bestätigen. Wenn Android eine Auswahl anbietet, den ganzen Bildschirm wählen. Sunus TV liest nur die freigegebene Audiowiedergabe, keine Bilder und kein Mikrofonsignal. Der TV-Ausgang kann parallel hörbar bleiben. Eine neue Sitzung erfordert eine neue Freigabe. Die Benachrichtigungsantwort, ADB über Loopback und die Aufnahmefreigabe sind auf der PEAQ ungeprüft.

### Verhalten und Grenzen

- ADB gewährt weitreichende Rechte. Die App verbindet sich nur mit 127.0.0.1 und nutzt den festen Sunus-Aufnahmehelfer. Kein automatisches Einschalten von Debugging, keine Änderung globaler Einstellungen. Mit **ADB trennen** die Kopplung in der App deaktivieren. Unter „Drahtloses Debugging“ das Gerät „Sunus“ vergessen, um die Autorisierung in Android zu widerrufen.
- Im lokalen ADB-Modus soll nach Standby oder Neustart nur bei vorher aktiviertem Stream wieder verbunden werden. Android muss den Start zulassen, das Netzwerk verfügbar sein und die Autorisierung weiter gelten. Bei ADB-Fehlern die Kopplung prüfen. Nach einem Netzwerkfehler folgen höchstens vier weitere Versuche je Ausfall. Die gespeicherte Sonos-Kennung muss stimmen. Eine andere Quelle auf der Lampe hat bei laufender Sitzung Vorrang. Beim bewussten Einschalten wird die aktuelle Wiedergabe ersetzt.
- PCM mit 48 kHz, Stereo, 16 Bit. Kein konfigurierter Zusatzpuffer, keine künstliche Verzögerung. Transport, Audioaufnahme und Sonos puffern weiterhin. „Tonsignal vorhanden“ misst nur den Eingang. Es sagt nichts über Wiedergabe oder Synchronität aus. Zuerst Bild und Ton nach [Testprotokoll](../Anpassungsplan.md) vergleichen. Bei deutlichem Versatz keine weitere Verzögerung hinzufügen.
- Die Empfänger-IP und ein zufälliger Sitzungspfad beschränken den HTTP-Zugriff. Das ist keine verschlüsselte oder kryptografisch authentifizierte Verbindung. Nur für ein privates IPv4-Heimnetz mit SSDP und mDNS. Keine Gruppensteuerung und keine externen HDMI-Quellen.

## Prüfen und bauen

Die JVM-Prüfungen laufen mit JDK 21 unter Linux ohne Android-SDK. Sie prüfen die Java-Syntax und testen die Startregeln, einen simulierten Sonos-Lautsprecher sowie echte lokale HTTP-Verbindungen. Die geräteabhängigen Teile müssen separat gebaut und getestet werden.

```sh
sh tv/check/run.sh
sh gradlew :tv:assembleDebug :tv:lintDebug
```

Der Android-Build braucht JDK 21, SDK 37, Build-Tools 37.0.0 und Zugriff auf die Gradle-Repositories. Ausgabe unter `tv/build/outputs/apk/debug/tv-debug.apk`. Der CI-Workflow baut für die öffentliche [Testversion](https://github.com/kugelblytz/sunus-google-tv/releases) eine APK ohne Debug-Modus, prüft Paket und Signatur und erzeugt eine SHA-256-Prüfsumme. Nur ein mit [tv-preview] gekennzeichneter Commit auf feature/google-tv löst nach erfolgreichen Prüfungen eine Vorabveröffentlichung aus. Der Testschlüssel wird pro Lauf erzeugt und verworfen. Ein späterer Wechsel erfordert daher gegebenenfalls eine Deinstallation mit Verlust der App-Einstellungen. Bei Play-Protect-Warnungen abbrechen und Ursache prüfen.
