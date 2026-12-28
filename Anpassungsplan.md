# Sunus für Google TV und eine IKEA SYMFONISK-Lampe

**Anpassungsplan · 28. Dezember 2026 · Zielgerät PEAQ PGB 4000, Android TV 14**

Im Alltag soll die normale ARD-Mediathek auf der Box laufen. Das Bild bleibt auf dem Fernseher, der Ton kommt aus einer einzelnen SYMFONISK-Lampe. Die Fernbedienung genügt. Die Lampe bleibt am Strom und ist bereits im Sonos-System eingerichtet. Das genaue Lampenmodell, die Firmware, die installierte ARD-Version und die Ursache des bisherigen Installationsfehlers sind offen.

**Stand** — Der Branch `plan/google-tv` enthält den Plan und ein Testprotokoll. Die Android-App ist im Ausgangszustand. Es gibt noch keine angepasste APK und keine Messung auf dem Zielgerät.

## Entscheidung vor dem Umbau

Als Erstes einen kleinen Testbuild für den Android-Standardmodus erstellen. Drei Fragen entscheiden, ob sich der weitere Umbau lohnt.

1. Lässt sich eine eigene, signierte APK auf der PGB 4000 installieren und mit der Fernbedienung öffnen?
2. Gibt die normale ARD-App bei Abrufvideos und im Livestream verwertbaren Ton an Androids Wiedergabeaufnahme frei?
3. Bleiben Sprache und Bild mit der echten Lampe synchron genug, auch wenn man pausiert oder spult?

**Vorgeschlagene Zielwerte** — Höchstens 100 ms absoluter Bild-Ton-Versatz im Median, höchstens 150 ms bei jeder der fünf Messungen, keine hörbaren Aussetzer in 30 Minuten und kein Echo vom Fernseher. Diese Werte dienen der Entscheidung und sind noch nicht erreicht oder gemessen. Bei einem negativen Ergebnis zuerst die Ursache dokumentieren. Eine hübschere Oberfläche allein würde das Problem nicht lösen.

## Ausgangspunkt im Repository

