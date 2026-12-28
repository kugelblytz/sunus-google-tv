# Sunus für Google TV und eine IKEA SYMFONISK-Lampe

**Anpassungsplan · 28. Dezember 2026 · Zielgerät PEAQ PGB 4000, Android TV 14**

Die Original-Apps von ARD, ZDF und ARTE laufen direkt auf der PEAQ-Box. Das Bild bleibt auf dem Fernseher, der Ton soll aus einer einzelnen IKEA SYMFONISK-Lampe kommen. Beim Wechsel der Mediathek soll die Verbindung zur Lampe bestehen bleiben. Weitere installierte TV-Apps lassen sich über die Fernbedienung auswählen. Lampenmodell, Firmware, App-Versionen und Ursache des bisherigen Installationsfehlers sind noch offen.

**Stand** — Der Branch `plan/google-tv` enthält den Plan und ein Testprotokoll. Die Android-App ist im Ausgangszustand. Es gibt noch keine angepasste APK und keine Messung auf dem Zielgerät.

## Entscheidung vor dem Umbau

Ein erster Testbuild soll die lokale ADB-Verbindung auf der Box und den Standardmodus getrennt erproben. Drei Fragen entscheiden über den weiteren Umbau.

1. Lässt sich die signierte APK installieren und gelingt die lokale ADB-Kopplung allein mit der Fernbedienung, ohne PC oder Smartphone?
2. Welche Original-Apps liefern bei Abrufvideos und im Livestream verwertbaren Ton? Ergebnisse für jeden Modus und Inhalt getrennt dokumentieren.
3. Bleiben Sprache und Bild mit der echten Lampe synchron genug, auch wenn man pausiert oder spult?

**Vorgeschlagene Zielwerte** — Höchstens 100 ms absoluter Bild-Ton-Versatz im Median, höchstens 150 ms bei jeder der fünf Messungen, keine hörbaren Aussetzer in 30 Minuten und kein Echo vom Fernseher. Diese Werte dienen der Entscheidung und sind noch nicht erreicht oder gemessen. Bei einem negativen Ergebnis zuerst die Ursache dokumentieren. Eine hübschere Oberfläche allein würde das Problem nicht lösen.

## Ausgangspunkt im Repository

