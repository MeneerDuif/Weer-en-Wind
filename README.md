# artyweather

> Voorheen "Weer en Wind". Het interne pakket-ID (`nl.weerenwind`) is bewust gelijk gebleven, zodat updates over oudere versies heen installeren.

Privacyvriendelijke weer-app voor Android, gebouwd op basis van het externe design document "Weer-app bouwen".
Geen account, geen advertenties, geen analytics, geen Google-diensten en geen locatie-toestemming.

## Installeren

1. Ga naar **Releases** (rechts op de repo-pagina) en download `artyweather.apk` van de nieuwste release.
2. Open het bestand op je telefoon en sta "installeren uit onbekende bron" toe als Android dat vraagt.
3. Elke push naar `main` bouwt automatisch een nieuwe release; die installeert over de vorige heen.

## Gekozen standaarden (vragenlijst niet ingevuld)

| Onderwerp | Keuze |
| --- | --- |
| Gebruik | Eén persoon, fiets, kijkt vóór vertrek; 24–48 uur vooruit |
| Plekken | Twee naast elkaar (A en B), maximaal 10 opgeslagen; zoeken op naam, wijk, buurt of postcode |
| Locatie | Alleen op verzoek: op de kaart op ◎ tikken vraagt (grove) locatie-toestemming, via Android zelf (geen Google Play-diensten); nooit op de achtergrond. Optioneel bewaren als plek |
| Landen | Nederland (PDOK) + buitenland (Open-Meteo-geocoder) |
| Thema | **AMOLED-zwart standaard**: #000000, tekst #E8E8E8, randen #1C1C1C, kleur alleen voor betekenis |
| Extra thema's | Systeem, Grafiet, Nachtblauw, Nachtrood, Hoog contrast, Licht, Retro weerkaart, **Nostromo** (geanimeerde groene-fosfor CRT: scanlines, rollende band, flikkering, gloeiende tekst, knipperende cursor, opstartreeks) |
| Eenheden | °C, wind in Beaufort (of km/u, m/s), neerslag in mm |
| Adviezen | Regenjas, warme jas, gladheid, harde wind, zonnebrand; drempels instelbaar |
| Week | 7 dagen per plek: min/max met temperatuurbalk, neerslag, kans, wind; dag 3+ gedimd (onzekerder); tik voor details |
| Motregen/miezer | Op Vandaag als het de komende 24 uur verwacht wordt: wanneer, hoe zwaar (miezer, motregen, dichte of ijzelende motregen) en wat het betekent op de fiets. Bron: weercode van het model (WMO 51–57; o.a. KNMI HARMONIE), omdat radar en regenmeter motregen vaak missen. Ook in de hoofdzin, het advies en als stipjes in de uurstrook |
| Regen | Per kwartier (3 uur), buienbalk 24 uur, "Hoe nat word ik?", beste vertrekmoment, droge vensters |
| Meldingen | Optioneel: regen op komst (radar, 10–90 min vooraf, niet 22–07 u) en KNMI code oranje/rood voor je provincie; controle elke 30 min via WorkManager |
| Widgets | Regenradar 4×1 (komende 2 uur bij plek A); 2×1 (twee plekken, of nu → over 3 uur) en 4×2 (plus 12-uurscurve, regen en waarschuwing); zelfde fonts en sfeer als de app |
| Verversen | Bij openen als data ouder is dan 30 minuten |
| Radar | Buienradar, per 5 min voor 2 uur (alleen plek A/B in NL/BE); gebruikt in zinnen, adviezen en "Hoe nat word ik?" |
| Offline | Laatste data blijft zichtbaar met leeftijd; na 3 uur "verouderd" en de verwachting voor nu i.p.v. oude meting; automatisch opnieuw zodra er weer netwerk is |
| Toegankelijkheid | Alle tekstkleuren ≥ 4,5:1 (WCAG AA) in alle 7 thema's, afgedwongen door een unit test; schermlezer-teksten voor iconen, grafieken en plekken; meeschalende kolommen; "animaties verwijderen" wordt gerespecteerd |
| Privacy | Open-Meteo, PDOK, Buienradar en MeteoAlarm; coördinaten afgerond op 3 decimalen; privacy-logboek van 7 dagen |
| Gebruik | Alleen voor jezelf (Open-Meteo gratis = niet-commercieel) |

### Kleuren AMOLED-zwart

