# Testguide – Moomin Collection (versjon 0.9.7)

En app for å holde oversikt over Mummi-koppene dine. Dette er en testversjon, og jeg trenger at du bruker den litt og forteller meg hva som er rart, vanskelig eller mangler.

## 1. Installere (én gang)
1. Få filen `moomin-collection-0.9.7.apk` over på telefonen din (e-post, Drive, Messenger eller kabel).
2. Åpne filen på telefonen. Android spør om du vil tillate installasjon fra denne kilden (f.eks. Chrome eller Filer): svar **Tillat** og gå tilbake, så starter installasjonen. Play Protect kan skanne appen og advare om en ukjent app: vent til skanningen er ferdig, og velg **Installer likevel**. Appen er laget privat til deg, så den er ikke i Play Store.
3. Krever Android 8 eller nyere. Appen heter **Moomin Collection** og har et blått ikon med en kopp og et hjerte.
4. Du trenger ingen konto, verken Google eller GitHub.
5. Sjekksum (hvis du vil verifisere filen): `31cb74cb34e78c7026e94713274f6a2738899e9e0bb255f144858d2e872db4ba`

## 1b. Oppdateringer
Etter første installasjon oppdaterer appen seg selv:
- Når det finnes en ny versjon, dukker det opp en melding med **Oppdater** når du åpner appen. Trykk på den, vent til nedlastingen er ferdig, og trykk **Installer** og så **Installer** igjen i Android-dialogen. Samlingen din beholdes.
- Du kan også sjekke selv: **Innstillinger**, nederst: **App updates / Appoppdateringer → Check for updates**. Der står det også hvilken versjon du har.
- Første gang må Android få lov til å installere apper fra Moomin Collection: du sendes til en innstilling, slår på **Allow from this source / Tillat fra denne kilden** og går tilbake med pilen. Trykk så **Installer** igjen.
- Android spør «Update this app?»: trykk **Update / Oppdater**.
- **Google Play Protect** skanner så appen («Scanning…»). Det tar rundt ett minutt, og er normalt for apper utenfor Play Store. **Vent**, og ikke trykk «Cancel and don't install». Hvis Play Protect til slutt spør om du vil installere likevel, velg **Installer likevel**.
- Så vises «Updating…», og appen starter på nytt. Samlingen din er der som før.

## 2. Oppsett 
- **API-nøkkel:** du trenger ikke gjøre noe. En nøkkel følger med appen, og under **Innstillinger → Recognition and prices / Gjenkjenning og priser → API key** (nederst) står det «Built-in key in use». Den bestemmer at appen kan kjenne igjen kopper fra bilde og slå opp priser. (Hvis jeg har lagt inn en annen nøkkel på telefonen din, står det «Your own key is in use»: trykk **Use built-in key instead**.)
- **Ditt navn:** første gang du åpner appen spørres du «Hvem er du?». Skriv navnet ditt, så ser dere på hver kopp hvem som la den inn (under koppens navn på detaljsiden). Du kan endre det senere under **Innstillinger → Sharing / Deling → Ditt navn / Your name**. Kopper som ble lagt inn før dette har ikke noe navn.
- **Innstillinger → Appearance → Language → Norsk** hvis du vil ha appen på norsk (den starter på engelsk).
- Du kan også velge farger og lys/mørk utseende der.

## 2b. Dele samlingen med hverandre
Appen kan holde samlingen din og hans i synk, med bilder og ønskeliste, så dere ser det samme. Dere trenger ingen konto.
- Den ene åpner **Innstillinger → Sharing / Deling → Start sharing**. Appen viser en **QR-kode** og en kode på 26 tegn.
- **Enklest, når dere er sammen:** den andre åpner **Innstillinger → Sharing / Deling** og trykker **Scan QR code / Skann QR-kode**, og skanner koden på den første telefonen. Første gang kan skanneren bruke noen sekunder på å gjøre seg klar. Skanneren er Googles, så Android kan spørre om **Google Play-tjenester** får bruke kameraet. Svar ja, eller skriv inn koden i stedet hvis appen sier at skanneren ikke fikk bruke kameraet.
- **Hver for dere:** trykk **Share invite / Del invitasjon** og send meldingen til den andre (Messenger, SMS osv.). Meldingen har koden og forklarer hvor den skrives inn: Innstillinger → Deling → **Join with code / Bli med med kode**. Man kan lime koden rett inn.
- Listene slås sammen: ingenting forsvinner, og endringer dukker opp hos begge.
- Det virker også uten nett: endringer sendes når telefonen er på nett igjen. Hvis dere endrer samme kopp, vinner den nyeste endringen.
- QR-koden og koden er selve nøkkelen. Del dem bare med folk dere stoler på.

