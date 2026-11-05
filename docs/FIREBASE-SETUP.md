# Deling med Firebase – oppsett (ca. 10 minutter, gratis)

Deling bruker et Firebase-prosjekt du eier. Ingen betalingskort trengs (gratisplanen «Spark»): bildene lagres som små komprimerte filer direkte i databasen, ikke i Firebase Storage, og kvoten (1 GiB lagring, 50 000 lesinger og 20 000 skrivinger per dag) er langt større enn en husholdning trenger.

1. Gå til https://console.firebase.google.com og logg inn med Google-kontoen din. Velg **Add project**, gi det et navn (f.eks. «mummi-samling») og slå av Google Analytics.
2. **Build → Authentication → Get started → Sign-in method → Anonymous → Enable.** (Ingen får noen konto; telefonene logger inn anonymt og får tilgang med invitasjonskoden.)
3. **Build → Firestore Database → Create database.** Velg **Production mode** og en europeisk plassering (f.eks. `eur3` eller `europe-west1`).
4. I Firestore, fanen **Rules**: slett alt og lim inn innholdet i `firebase/firestore.rules`, og trykk **Publish**.
5. **Project settings (tannhjulet) → Your apps → Add app → Android.** Pakkenavn: `no.mummi.samling`. Last ned **google-services.json**.
6. Legg `google-services.json` i `app/src/main/assets/` i prosjektet (filen er ikke med i git), og si fra. Så bygger og installerer jeg.
7. (Valgfritt) Sett et budsjettvarsel i Google Cloud-konsollen. Det skal ikke bli aktuelt på gratisplanen.

## Slik fungerer det
- Appen bruker fortsatt sin lokale database og virker uten nett. Endringer sendes til Firestore og hentes fra Firestore når telefonen er online.
- Den som trykker **Start sharing** får en 26-tegns invitasjonskode. Den andre skriver koden i **Join with code**. Listene slås sammen (nyeste endring vinner per ting).
- Koden er selve tilgangen. Alle som har den kan se og endre samlingen, så del den bare med folk du stoler på.
- API-nøkkelen deles aldri. Hver telefon bruker sin egen.