[Upstream am 27.12.2026](https://github.com/tomkainz/sunus/tree/012b04e0315eb25bcce9865f0491eb1678727b67) · `main` · 012b04e0315eb25bcce9865f0491eb1678727b67. Gegenüber dem Release v2.1-beta hat sich nur die README geändert. Die Quellen der App liegen unter `app/src/main/java/de/tomkainz/sonoslive/`.

| Vorhandene Funktion | Konsequenz für den Fork |
| --- | --- |
| Das Manifest enthält TV-Banner und LEANBACK_LAUNCHER. Ein Touchscreen ist optional. | Den Start auf der Box und die tatsächliche Fokusführung prüfen. |
| AppState speichert IP und UDN des gewählten Lautsprechers. Sonos und NetWatch unterstützen Suche und Netzwechsel. | Vor Wiederverbindung die Gerätekennung UDN prüfen. Eine geänderte IP darf keinen anderen Lautsprecher auswählen. |
| CaptureEngine unterstützt im Standardmodus die Auswahl einer App per UID. Scheitert die Auflösung, erfasst die bisherige Logik alle freigegebenen Apps. | Bei nicht gefundener ARD-App anhalten und Auswahl anbieten. |
| Der Zusatzpuffer steht in AppState auf 1.000 ms. Die vorhandenen Optionen sind 0, 1.000 und 2.500 ms. | Für TV mit 0 ms Zusatzpuffer und 0 ms Zusatzverzögerung beginnen. Die Lampe puffert weiterhin selbst. |
| Der Android-Standardmodus braucht Zustimmung. Der erweiterte Modus nutzt ADB. | Im TV-Build ausschließlich Standardmodus anbieten. Kein automatischer Zugriff auf geschützte Systemeinstellungen. |

## Phase 1 · Installation und sicherer Testbuild

- [ ] **TV-Variante abgrenzen.** In `app/build.gradle.kts` eine eigene Anwendungs-ID vorsehen, z. B. `de.tomkainz.sonoslive.tvfork`, und den Anzeigenamen „Sunus TV“ vergeben. Namespace für die erste Iteration beibehalten. So sind Paket- und Signaturkonflikte mit Sunus vermeidbar. Lizenzhinweise der übernommenen Dateien beibehalten.
- [ ] **Den Standardmodus fest einstellen.** In AppState, MainActivity, CaptureEngine und LiveService den ADB-Pfad entfernen. ADB-Client, Shell-Helfer, PairingService, zugehörige Bibliotheken, WRITE_SECURE_SETTINGS und externe Automatisierung aus der TV-Variante ausschließen. Alle Aufrufer und Tests mit anpassen. Im fertigen Manifest und im APK-Inhalt prüfen.
- [ ] **Mit minimalen Rechten starten.** Aufnahme der Wiedergabe über AudioPlaybackCapture und MediaProjection, sichtbarer Vordergrunddienst mit Stopp-Aktion. Keine Mikrofon-Durchsagen, Raumvermessung, Musikbibliothek, Liedtextabfragen, Benachrichtigungszugriffe oder Party-Webseite im TV-Build. RECORD_AUDIO ist für die Wiedergabeaufnahme erforderlich.
- [ ] **Installationsfehler getrennt prüfen.** JDK 21, SDK-Plattform 37 und den eingecheckten Gradle-Wrapper verwenden. Zuerst den unveränderten Build als Referenz kompilieren. Danach die TV-Variante testen, Lint ausführen und eine signierte Einzel-APK erzeugen. Signatur und Paket mit apksigner und apkanalyzer kontrollieren. Schlüssel außerhalb des Repositorys halten. Installationsmeldung auf der PEAQ wörtlich erfassen. Bei einer Sperre durch Play Protect abbrechen und die Ursache klären.

**Abnahme** — App ist in der TV-App-Liste sichtbar. Start, Auswahl, Freigabe und Stopp funktionieren mit dem Steuerkreuz. Eine abgelehnte Freigabe lässt keinen Audiostream zurück.

## Phase 2 · Echte ARD-App und Lampe testen

- [ ] **Ausgabe einzeln prüfen.** Box und Lampe ins gleiche vertrauenswürdige Heimnetz bringen. Lampe über SSDP finden, gespeicherte UDN prüfen und einen kurzen lokalen Testton bei niedriger Lautstärke senden. Bei fehlender Erkennung Sonos-UPnP und Netztrennung prüfen. Eine manuelle Adresse nur nach Geräteprüfung akzeptieren.
- [ ] **Aufnahme einzeln prüfen.** Einen eigenen Testclip mit gleichzeitigem Blitz und Klick über einen Player abspielen, der die Aufnahme erlaubt. Drei Zustände getrennt anzeigen — Android-Freigabe, ankommender Audiopegel, Empfang durch die Lampe. Keine Rohaufnahmen speichern. Bei Stille erst eine Passage mit hörbarer Sprache und anschließend den Kontrollclip testen.
- [ ] **ARD testen.** In der App-Auswahl die tatsächlich installierte ARD-Mediathek identifizieren. Eine Nachrichtensendung auf Abruf, ein zweites Video und Das Erste live prüfen. Jeweils lokal hörbaren Ton, Aufnahmepegel, Lautsprecherwiedergabe und eventuelles Echo dokumentieren. Nur den Fernseher stummschalten und prüfen, ob der Stream hörbar bleibt. Auf HDMI-CEC achten, da die Stummschaltung auch die Box betreffen kann.
- [ ] **Fehler einordnen.** Wenn der Kontrollclip funktioniert, ARD aber stumm bleibt, App-Auswahl, Wiedergabeart und testweise Stereo/PCM prüfen. Bleibt es dabei, die betroffenen Inhalte als nicht unterstützt markieren. Keine Aufnahmebeschränkungen umgehen. Kodi mit ARD-Add-on nur als gesonderten, optionalen Versuch behandeln.

**Abnahme** — Die bereits vorhandene ARD-App liefert für die getesteten Inhalte Ton an genau die gewählte Lampe, während Sunus im Hintergrund läuft. Ein erfolgreicher Testton allein reicht nicht aus.

## Phase 3 · Bild und Ton messen

1. **Referenzclip** — Fünf gleichzeitig erzeugte Licht- und Tonimpulse in bekanntem Abstand abspielen. Bildschirm und Lampe in einer gemeinsamen Videoaufnahme mit Ton festhalten, möglichst mit 60 Bildern pro Sekunde. Nur einen selbst erstellten Testclip aufnehmen. Zuerst über den TV-Lautsprecher messen, dann an derselben Position über die Lampe.
2. **Auswertung** — Für jeden Impuls Zeit des Klicks minus Zeit des Blitzes in Millisekunden notieren. Positive Werte bedeuten verspäteten Ton. Den absoluten Versatz der Lampe und die Differenz zur TV-Referenz getrennt erfassen. Dieselbe Prüfung nach Pause und Spulen wiederholen. In ARD zusätzlich die Lippenbewegung bei Interviews beurteilen.
3. **Feinabstimmung** — In AppState und LiveStreamServer bei 0 ms beginnen. Bei Aussetzern eine kleine Pufferstufe erproben und erneut messen. Erst bei vertretbarem Versatz die volle 30-Minuten-Probe ausführen. Die Anzeige des internen Puffers ist keine Messung der tatsächlichen Wiedergabe.
4. **Entscheidung** — Bleibt die Lampe merklich hinter dem Bild, lässt sich die normale ARD-App durch diesen Audioweg allein nicht synchronisieren. Sunus hat keinen Zugriff auf die Bildausgabe der ARD-App. Ein größerer Audiopuffer verschlimmert verspäteten Ton. In diesem Fall den Ausbau für diesen Zweck stoppen und die gemessene Grenze festhalten.

## Phase 4 · Fernbedienung und Wiederverbinden

| Situation | Erwartetes Verhalten |
| --- | --- |
| Erststart | Lampenname wählen, Tonübertragung starten, Android-Freigabe bestätigen, ARD öffnen. |
| Späterer Start | Gespeicherte Lampe anhand der UDN finden, Fokus auf „Verbinden“. Nach neuer Freigabe auf Wunsch direkt die ARD-App öffnen. |
| Standby und Aufwachen | Bestehende Sitzung weiterverwenden, falls sie noch gültig ist. Sonst neue Freigabe anfordern. Nach einem Neustart keine stille Aufnahme. |
| WLAN-Ausfall oder neue IP | NetWatch löst erneute Suche aus. Nur während gültiger Sitzung dieselbe Lampe erneut verbinden. Nach begrenzten Versuchen eine klare Meldung zeigen. |
| Stopp, entzogenes Recht oder andere Sonos-Quelle | Aufnahme, Netzwerk und Benachrichtigung beenden. Andere Wiedergabe respektieren, Lautstärke nicht eigenmächtig erhöhen. |

**Bedienung** — In MainActivity und dem TV-Bildschirm eindeutige Fokusrahmen, Start/Stopp, Lautstärke, Lampenauswahl und ARD-Start mit Steuerkreuz und OK anbieten. Zurück und Home getrennt prüfen. Kein Touch, keine Maus und keine zusätzlichen Automatisierungs-Apps voraussetzen.

**Netzwerk** — Sonos empfängt den Audiostream per unverschlüsseltem HTTP. Nur im vertrauenswürdigen Heimnetz einsetzen. LiveService und LiveStreamServer so ändern, dass vor Start des Servers ausschließlich der bestätigte Empfänger zugelassen ist. Bei unbekannter Adresse geschlossen bleiben. Manuelle Server-Umleitung, öffentliche Diagnoseausgaben und externe Anfragen entfernen. Weder Ton noch Zugangsdaten protokollieren.

## Phase 5 · Freigabe und Rückweg

- [ ] Bestehende Sonos-, Netzwerk- und Streamtests übernehmen. Tests für die abgelehnte Aufnahmefreigabe, fehlende ARD-App, falsche UDN, IP-Wechsel und abgebrochenen Wiederverbindungsversuch ergänzen.
- [ ] Referenzbuild unter Linux mit `sh gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` prüfen. Bei Einführung einer TV-Variante die Tasknamen entsprechend anpassen. Test- und Release-Schlüssel trennen.
- [ ] Nur bei bestandenem Gerätetest eine private, versionierte APK samt SHA-256-Prüfsumme, Signaturfingerabdruck und Testergebnissen bereitstellen. Keine Schlüssel oder persönlichen Protokolle veröffentlichen.
- [ ] Rückweg testen — Übertragung stoppen, TV-App deinstallieren, ursprünglichen TV-Ton wieder einschalten. Keine Änderungen an der Lampe oder an Debugging-Einstellungen erforderlich.

## Testprotokoll für die PGB 4000

Alle Zeilen sind offen. Keine personenbezogenen Daten, IP-Adressen oder Aufnahmen in öffentliche Tickets kopieren.

| Prüfpunkt | Einzutragendes Ergebnis |
| --- | --- |
| Gerätestand | Android-Build, ARD-Version, Lampenmodell, Sonos-Version, WLAN/LAN |
| Installation | APK-Version, Signaturprüfung, Ergebnis oder genaue Meldung |
| Kontrollclip | TV und Lampe je fünf Werte in ms, Median und Maximalbetrag |
| ARD-Abruf und Live | Je Inhalt Audiopegel, Ausgabe, Lippenbewegung, Echo |
| Stabilität | 30 Minuten, Aussetzer, Pause, Spulen, erneuter Start |
| Wiederverbinden | 3 Standby-Zyklen, 1 Neustart, 1 Netzunterbrechung |
| Sicherheit | Freigabe abgelehnt und widerrufen, Stopp, falsche Lampe, Fremdzugriff verweigert |
| Entscheidung | Geeignet / eingeschränkt / ungeeignet, mit Messwerten und Begründung |

## Quellen für die Umsetzung

- [Sunus – Hinweise zu Latenz, Build und Tests](https://github.com/tomkainz/sunus/blob/012b04e0315eb25bcce9865f0491eb1678727b67/README.md#latency)
- [Android – Wiedergabeaufnahme und Freigabe durch die Quell-App](https://developer.android.com/media/platform/av-capture)
- [Android 14 – Zustimmung pro Sitzung](https://developer.android.com/about/versions/14/behavior-changes-14#media-projection)
- [ARD – Mediathek für Android TV](https://hilfe.ard.de/artikel/ard-mediathek-mit-android-tv/)
- [PEAQ PGB 4000 – Gerätespezifikation](https://www.mediamarkt.de/de/product/_peaq-pgb-4000-google-tv-streaming-box-3032526.html)