## 3. Ting å prøve (ca. 15 minutter)
1. **Ta bilde av en kopp:** trykk «Ta bilde» (knappen nede til høyre). Appen guider deg gjennom side 1, side 2 og bunnen. Se om forslaget stemmer, og trykk «Ja, legg til».
2. **Bunnstempel:** se at appen leser stempelet og gir samlertips. Prøv gjerne en gammel kopp med kronestempel.
3. **Katalogen** (fanen Katalog): søk etter en kopp du kjenner. Trykk på den og les beskrivelsen. Legg en til i samlingen og en på ønskelisten (hjertet).
4. **Oversikt:** se hvor mange du har og hvilke serier som mangler. Åpne «vis hva som mangler».
5. **Pris:** åpne en av koppene dine og trykk «Estimer pris», og prøv knappene Finn.no, Tori.fi og eBay. Er prisanslaget til å stole på, eller bare til å lage tanker?
   - **Søkeord:** knappene åpner et ferdig søk. Gir det få treff, trykk **Endre søkeord** under knappene og rett ordene (for eksempel færre ord, eller en annen stavemåte som «Snusmumriken»). Appen husker rettelsen for den koppen på denne telefonen. **Nullstill** henter tilbake forslaget.
   - Finn søker på det norske navnet på figuren (Mummipappa osv.), Tori på finsk navn. Si fra hvilke kopper som gir dårlige treff.
