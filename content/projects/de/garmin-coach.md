---
title: Garmin Coach
slug: garmin-coach
date: 2026-10-29
status: aktiv
summary: Ein selbst gehostetes Trainings-Dashboard für Garmin-Daten, bei dem Claude Trainingspläne vorschlägt, die ich annehme oder ablehne.
tags: clojure, clojurescript, claude api, sportwissenschaft, karten
cover_image: /static/img/projects/garmin-claude-coach/today.png
links: Quellcode | https://github.com/eliashauksson/garmin-claude-coach, Neueste Version | https://github.com/eliashauksson/garmin-claude-coach/releases/latest
---

Garmin Coach macht aus den Daten meiner Uhr ein Trainings-Dashboard mit Claude als Coach. Dazu gehören Kennzahlen wie bei TrainingPeaks, ein Saisonplan bis zum Wettkampftag und eine 3D-Karte aller Orte, an denen ich war. Die App läuft auf dem eigenen Computer oder einem kleinen Server, lässt sich unter Windows und Linux mit einer Zeile installieren und ist unter der MIT-Lizenz quelloffen. Die Screenshots zeigen die englische Oberfläche.

## Warum ich das gebaut habe

Ich verbringe einen grossen Teil meiner Freizeit in den Bergen, beim Trailrunning und auf dem Velo, und wollte mehr aus meinen Trainingsdaten herausholen: die Analysen, die man von TrainingPeaks kennt, und einen Plan, der sich daran anpasst, wie es wirklich läuft – ohne ein weiteres Abo. Ausserdem sollten meine Gesundheits- und GPS-Daten auf meiner eigenen Festplatte bleiben. An Claude gehen nur die Zusammenfassungen, die der Coach braucht.

## Ein Coach, der zuerst fragt

Claude entwirft die ganze Saison, vom Grundlagentraining über das Tapering bis zur Wettkampfwoche, und plant die nächsten zwei Wochen im Detail. Wenn ich schlecht schlafe, eine Einheit auslasse oder melde, dass ich krank bin, zeigt die App an, dass der Plan angepasst werden sollte, und Claude kann einen neuen vorschlagen. Nichts ändert sich, bevor ich zustimme. Ein fertiges Training lässt sich mit einem Klick an die Uhr senden.

![Saisonplan mit wöchentlicher Trainingsbelastung bis zur Wettkampfwoche](/static/img/projects/garmin-claude-coach/plan-season.png "Der Saisonplan: wöchentliche Belastungsziele über 23 Wochen, mit regelmässigen Entlastungswochen und Tapering vor dem Wettkampf.")

![Eine geplante Trainingswoche mit Läufen, Krafttraining und einer Wanderung](/static/img/projects/garmin-claude-coach/plan-week.png "Eine Woche im Detail: für jede Einheit eine Dauer, für die Läufe zusätzlich Distanz und Pulsvorgaben.")

## Trainingskennzahlen

Jeden Morgen zeigt eine Seite Trainingsbereitschaft, Schlaf, Herzfrequenzvariabilität, Ruhepuls und Body Battery und fasst alles in einer Zeile Empfehlung zusammen. Liefert Garmin keinen Bereitschaftswert, berechnet ihn die App aus den Rohdaten neu, mit sechs Faktoren, die an meine bisherigen Garmin-Werte angepasst sind. Für längere Zeiträume berechnet sie Fitness, Ermüdung und Form, die Belastung jeder Aktivität und eine Leistungskurve fürs Velo.

![Verlauf von Fitness, Ermüdung und Form über 180 Tage](/static/img/projects/garmin-claude-coach/trends.png "Fitness (CTL), Ermüdung (ATL) und Form (TSB) der letzten 180 Tage.")

## Karten und Gipfel

Alle GPS-Aktivitäten fliessen in eine Heatmap auf 3D-Gelände ein. Zudem vergleicht die App die Strecken mit 11,9 Millionen Gipfeln weltweit, die jeweils eine Schartenhöhe von mindestens 30 m haben. Wer nah genug an einem Gipfel vorbeikommt, hat ihn gesammelt.

![3D-Satellitenansicht der Berner Alpen mit Strecken und Gipfelmarkierungen](/static/img/projects/garmin-claude-coach/map-3d.jpg "Strecken auf 3D-Gelände. Gesammelte Gipfel sind rot, die übrigen grau.")

![Übersicht der gesammelten Gipfel mit Summen und höchstem Gipfel](/static/img/projects/garmin-claude-coach/peaks.png "Statistik der gesammelten Gipfel. Die Strecke muss höchstens 75 m am Gipfel vorbeiführen.")

## Technische Entscheidungen

- **Claude schlägt vor, der Code prüft.** Jede geplante Woche wird mit schriftlich festgehaltenen Trainingsgrundsätzen verglichen, etwa zu Erholung, Intensitätsverteilung und dem Abstand zwischen harten Einheiten. Probleme erscheinen als Warnung neben dem Plan, die Entscheidung bleibt bei der Person, die trainiert.
- **Local first.** Die Daten liegen in einer lokalen SQLite-Datenbank, die in jeder Zeile die ursprünglichen Quelldaten behält. Beim Synchronisieren wird nur gelesen. Die App schreibt nur dann zu Garmin oder COROS, wenn man ein Training an sein Gerät sendet.
- **Sichtbare Kosten.** Jede Anfrage an Claude wird mit Tokens und Kosten protokolliert. Hintergrundaufgaben können zum halben Preis über die Batches API laufen.
- **Lücken füllen.** Ein an Garmins eigene Werte angepasstes Belastungsmodell bewertet auch Aktivitäten, die Garmin nie gesehen hat, zum Beispiel Velofahrten mit einem COROS-Velocomputer.

## Verwendete Technik

Auf dem Server Clojure (Reitit, Ring, next.jdbc, Malli) und SQLite. Im Browser ClojureScript mit shadow-cljs und Replicant, dazu ECharts, Leaflet und MapLibre GL für Diagramme und Karten. Claude ist über das offizielle Java SDK angebunden, die Daten von Garmin und COROS kommen über MCP-Server und das Garmin FIT SDK.

Am 26. November 2026, vier Wochen nach dem ersten Commit, zählte das Repository 170 Commits und 46 Releases. Die App gibt es auf Englisch, Deutsch und Französisch.

## Was ich gelernt habe

Ein KI-Coach ist nur nützlich, wenn man ihm vertrauen kann. Darum ist das Sprachmodell nur ein Teil des Systems, umgeben von Prüfungen in gewöhnlichem Code und einem Menschen, der das letzte Wort hat. Die zweite Erkenntnis: Die Kennzahlen der Hersteller sind keine Zauberei. Mit genügend eigenen Daten lässt sich eine brauchbare Version davon nachbauen – und man versteht, was darin steckt.
