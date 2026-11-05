# Mummisamlingen – spesifikasjon

En gratis Android-app for å katalogisere en privat samling av Mummi-kopper og andre
Mummi-ting. Appen kjenner igjen en kopp fra et bilde, leser bunnstempelet, og holder
oversikt over samlingen. Den er laget som en overraskelse til én samler. Det er ingen
kontoer, ingen betalingsmur og ingen grense på antall ting.

## Bakgrunn: dette finnes fra før

**Mukify** (mukify.com, Android og iOS) er standarden å slå. Den har:
- en database med nesten 400 Arabia-ting (kopper, boller, tallerkener)
- samling med estimert min/maks-verdi og prisutvikling, kjøpspris og valg av bunnstempel
- ønskeliste og samling som kan deles med lenke
- et dashboard med antall, totalverdi og grafer

Svakheter vi skal tette:

| Mukify | Mummisamlingen |
|---|---|
| Maks 25 ting gratis, så Premium | Ingen grense, gratis |
| Bildegjenkjenning nevnt, men uklart hvordan | Tydelig flyt: bilde → forslag → «stemmer dette?» |
| Velger stempel manuelt | Leser stempel og etikett fra bilde av bunnen |
| Kun Arabia-keramikk | Alle Mummi-ting |
| Påloggingsproblemer, språket hopper til finsk (App Store-anmeldelser) | Ingen konto, alt lokalt |
| Bare teamet legger inn nye ting | Brukeren kan legge til det som mangler |

**moomin.com** har en oversikt over ca. 185 Arabia-kopper i lanseringsrekkefølge. Hver
kopp har: nummer, navn, andre navn, produksjonsår, sommer/vinter-merke, hvor motivet er
hentet fra, designer, bunnstempel og en «fun fact». Dette er malen for katalogfeltene.

## Samlerkunnskap (fra finmug.fi)

Brukes til tips og hint i appen:
- **Kronestempel** («Arabia Finland»): brukt 1981–2014. Arabias fabrikk i Thailand brukte
  det også 2007–2014.
- **Årsstempel** under kronen: bare på kopper som kom ut 1996–2001. Disse kan være 2–10
  ganger mer verdt, avhengig av tilstand.
- **«Ghost stamp»** (etter 2009): to bokstaver og fire siffer, f.eks. CR1013 = oktober 2013.
  Påvirker ikke verdien.
- **Etikett:** «Made in Finland» er mest verdt, «Made in Thailand» minst. «Designed in
  Finland» betyr laget i Thailand.
- Kopper laget før 2007 er laget i Finland.
- Sommerkopper fra 2017 har etiketter i grønt, rødt, gult eller gull. Fargen kan bety noe
  for samlere.

## Skjermer (se `design/`)

1. **Samlingen** – søkefelt, filterbrikker (Alle, Kopper, Boller, Sesong, Annet),
   rutenett med kort, utvidet FAB «Ta bilde», navigasjonslinje (Samling, Katalog,
   Ønsker, Oversikt).
2. **Ta bilde** – kamera med ramme å sikte etter. Valg mellom *Motivet* og
   *Bunnstempel*. Mulighet for å velge et bilde fra galleriet.
3. **Forslag** – beste treff med hvor sikker appen er, 2–3 andre muligheter, «Finner den
   ikke? Legg til selv», og knappene «Nytt bilde» og «Ja, legg til».
4. **Detaljside** – bildekarusell (motiv og bunn), navn, brikker (I samlingen, Original
   eske), «Om koppen» (år, motivkilde, designer), «Bunnstempel og etikett» med avlest
   resultat og samlertips, «Mitt eksemplar» (tilstand, kjøpt for, min verdi, notat),
   og «Hva selges den for nå?» med lenker til ferdige søk på Finn.no, Tori.fi og eBay
   (solgte annonser).
5. **Oversikt** – antall ting, egen totalverdi, fremdrift per serie, og hva som mangler
   i en serie (med ønskeliste-hjerte).

## Funksjoner

### Kjerne (MVP)
1. Ta bilde av motivet → appen foreslår hvilken ting det er, brukeren bekrefter.
2. Ta bilde av bunnen → appen leser stempel og etikett, og anslår alder og opprinnelse.
3. Samling med egne bilder, tilstand, kjøpspris, egen verdi og notat.
4. Ingen grense og ingen betaling. Alt lagres lokalt på telefonen.

### Fint å ha
5. Ønskeliste som kan deles (f.eks. som tekst eller bilde via Androids deleark).
6. Oversikt over serier og hva som mangler.
7. Andre Mummi-ting med egne kategorier.
8. Søk og filter på år, figur, sesong og serie.

### Senere
9. Verdi: ingen egne prisanslag. I stedet: egen verdi fra brukeren, lenker til ferdige
   søk på Finn.no, Tori.fi og eBay, og hint fra stempel/etikett (f.eks. «årsstempel
   1996–2001: trolig mer verdt enn vanlig»).
10. Eksport og backup av samlingen.

## Teknisk retning (forslag, bekreft før bygging)
- **Lagring:** Room-database lokalt. Bilder lagret i appens egen mappe.
- **Kamera:** CameraX, eller systemets kamera via Activity Result API.
- **Gjenkjenning:** et bilde sendes til en AI-modell med bildeforståelse (f.eks. Claude
  API) sammen med listen over kjente ting i katalogen. Modellen svarer med strukturert
  JSON: beste treff, alternativer og hvor sikker den er. Samme oppsett leser bunnstempel
  og etikett.
- **Katalog:** startdata (navn, år, serie, designer, stempel-varianter) som en JSON-fil i
  appen. Brukeren kan legge til egne ting.

## Åpne spørsmål
- **API-nøkkel for gjenkjenning:** skal nøkkelen legges inn i appens innstillinger (enkelt,
  greit for én husstand), eller ligge bak en liten egen server (tryggere)? Hvert bilde
  koster noen øre.
- **Katalogdata:** hvor mye skal fylles inn fra start, og fra hvilke kilder?
- **Backup:** holder Androids egen backup, eller trengs eksport til fil?

## Faser
1. Prosjektoppsett, tema (M3, dynamisk farge, lys/mørk), navigasjon med tomme skjermer.
2. Samling: database, legg til manuelt, liste, detaljside.
3. Kamera og bilder.
4. Gjenkjenning av motiv, deretter bunnstempel.
5. Oversikt, serier, ønskeliste.
6. Finpuss, backup.

## Kilder
- Mukify: https://www.mukify.com/en/about-us og https://support.mukify.com/en/questions-and-answers/
- Mukify i App Store: https://apps.apple.com/no/app/mukify/id1608787906
- moomin.com, koppoversikt: https://www.moomin.com/en/blog/moomin-mugs/
- Finmug, om stempler og etiketter: https://finmug.fi/en/pages/extra-info-moomin-mugs
- Material 3: https://m3.material.io
- Compose Material 3: https://developer.android.com/jetpack/androidx/releases/compose-material3