6. **Ønskelisten:** gå til fanen Ønskeliste. Skriv inn noe du ønsker deg i feltet øverst (for eksempel en minikopp som ikke finnes i katalogen) og trykk **+** eller Ferdig-tasten. Når du har kjøpt den, trykker du haken «Jeg har den nå», og så kan du åpne den og sette riktig type og legge til bilde.
7. **Minikopper og andre typer:** når du legger til eller endrer en ting, velger du **Type**: Kopp, **Minikopp**, Bolle, Tallerken eller Annet. Minikopper har sitt eget filter på forsiden, og telles ikke sammen med de vanlige koppene. Når typen er Minikopp, Bolle eller Tallerken, kommer **«Illustrasjon fra kopp»**: velg koppen illustrasjonen er fra (søk i listen), så fylles navn, år og serie ut. De teller ikke som at du eier koppen, og de vises ikke som eide i katalogen.
8. **Visning:** ikonet øverst på forsiden bytter mellom rutenett, liste og galleri. Hva liker du best?
9. **Deling:** legg til en kopp på din telefon og se at den dukker opp på hans (og omvendt), med bilde. Står riktig navn under koppen («Lagt inn av …»)?
10. **Oppdatering:** sjekk at Innstillinger (nederst) viser riktig versjon og at «Check for updates» svarer med at du er à jour.
11. **Backup:** Innstillinger → **Sikkerhetskopi** → «Save backup (ZIP)». Lagre filen et trygt sted.
12. **Automatisk backup:** Innstillinger → **Sikkerhetskopi** → «Automatic backup» → **Choose folder**. Velg en mappe som Google Drive eller en annen sky synkroniserer. Appen lager da en backup av seg selv omtrent hver uke, og beholder de fire siste. Der står også når siste backup ble tatt.
13. **Angre sletting:** slett en kopp, og trykk **Angre** i meldingen nederst. Slettede ting ligger også i Innstillinger → Sikkerhetskopi → **Nylig slettet**, med «Gjenopprett». Slette-dialogen sier også hvor du finner dem.
14. **Samme kopp to ganger:** legger du inn en kopp du allerede har, spør appen «Legge til et eksemplar til?». Svar Ja hvis du faktisk har to.
15. **Tallerkener og skåler:** ta bilde av en tallerken eller en skål. Appen ser nå selv om det er kopp, minikopp, skål eller tallerken (øverst står «Ser ut som: Tallerken»), og katalogen har rundt 200 tallerkener og skåler, også utgåtte. Stemmer typen, og fant den riktig modell?
16. **Feil treff?** Åpne en ting og se under **Katalogtreff**: trykk **Bytt** for å velge en annen oppføring, **Fjern treff** eller **Gjenkjenn på nytt** (AI leser bildene en gang til, også teksten på baksiden). Der ser du også alle bildene dine (side 1, side 2, bunn) og katalogbildet ved siden av hverandre, så du selv kan avgjøre om det er samme ting.
17. **Zoom:** trykk på et bilde på tingen, så åpnes det fullskjerm. Klyp eller dobbelttrykk for å zoome, og dra for å flytte. Prøv å lese den lille skriften på baksiden.
18. **Ikke i katalogen:** finnes ikke tingen i katalogen (utgått, eller ikke funnet)? Trykk **Legg til i katalogen** under Katalogtreff. Da blir den en egen oppføring med ditt bilde, som dere begge ser i katalogen, og som AI kan foreslå neste gang. **Fjern fra katalogen** tar den bort igjen.
19. **Katalogbilder i listene:** listene (Samling, Ønsker, Katalog, Oversikt) viser nå katalogbildet der det finnes, og ditt eget bilde ellers. På detaljsiden kommer katalogbildet først, og bildene dine rett etter. Vil du heller se dine egne bilder i listene, velg **Mine bilder** under Innstillinger → Utseende → **Bilder i samlingen**. Valget gjelder bare din telefon.
20. **Sjekk typer:** Innstillinger → Katalog → **Sjekk ting** går gjennom tingene dine én og én, slik at de som ble lagt inn som kopp men egentlig er tallerkener eller skåler kan rettes.
21. **Søk på norsk og finsk:** søk etter «Ferieklar», «Hufsa» eller «Lomakuumetta» i Samling eller Katalog. Søket finner tingene uansett om du skriver det engelske, norske eller finske navnet, og bryr seg ikke om æøå («kjaerlighet» finner «Kjærlighet»).
22. **Nytt i butikken:** én gang i uka ser appen i Moomin Arabias nettbutikk etter nye kopper, tallerkener, boller og mugger, og legger dem i katalogen med bilde. De er merket **Ny**, og Katalog får et filter **Nye**. Du får et varsel når det kommer noe. Under Innstillinger → Katalog ser du når det sist ble sjekket, og du kan trykke **Sjekk nå**.

23. **Antall, sortering og «Ikke koblet»:** øverst i Samling står hvor mange ting som vises. Ved siden av kan du sortere på **Navn**, **Nylig lagt til** (med dato) eller **År**. Filteret **Ikke koblet** viser ting som ikke er koblet til katalogen, så du kan rette dem under Katalogtreff.
24. **Kamera:** haken ved Side 1, Side 2 og Bunn kommer først når bildet faktisk er tatt, og du hører et klikk og kjenner en liten vibrasjon.

## 4. Hva jeg gjerne vil vite
- Var det noe du ikke skjønte uten at jeg forklarte det?
- Ble du fornøyd med forslagene fra bildegjenkjenningen? Hvilke kopper bomma den på?
- Mangler du noe, f.eks. et felt, en visning eller en funksjon?
- Var noe tregt, rotete eller lite pent?
- Tok appen feil på fakta (år, navn, beskrivelser)?

Skriv gjerne opp koppens navn og hva du gjorde når noe gikk galt. Et skjermbilde hjelper mye.

## 5. Bra å vite
- Bildene dine sendes til en AI-tjeneste (Claude) når appen kjenner igjen en kopp eller leser et stempel. De lagres ellers bare på telefonen din.
- Beskrivelsene og katalogbildene er fra moomin.com, Moomin Arabia-butikken og finmug.fi, og brukes bare i denne private appen.
- Prisanslagene er grove og bygger ofte på utropspriser, ikke på hva koppene faktisk selges for.
- Det finnes en månedlig grense for hvor mange AI-oppslag appen gjør (Innstillinger → Gjenkjenning og priser). Hvis du når den, får du beskjed.
