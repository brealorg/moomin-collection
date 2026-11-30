# CLAUDE.md – Mummisamlingen

Faste regler for alt arbeid i dette prosjektet. Les også `SPEC.md` før du gjør noe.

## Plattform
- Native Android-app i **Kotlin + Jetpack Compose**.
- Android først. iOS er ikke aktuelt nå (ingen iOS-enheter i huset).

## Design: Google er fasit
- **Material 3 (Expressive)** er designsystemet. Følg alltid de nyeste anbefalingene fra
  Google: m3.material.io og developer.android.com.
- **Ikke finn opp noe nytt.** Bruk ferdige komponenter fra `androidx.compose.material3`
  (SearchBar, FilterChip, ExtendedFloatingActionButton, NavigationBar, ButtonGroup,
  Card, ListItem, OutlinedTextField, LinearProgressIndicator, Carousel osv.).
  Mangler en komponent, spør før du lager en egen.
- Slå opp gjeldende versjon av Compose Material 3 på
  developer.android.com/jetpack/androidx/releases/compose-material3 før du setter avhengigheter.
  Ikke gjett versjonsnummer fra hukommelsen.
- Fargeskjema: generert fra en blå grunnfarge med Material Theme Builder, og
  **dynamisk farge (Material You)** der enheten støtter det. Lys og mørk modus.
- Typografi: standard M3-typeskala. Ikoner: Material Symbols (Rounded).
- Skissene i `design/` viser flyt og innhold. Der skissene og Googles retningslinjer
  er uenige, vinner Google.

## Språk
- Appen er på **engelsk** (eierens valg, 2026-11-05). All tekst ligger i `strings.xml`, ikke hardkodet.
  En norsk oversettelse ligger i `docs/strings-nb.xml` hvis den skal tilbake som `values-nb/`.
- Kode og kommentarer kan være på engelsk.

## Arbeidsmåte
- Bygg i små steg (se «Faser» i SPEC.md). Vis hva som er gjort etter hver fase.
- Spør før store valg som er vanskelige å reversere (database, backend, betalte tjenester).
- Ingen API-nøkler i koden eller i git.

## Rettigheter
- Offisielle produktbilder av koppene kan brukes som katalogbilder (`assets/catalog-img/`), etter
  eierens eget valg (2026-11-05). Appen er privat, til én person, og skal **ikke distribueres eller
  publiseres** med disse bildene uten tillatelse fra rettighetshaverne (Moomin Characters/Arabia).
  Eieren har bestemt (2026-11-09) at katalogdata og bilder gjerne kan hentes automatisk fra nettsteder.
- Korte beskrivelser og lenker fra moomin.com-guiden kan vises på katalogsiden (samme vilkår: privat bruk,
  ikke til distribusjon).
- Bildene i samlingen er brukerens egne foto. I listene vises katalogbildet der det finnes (eierens valg, 2026-11-30);
  innstillingen «Bilder i samlingen» kan sette egne foto først. Detaljsiden viser alltid begge.
- Fakta om koppene (navn, år, designer, stempel) er greit å bruke i katalogen.