| Rol | Hex |
| --- | --- |
| Achtergrond / kaart | `#000000` |
| Rand | `#1C1C1C` |
| Tekst | `#E8E8E8` |
| Gedempt | `#A6A6A6` |
| Zwak | `#7C7C7C` |
| Regen | `#5AB0FF` |
| Warm | `#FFB454` |
| Koud | `#8FB4FF` |
| Wind | `#5FD8C0` |
| Waarschuwing | `#FF6B6B` |
| Zon | `#FFD166` |

## Kaart

Eigen lichte kaartweergave (geen Google Maps, geen extra bibliotheek): knijpen om te zoomen (4–11), slepen, dubbeltikken. Ondergrond: standaardtegels van OpenStreetMap (geen sleutel nodig), voor donkere thema's omgekeerd via een kleurmatrix, sepia bij Retro, groen in Nostromo. Radar: RainViewer, afgelopen 2 uur per 20 min, afspelen of per beeld kiezen. Gratis RainViewer-tegels gaan tot zoom 7; daarboven worden ze opgeschaald. Tegels worden gecachet (kaart 30 dagen, radar 3 uur), max. 4 downloads tegelijk.

## Leesbaarheid

Body-tekst in [Figtree](https://github.com/erikdkennedy/figtree) (rustig, compact, gewone nul en tabelcijfers); de serif alleen nog voor grote temperaturen en titels. Geen cursief, geen kapitalen met ruime spatiëring (behalve in Nostromo). Vandaag toont per plek: icoon + temperatuur, één zin, één regel details, adviezen als korte labels.

## Vormgeving: "nachtelijk meetinstrument"

- **Typografie (eerdere versie, nu vereenvoudigd):** [Instrument Serif](https://github.com/Instrument/instrument-serif) voor grote temperaturen en de cursieve "stem" van de app ("Droog tot 15:00, daarna buien."), [IBM Plex Mono](https://github.com/IBM/plex) voor data, labels en tabellen. Beide meegeleverd (OFL, zie `fonts-licenses/`), dus geen Google Fonts-dienst.
- **Achtergrond:** puur zwart met een zwakke gloed linksboven in de kleur van het huidige weer bij plek A (blauw bij regen, amber bij warmte, koel blauw bij kou of 's nachts) en een fijn stippenraster als millimeterpapier.
- **Vorm:** geen kaartjes maar haarlijnen met een korte witte "tick", zoals een schaalverdeling; tabbalk met genummerde tabs (01–06) en een witte streep voor de actieve tab.
- **Iconen:** eigen lijn-iconen; wit voor de vorm, één accentkleur voor wat telt (zon, druppels, sneeuw, bliksem).
- **Beweging:** gestaffelde binnenkomst per scherm, temperatuurcurve en regenstaafjes die zich van links naar rechts tekenen, weekbalken die uitschuiven, zachte overgang tussen tabs.

## Ritten (vaste vertrektijden)

Stel in Opties → Ritten tot 4 vertrektijden in, elk met richting (A → B of B → A). Vandaag toont de volgende twee ritten: droog of nat (radar voor de komende 2 uur, daarna het model), temperatuur, wind op je route (tegen-, mee- of zijwind, berekend uit de richting van A naar B) en een kledingadvies. Optioneel een melding 20 minuten voor vertrek, ook op het vergrendelscherm. De Regen-tab begint met één groot antwoord: kun je nu weg, of is het straks beter?

## Automatische schermafbeeldingen

Bij elke push start `screenshots.yml` de debug-app op een Android-emulator (API 34) met twee demoplekken, maakt schermafbeeldingen van alle tabs en thema's en zet die met het netwerklogboek (`netlog.tsv`) en eventuele crashes op de branch `screenshots`.

## Bewust weggelaten (voor later)

Wifi-herkenning, feedbackfunctie, website-versie, tijdelijke plekken, 14-daagse verwachting (de week is bewust 7 dagen).

## Techniek

Kotlin + Jetpack Compose, minSdk 26. Eén netwerkpoort (`data/Net.kt`) die elk verzoek lokaal logt.
Alle plekken in één Open-Meteo-verzoek; opslag in de privémap van de app, `allowBackup=false`.
Builds worden ondertekend met `app/weer.keystore` (alleen voor eigen gebruik, niet voor een appwinkel).

Weerdata: [Open-Meteo](https://open-meteo.com/) (CC BY 4.0). Zoeken: [PDOK Locatieserver](https://www.pdok.nl/).