[Upstream am 27.12.2026](https://github.com/tomkainz/sunus/tree/012b04e0315eb25bcce9865f0491eb1678727b67) · `main` · 012b04e0315eb25bcce9865f0491eb1678727b67. Gegenüber dem Release v2.1-beta hat sich nur die README geändert. Die Quellen der App liegen unter `app/src/main/java/de/tomkainz/sonoslive/`.

| Vorhandene Funktion | Konsequenz für den Fork |
| --- | --- |
| Das Manifest enthält TV-Banner und LEANBACK_LAUNCHER. Ein Touchscreen ist optional. | Den Start auf der Box und die tatsächliche Fokusführung prüfen. |
| AppState speichert IP und UDN des gewählten Lautsprechers. Sonos und NetWatch unterstützen Suche und Netzwechsel. | Vor Wiederverbindung die Gerätekennung UDN prüfen. Eine geänderte IP darf keinen anderen Lautsprecher auswählen. |
| CaptureEngine unterstützt im Standardmodus die Auswahl einer App per UID. Scheitert die Auflösung, erfasst die bisherige Logik alle freigegebenen Apps. | Auswahl auf mehrere Apps erweitern. Ohne gültige Auswahl stoppen. |
| Der Zusatzpuffer steht in AppState auf 1.000 ms. Die vorhandenen Optionen sind 0, 1.000 und 2.500 ms. | Für TV mit 0 ms Zusatzpuffer und 0 ms Zusatzverzögerung beginnen. Die Lampe puffert weiterhin selbst. |
| Sunus enthält einen lokalen ADB-Client. Der bestehende Kopplungsdialog nutzt eine Benachrichtigung zur Codeeingabe. | ADB optional beibehalten, TV-Bedienung auf der Box prüfen und den Standardmodus als Rückfalloption erhalten. |

## Phase 1 · Installation und sicherer Testbuild

- [ ] **TV-Variante abgrenzen.** In `app/build.gradle.kts` eine eigene Anwendungs-ID vorsehen, z. B. `de.tomkainz.sonoslive.tvfork`, und den Anzeigenamen „Sunus TV“ vergeben. Namespace für die erste Iteration beibehalten. So sind Paket- und Signaturkonflikte mit Sunus vermeidbar. Lizenzhinweise der übernommenen Dateien beibehalten.
- [ ] **Lokales ADB beibehalten.** Den vorhandenen Client in der TV-APK nutzen. Ausschließlich die eigene Box als Ziel zulassen. Die Kopplung muss der Nutzer bewusst starten und bestätigen. Den aktiven Modus anzeigen. Keine weitergeleiteten Debugging-Ports, keine beliebigen Shell-Befehle aus externen Intents, keine Kopplungscodes in Logs.
- [ ] **TV-Kopplung zuerst prüfen.** Unter den Entwickleroptionen der PGB 4000 die Verfügbarkeit von drahtlosem Debugging feststellen. Prüfen, ob sich der Code mit dem Steuerkreuz eingeben lässt, solange der Android-Dialog offen ist. Der Smartphone-Ablauf mit einer Benachrichtigung ist auf Google TV ungeprüft. Scheitert die Kopplung, den Grund anzeigen und den Standardmodus anbieten.
- [ ] **Berechtigungen begrenzen.** Die automatischen Änderungen aus `AdbManager.grantSelf()` und dessen Aufrufern entfernen. Keine dauerhafte Aufnahmefreigabe, keine Änderungen der globalen ADB-Ablaufzeit, kein automatisches Einschalten von WLAN-Debugging, kein WRITE_SECURE_SETTINGS. Nach Widerruf Sitzung beenden. Im TV-Menü „Verbindung trennen“ anbieten und erklären, wie die Autorisierung in Android widerrufen wird.
- [ ] **Standardmodus erhalten.** Aufnahme der Wiedergabe über AudioPlaybackCapture und MediaProjection, sichtbarer Vordergrunddienst mit Stopp-Aktion. Keine Mikrofon-Durchsagen, Raumvermessung, Musikbibliothek, Liedtextabfragen, Benachrichtigungszugriffe oder Party-Webseite im TV-Build. RECORD_AUDIO ist für die Wiedergabeaufnahme erforderlich.
- [ ] **Installationsfehler getrennt prüfen.** JDK 21, SDK-Plattform 37 und den eingecheckten Gradle-Wrapper verwenden. Zuerst den unveränderten Build als Referenz kompilieren. Danach die TV-Variante testen, Lint ausführen und eine signierte Einzel-APK erzeugen. Signatur und Paket mit apksigner und apkanalyzer kontrollieren. Schlüssel außerhalb des Repositorys halten. Installationsmeldung auf der PEAQ wörtlich erfassen. Bei einer Sperre durch Play Protect abbrechen und die Ursache klären.

**Abnahme** — App ist in der TV-App-Liste sichtbar. Start, Auswahl, Freigabe und Stopp funktionieren mit dem Steuerkreuz. Eine abgelehnte Freigabe lässt keinen Audiostream zurück.

## Phase 2 · Original-Apps und SYMFONISK testen

- [ ] **Ausgabe einzeln prüfen.** Box und Lampe ins gleiche vertrauenswürdige Heimnetz bringen. Lampe über SSDP finden, gespeicherte UDN prüfen und einen kurzen lokalen Testton bei niedriger Lautstärke senden. Bei fehlender Erkennung Sonos-UPnP und Netztrennung prüfen. Eine manuelle Adresse nur nach Geräteprüfung akzeptieren.
- [ ] **Aufnahme einzeln prüfen.** Einen eigenen Testclip mit gleichzeitigem Blitz und Klick über einen Player abspielen, der die Aufnahme erlaubt. Drei Zustände getrennt anzeigen — Android-Freigabe, ankommender Audiopegel, Empfang durch die Lampe. Keine Rohaufnahmen speichern. Bei Stille erst eine Passage mit hörbarer Sprache und anschließend den Kontrollclip testen.
- [ ] **Apps auswählen.** Installierte TV-Apps über LEANBACK_LAUNCHER ermitteln und anhand von Name und Symbol bestätigen lassen. Die Paketnamen der tatsächlich installierten TV-Versionen lokal speichern und bei jedem Start erneut auflösen. Keine feste Bindung an Smartphone-Pakete. Zusätzliche Apps ohne neuen Build erlauben.
- [ ] **Audioquellen verständlich anzeigen.** Im Standardmodus die ausgewählten App-UIDs mit `addMatchingUid` filtern. Bei leerer oder veralteter Auswahl zur App-Auswahl zurückkehren. Beim lokalen ADB-Modus getrennt prüfen, ob eine Eingrenzung möglich ist. Falls nur der gesamte Medienton übertragen wird, diesen Umfang vor dem Start ausdrücklich anzeigen und bestätigen lassen. Eine Liste von Startverknüpfungen darf keine Beschränkung der Aufnahme suggerieren.
- [ ] **App-Wechsel prüfen.** ARD → ZDF → ARTE → ARD mit der Fernbedienung durchspielen. Die Lampe bleibt ausgewählt. Alte Tonreste, gleichzeitige Wiedergabe, Echo und neue Freigabedialoge dokumentieren. Eine weitere, nicht ausgewählte App als Gegenprobe verwenden. Stummschalten des Fernsehers getrennt testen, da HDMI-CEC auch die Box beeinflussen kann.
- [ ] **Fehler einordnen.** Wenn der Kontrollclip funktioniert, ein bestimmter Inhalt aber stumm bleibt, App-Auswahl, Berechtigung und testweise Stereo/PCM prüfen. Bleibt es dabei, nur den betroffenen Fall als nicht unterstützt markieren. Kein stiller Wechsel in einen Modus mit mehr Rechten. Inhaltsschutz und Aufnahmebeschränkungen respektieren.

**Abnahme je App** — Jeweils zwei Abrufvideos und einen verfügbaren Livestream in der Original-App prüfen. Bei ARTE zusätzlich einen Wechsel der Tonspur testen, wenn vorhanden. Ein erfolgreicher Test bei einer App erlaubt keine Aussage über die anderen.

| Original-App | Abrufvideo 1 | Abrufvideo 2 | Live | Lokales ADB | Standardmodus |
| --- | --- | --- | --- | --- | --- |
| ARD Mediathek | Tagesschau | Doku | Das Erste | offen | offen |
| ZDF | heute | Terra X | ZDF | offen | offen |
| ARTE | Doku | Konzert oder Film | ARTE | offen | offen |
| Weitere TV-App | frei wählen | frei wählen | falls vorhanden | offen | offen |

Je Versuch App-Version, Inhalt, Audiopegel, Empfang, Versatz und Aussetzer erfassen. Nicht angebotene Livestreams als „nicht verfügbar“ kennzeichnen.

## Phase 3 · Bild und Ton messen

1. **Referenzclip** — Fünf gleichzeitig erzeugte Licht- und Tonimpulse in bekanntem Abstand abspielen. Bildschirm und Lampe in einer gemeinsamen Videoaufnahme mit Ton festhalten, möglichst mit 60 Bildern pro Sekunde. Nur einen selbst erstellten Testclip aufnehmen. Zuerst über den TV-Lautsprecher messen, dann an derselben Position über die Lampe.
2. **Auswertung** — Für jeden Impuls Zeit des Klicks minus Zeit des Blitzes in Millisekunden notieren. Positive Werte bedeuten verspäteten Ton. Den absoluten Versatz der Lampe und die Differenz zur TV-Referenz getrennt erfassen. Dieselbe Prüfung nach Pause und Spulen wiederholen. In jeder Original-App zusätzlich die Lippenbewegung bei Interviews beurteilen.
3. **Feinabstimmung** — In AppState und LiveStreamServer bei 0 ms beginnen. Bei Aussetzern eine kleine Pufferstufe erproben und erneut messen. Erst bei vertretbarem Versatz die volle 30-Minuten-Probe ausführen. Die Anzeige des internen Puffers ist keine Messung der tatsächlichen Wiedergabe.
4. **Entscheidung** — Bleibt die Lampe merklich hinter dem Bild, lässt sich das Bild der Original-Apps durch diesen Audioweg allein nicht synchronisieren. Sunus hat keinen Zugriff auf die Bildausgabe der anderen Apps. Ein größerer Audiopuffer verschlimmert verspäteten Ton. In diesem Fall den Ausbau für diesen Zweck stoppen und die gemessene Grenze festhalten.

## Phase 4 · Fernbedienung und Wiederverbinden

| Situation | Erwartetes Verhalten |
| --- | --- |
| Erststart | Lampe auswählen, lokalen ADB-Modus oder Standardmodus wählen, erforderliche Freigaben bestätigen und die gewünschte Mediathek öffnen. |
| Späterer Start | Gespeicherte Lampe anhand der UDN finden. Status der Kopplung und der Sitzung getrennt prüfen. Nach Bestätigung die zuletzt benutzte App öffnen. |
| Standby und Neustart | Gültige Sitzung nach dem Aufwachen wieder aufnehmen, sofern zuvor gewünscht. Nach Kaltstart die Lampe erneut finden und bei Bedarf eine Freigabe anfordern. Automatischen Verbindungsaufbau separat testen. Eine bestehende ADB-Kopplung garantiert keinen automatischen Tonstart. |
| WLAN-Ausfall oder neue IP | NetWatch löst erneute Suche aus. Nur während gültiger Sitzung dieselbe Lampe erneut verbinden. Nach begrenzten Versuchen eine klare Meldung zeigen. |
| Stopp, entzogenes Recht oder andere Sonos-Quelle | Aufnahme, Netzwerk und Benachrichtigung beenden. Andere Wiedergabe respektieren, Lautstärke nicht eigenmächtig erhöhen. |

**Bedienung** — In MainActivity und dem TV-Bildschirm eindeutige Fokusrahmen, Start/Stopp, Lautstärke, Lampenauswahl und App-Auswahl mit Steuerkreuz und OK anbieten. Zurück und Home getrennt prüfen. Kein Touch, keine Maus und keine zusätzlichen Automatisierungs-Apps voraussetzen.

**Netzwerk** — Sonos empfängt den Audiostream per unverschlüsseltem HTTP. Nur im vertrauenswürdigen Heimnetz einsetzen. LiveService und LiveStreamServer so ändern, dass vor Start des Servers ausschließlich der bestätigte Empfänger zugelassen ist. Bei unbekannter Adresse geschlossen bleiben. Manuelle Server-Umleitung, öffentliche Diagnoseausgaben und externe Anfragen entfernen. Weder Ton noch Zugangsdaten protokollieren.

## Phase 5 · Freigabe und Rückweg

- [ ] Bestehende Sonos-, Netzwerk- und Streamtests übernehmen. Tests für die abgelehnte Aufnahmefreigabe, fehlende TV-App, widerrufene ADB-Kopplung, Quellenwechsel, falsche UDN, IP-Wechsel und abgebrochenen Wiederverbindungsversuch ergänzen.
- [ ] Referenzbuild unter Linux mit `sh gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` prüfen. Bei Einführung einer TV-Variante die Tasknamen entsprechend anpassen. Test- und Release-Schlüssel trennen.
- [ ] Nur bei bestandenem Gerätetest eine private, versionierte APK samt SHA-256-Prüfsumme, Signaturfingerabdruck und Testergebnissen bereitstellen. Keine Schlüssel oder persönlichen Protokolle veröffentlichen.
- [ ] Rückweg testen — Übertragung stoppen, lokale Kopplung aufheben, bei Bedarf drahtloses Debugging deaktivieren, TV-App deinstallieren und ursprünglichen TV-Ton wieder einschalten. Die Lampe bleibt im Sonos-System.

## Testprotokoll für die PGB 4000

Alle Zeilen sind offen. Keine personenbezogenen Daten, IP-Adressen oder Aufnahmen in öffentliche Tickets kopieren.

| Prüfpunkt | Einzutragendes Ergebnis |
| --- | --- |
| Gerätestand | Android-Build, Versionen aller getesteten Apps, Lampenmodell, Sonos-Version, WLAN/LAN |
| Installation | APK-Version, Signaturprüfung, Ergebnis oder genaue Meldung |
| Kontrollclip | TV und Lampe je fünf Werte in ms, Median und Maximalbetrag |
| Mediatheken und Live-TV | Matrix aus Phase 2 pro Modus ausfüllen, App-Wechsel und Echo erfassen |
| Stabilität | 30 Minuten, Aussetzer, Pause, Spulen, erneuter Start |
| Wiederverbinden | 3 Standby-Zyklen, 1 Neustart, 1 Netzunterbrechung |
| Sicherheit | Freigabe abgelehnt und widerrufen, Kopplung abgebrochen, Stopp, falsche Lampe, Fremdzugriff verweigert, keine globalen Berechtigungsänderungen |
| Entscheidung | Geeignet / eingeschränkt / ungeeignet, mit Messwerten und Begründung |

## Quellen für die Umsetzung

- [Sunus – Hinweise zu Latenz, Build und Tests](https://github.com/tomkainz/sunus/blob/012b04e0315eb25bcce9865f0491eb1678727b67/README.md#latency)
- [Android – Wiedergabeaufnahme und Freigabe durch die Quell-App](https://developer.android.com/media/platform/av-capture)
- [Android 14 – Zustimmung pro Sitzung](https://developer.android.com/about/versions/14/behavior-changes-14#media-projection)
- [ARD – Mediathek für Android TV](https://hilfe.ard.de/artikel/ard-mediathek-mit-android-tv/)
- [PEAQ PGB 4000 – Gerätespezifikation](https://www.mediamarkt.de/de/product/_peaq-pgb-4000-google-tv-streaming-box-3032526.html)
- [Android – drahtloses Debugging auf TV-Geräten](https://developer.android.com/tools/adb)
- [Android – Filter für die Wiedergabeaufnahme](https://developer.android.com/reference/android/media/AudioPlaybackCaptureConfiguration.Builder)
- [ZDF – Streaming und Live-TV](https://play.google.com/store/apps/details?id=com.zdf.android.mediathek)
- [ARTE Mediathek](https://play.google.com/store/apps/details?id=tv.arte.plus7)
