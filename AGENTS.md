# Git-werkafspraken voor PianoLes

- Commit of push nooit rechtstreeks naar `main`.
- Maak voor iedere nieuwe ontwikkeling eerst een aparte branch aan, vóór je bestanden wijzigt. Werk voor vervolgwijzigingen aan dezelfde ontwikkeling op die branch.
- Leg vóór iedere commit de volledige voorgestelde commitboodschap aan de gebruiker voor. Expliciet akkoord op die boodschap geeft toestemming om de voorgestelde wijzigingen te committen en de commit te pushen. Vraag opnieuw akkoord als de commitboodschap of de inhoud van de commit sindsdien inhoudelijk is gewijzigd.
- Push de goedgekeurde commit uitsluitend naar de werkbranch. Open daarna een pull request naar `main`, behalve wanneer de gebruiker aangeeft dat de pull request moet wachten. Werk een bestaande pull request voor dezelfde branch bij via die branch.
- Mergen is een apart besluit. De gebruiker mergt pull requests zelf. Merge een pull request alleen als de gebruiker je daar expliciet opdracht toe geeft.

## Projectstatus

- Lees [docs/PROJECT_STATUS.md](docs/PROJECT_STATUS.md) volledig voordat je aan een nieuw apppunt begint of een openstaand punt oppakt. Doe dit bij iedere nieuwe opdracht van dit type, zodat je uitgaat van de actuele roadmap.
- Als de gebruiker vraagt om iets te onthouden dat voor later bedoeld is of een mogelijke appfunctie is die nu nog niet wordt uitgewerkt, noteer het in `docs/PROJECT_STATUS.md` bij de openstaande ideeën. Werk een bestaand punt bij als het idee daar al staat.

- Werk bij elke inhoudelijke wijziging aan de roadmap in `docs/PROJECT_STATUS.md` ook de publieke roadmap in `azalin1975/pianoles-public` bij. Houd de openstaande punten synchroon in `roadmap/index.md` en in de Engelse, Duitse, Franse en Spaanse versies onder `en/roadmap/`, `de/roadmap/`, `fr/roadmap/` en `es/roadmap/`.
- Werk bij elke gerealiseerde gebruikersfunctie ook de publieke functiepagina in `azalin1975/pianoles-public` bij. Beschrijf de beschikbare functies in `features/index.md` en houd de Engelse, Duitse, Franse en Spaanse versies onder `en/features/`, `de/features/`, `fr/features/` en `es/features/` inhoudelijk gelijk.

## Wijzigingsdatum op de publieke website

- Werk bij elke wijziging of toevoeging van een publieke pagina in dezelfde commit ook het tijdstip van die pagina in `azalin1975/pianoles-public/_data/page_updates.yml` bij. Gebruik het bronpad als sleutel en de actuele tijd in `Europe/Amsterdam` als ISO 8601-waarde met seconden en tijdzone-offset (`TZ=Europe/Amsterdam date -Iseconds`). Dit geldt ook voor gegenereerde pagina’s en voor elke getroffen taalversie afzonderlijk. Werk bij gedeelde inhoud alle betrokken pagina’s bij. Laat ongewijzigde pagina’s ongemoeid.
- Controleer dat elke pagina de vertaalde wijzigingsdatum toont in de vorm `dd-mm-YYYY HH:ii:ss`. Sluit de beginpagina in alle talen uit (`README.md`, `en/index.md`, `de/index.md`, `fr/index.md` en `es/index.md`). Verplaats of verwijder de bijbehorende sleutel als een pagina wordt verplaatst of verwijderd.

## Bronnen voor lessen en appontwerp

- Documenteer gebruikte theorieën, onderwijsmethoden, onderzoeken, websites en boeken zodra ze de inhoud van een les, de lesvolgorde, de oefenvorm of de opbouw of structuur van de app beïnvloeden. Leg ze apart vast in `docs/LEARNING_AND_DESIGN_SOURCES.md`, los van de muziekbronnen en licenties.
- Vermeld per bron de auteur of organisatie, titel, link of bibliografische gegevens en, waar relevant, het jaartal of de editie. Noteer welke les, oefening of ontwerpkeuze erop steunt en hoe de bron is toegepast. Maak onderscheid tussen daadwerkelijk gebruikte bronnen, onderzoek dat achtergrond geeft en aanbevolen leesmateriaal. Schrijf ontbrekende herkomst niet toe aan een onbevestigde bron.
- Werk bij dezelfde wijziging ook het publieke gedeelte over lesopbouw en bronnen bij in `azalin1975/pianoles-public`. Voeg daar begrijpelijk toe welke bronnen zijn gebruikt en wat ze verklaren. Houd `features/index.md` en de Engelse, Duitse, Franse en Spaanse versies onder `en/features/`, `de/features/`, `fr/features/` en `es/features/` inhoudelijk gelijk. Houd deze toelichting gescheiden van **Muziekbronnen**.

## Platformen

- Bouw nieuwe appfeatures en functionele wijzigingen standaard voor zowel de webversie als native Android, tenzij de gebruiker expliciet een platform uitsluit.
- Geef de native Android-app bij elk nieuw of gewijzigd interface-element op web exact dezelfde bedieningselementen, teksten, indeling en visuele stijl. Dit geldt ook voor appvensters, bevestigingen, vervolgschermen, statusmeldingen en fouten in dezelfde gebruikersstroom. Gebruik de PianoLes-stijl voor alle schermen waarvan de app de vormgeving beheert.
- Maak alle nieuwe en gewijzigde gebruikersgerichte appteksten vertaalbaar op web en native Android. Lever bij elke wijziging meteen de vertalingen voor alle ondersteunde talen en sla die op in de bijbehorende taalbestanden. Laat de app de teksten via het bestaande vertaalmechanisme ophalen.

## Webpreview en Android-builds

- Controleer vóór het bouwen van een release-APK en opnieuw vóór het publiceren van de GitHub-release alle lokale worktrees op gewijzigde, gestagede en nieuwe ongetrackte bestanden. Waarschuw de gebruiker als er ongecommitte wijzigingen zijn, vermeld in welke werkmap en op welke branch ze staan en leg uit welke wijzigingen buiten de release vallen. Wacht dan op expliciet akkoord voordat je verdergaat met bouwen of publiceren. Genegeerde buildbestanden, caches en lokale tools tellen niet mee.
- Laat bij wijzigingen aan de app eerst de webpreview zien. Bouw pas een APK als de gebruiker daar expliciet om vraagt. Voor een commit blijft afzonderlijk akkoord op de commitboodschap nodig.
- Bewaar de Android SDK, JDK, Gradle, caches en de ondertekeningssleutel in de lokale projectmap `.pianoles-local/`. Zet de Android SDK, JDK, Gradle en esbuild in `.pianoles-local/tools/`. Gebruik `/tmp` uitsluitend voor tijdelijke bestanden. Houd `.pianoles-local/` en sleutelbestanden in `.gitignore`. Voeg tools, caches of sleutels nooit toe aan Git of GitHub.
- Hergebruik voor APK-updates de bestaande sleutel in `.pianoles-local/android-user/debug.keystore`. Als de sleutel ontbreekt, stop dan met bouwen en meld dit aan de gebruiker. Een andere sleutel verhindert dat Android de APK over de bestaande installatie heen installeert.
- Bouw de deelbare APK met `./scripts/build-android-apk.sh` vanuit de gecommitteerde Android-bronbestanden. Gebruik `dist/PianoLes-<versie>-<commit-hash>.APK`, met de appversie en de eerste 12 tekens van de commit die is gebouwd. Zet `debug` niet in de deelbare bestandsnaam.
- Verifieer de APK-handtekening, het versienummer en bij updates het bestaande ondertekeningscertificaat. Houd gebouwde APK’s in `dist/` buiten Git en upload ze als losse GitHub Release-assets. Publiceer alleen op verzoek en na de afgesproken merge. Gebruik een tag met het versienummer die naar de exacte broncommit van de APK wijst.
- Geef de gebruiker bij een verzoek om een Android App Bundle (AAB) voor Google Play het commando `./scripts/build-google-play-bundle.sh pianoles-upload`, met de werkmap van de gecommitteerde bronversie. `pianoles-upload` is de Play-uploadsleutelalias voor PianoLes. De gebruiker voert het commando zelf lokaal uit en voert het wachtwoord van de uploadkeystore rechtstreeks in bij de terminalprompt. Vraag niet om het wachtwoord in de chat.

### Publieke webapp

- Neem bij **iedere release** de installeerbare webapp op in dezelfde website-PR als de versiegeschiedenis van `azalin1975/pianoles-public`. Publiceer onder `/pianoles-public/app/` en behoud de startknop op alle vijf beginpagina’s. Laat de gebruiker de website-PR pas mergen als de definitieve webexport is toegevoegd en gecontroleerd.
- Gebruik vanuit de appwerkmap `python3 scripts/export-web.py <websitewerkmap> --preview` voor de lokale beoordeling en herhaal met `--preview --check`. Commit nooit de preview. Na de appmerge genereer je vanuit de schone APK-bronwerkmap met `python3 scripts/export-web.py <websitewerkmap>` en controleer je met hetzelfde commando plus `--check`. Vergelijk `app/release.json`, **Over**, `VERSION`, de APK en de tag. Versie en gemergde broncommit moeten overeenkomen.
- Plaats in `app/` van de websiterepository uitsluitend bestanden uit de webexport. Houd de bundel en export buiten Git in de apprepository. Beoordeel wijzigingen aan `scripts/web-assets.txt` en de muzieklicenties. Controleer alle catalogus-ID’s, bronvermeldingen, bewerkingen en licentielinks, ook bij samengestelde stukken. Neem geen bronarchieven, privésleutels, back-ups, gebruikersgegevens of lokale tools op.
- Controleer de wijzigingsdatum van `app/index.html` in **Over** en de datums van gewijzigde publieke pagina’s. Test via localhost onder het echte basispad de startknop, het installeren van de offline bestanden, opnieuw openen zonder netwerk, een les, een catalogusstuk en een update zonder verlies van oefengegevens. Controleer na de websitemerge de live startknop, versie, build-ID en offline werking. Meld een mislukte webpublicatie afzonderlijk en herstel die via de werkbranch.

### Volgorde bij een nieuwe release

Volg deze stappen wanneer de gebruiker vraagt om een nieuwe versie uit te brengen:

1. Bereid de versie voor op de werkbranch en controleer de webpreview en de publieke proefexport. Voeg in `azalin1975/pianoles-public` de nieuwe versie bovenaan **Versie geschiedenis** toe in `version-history/index.md` en in de Engelse, Duitse, Franse en Spaanse versies onder `en/version-history/`, `de/version-history/`, `fr/version-history/` en `es/version-history/`. Beschrijf de gerealiseerde functies, verbeteringen en opgeloste problemen van die release. Verwijder bijbehorende afgeronde plannen uit de publieke roadmap. Leg de volledige voorgestelde commitboodschap per commit aan de gebruiker voor.
2. Wacht op expliciet akkoord. Commit en push de goedgekeurde appwijzigingen naar de werkbranch. Houd de websitewijzigingen lokaal tot de definitieve webexport gereed is.
3. Open of actualiseer de app-PR naar `main`. Wacht op de merge door de gebruiker. Maak en controleer de definitieve webexport uit de gemergde broncommit. Leg de volledige websitecommit inclusief de export ter goedkeuring voor. Commit en push na akkoord naar de websitewerkbranch en open of actualiseer de website-PR naar `main`.
4. Controleer alle worktrees volgens de afspraken hierboven. Bouw en verifieer de APK vanaf de gemergde broncommit. Schrijf een korte releaseopmerking met de belangrijkste wijzigingen voor gebruikers. Controleer de worktrees opnieuw en publiceer daarna de GitHub-release met de APK, de releaseopmerking en een versietag voor diezelfde commit.
5. Controleer na de websitemerge de live webapp zoals hierboven beschreven. Geef het AAB-commando `./scripts/build-google-play-bundle.sh pianoles-upload` met de werkmap van de gecommitteerde bronversie. De gebruiker bouwt de AAB lokaal volgens de afspraken hierboven. Geef daarbij ook de Google Play-releaseopmerkingen zoals hieronder beschreven.

#### Releaseopmerkingen voor Google Play

- Schrijf bij elke release korte, inhoudelijk gelijkwaardige releaseopmerkingen in het Nederlands, Engels, Duits, Frans en Spaans. Houd elke taalversie op maximaal 500 Unicode-tekens.
- Lever alle vijf vertalingen als één kopieerbaar blok met platte tekst voor Play Console. Gebruik in deze volgorde `<nl-NL>` en `</nl-NL>`, `<en-US>` en `</en-US>`, `<de-DE>` en `</de-DE>`, `<fr-FR>` en `</fr-FR>`, en `<es-ES>` en `</es-ES>`. Volg de tags van de actieve winkelvertalingen in Play Console als daar een andere taalvariant is ingesteld.
- Zet elke openings- en sluitingstag op een eigen regel en plaats alleen de bijbehorende tekst ertussen. Gebruik binnen het kopieerbare blok geen Markdown of andere opmaak. Volg het [releaseformaat van Google Play](https://support.google.com/googleplay/android-developer/answer/9859348?hl=nl).

## Codekwaliteit en documentatie

- Houd de Engelse `README.md` en de Nederlandse `README.nl.md` inhoudelijk gelijk. Werk bij elke wijziging beide bestanden in dezelfde commit bij. Gebruik voor namen van knoppen en menu’s de teksten uit `en.json` en `nl.json`.
- Schrijf broncode, identifiers en alle codecommentaren in het Engels. Vertaalde gebruikersinterface, muziektitels en andere gelokaliseerde inhoud mogen hun eigen taal behouden.
- Groepeer moduleconstanten, klasseconstanten en eventuele defines direct bovenaan hun eigen scope, vóór de functies of overige klasseleden. Groepeer ook lokale declaraties bovenaan hun functie of blok voor zover hun initialisatie dat veilig toelaat. Houd declaraties die pas na een controle of berekening kunnen worden ingevuld dicht bij die stap.
- Houd code eenvoudig te lezen en te onderhouden. Vermijd geneste ternaries, samengestelde expressies met verborgen beslissingen en lussen waarvan de bedoeling of beëindiging lastig te volgen is. Gebruik duidelijke namen en expliciete stappen.
- Leg onvermijdelijke complexiteit uitvoerig uit in Engelstalig commentaar. Beschrijf waarom de aanpak nodig is, welke aannames en invarianten gelden en welke randgevallen de code afhandelt.
- Geef iedere gedefinieerde functie, methode en klasse een inhoudelijk, Engelstalig documentatieblok in de conventie van de taal. Dit geldt ook voor constructors, overrides en geneste definities. Beschrijf het doel, relevante parameters en retourwaarden, en waar van toepassing bijwerkingen, foutgedrag, toestand en eenheden.
- Controleer bij codewijzigingen en reviews zowel gedrag en regressierisico als leesbaarheid, onderhoudbaarheid en naleving van deze documentatieafspraken.
- Schrijf alle commitboodschappen en PR-titels en -beschrijvingen uitsluitend in het Engels.

- Gebruik voor alle pictogrammen in de webinterface en de native Android-app de lokale Font Awesome-bibliotheek. De grote medailles in het resultaatvenster en de kleine medailles naast de score zijn de uitzonderingen en behouden hun oorspronkelijke weergave.


## Webbroncode en bundels

- Houd `app.js` als klein startpunt. Verdeel broncode per verantwoordelijkheid over leesbare ES-modules met expliciete imports en exports. Houd gedeelde helpers beperkt en plaats een klasse met eigen verantwoordelijkheid in haar eigen bestand.
- Genereer voor de webpreview één geminificeerde JavaScript-bundel, `app.min.js`, uit de bronmodules. Android gebruikt native code en verpakt de gedeelde catalogus, partituren, muziekbronnen, notatiefont en taalbestanden. Beheer het versienummer voor Android en web in `VERSION`. Neem bij iedere versiewijziging het nieuwe nummer mee in de webbundel en controleer in **Over** van de webpreview dat dit overeenkomt met `VERSION`. Commit bronbestanden en buildconfiguratie en houd gegenereerde bestanden buiten Git. De webpreview kan de bundel automatisch vernieuwen tijdens ontwikkeling.
- Houd partituren als losse JSON-bestanden met stabiele catalogus-ID’s. Laad ze op aanvraag vanuit de lokale appbestanden. Controleer na wijzigingen zowel de webpreview als de offline assetpaden voor Android.
- Gebruik een vastgelegde esbuild-versie. Bewaar de executable in `.pianoles-local/tools/esbuild/` en laat de build zonder downloads werken zodra die is geïnstalleerd.

## Pianolesbadges

- Ken **Eerste pianolessen** pas toe als lessen 1 tot en met 3 allemaal voltooid zijn.
- Ken **Van blad** pas toe als **Eerste pianolessen** is behaald, lessen 1 tot en met 8 allemaal voltooid zijn en de leerling voor de leesproef van les 8 is geslaagd.
- Ken **Twee handen** pas toe als **Van blad** is behaald, lessen 1 tot en met 10 allemaal voltooid zijn en de leerling voor de tweehandsproef van les 10 is geslaagd.
- Lessen mogen in een andere volgorde worden afgerond. Bewaar geslaagde proeven en ken de badge automatisch toe zodra ook alle ontbrekende lessen zijn voltooid. Pas dezelfde voorwaarden toe op web en Android, ook bij het herstellen van een back-up.
- Reserveer nieuwe badges voor betekenisvolle mijlpalen en houd elke badgetitel in elke taal op maximaal drie woorden.
- Ken nieuwe badges op web en Android met terugwerkende kracht toe zodra bestaande lokale of herstelde gegevens aantonen dat de leerling aan de criteria voldoet. Evalueer de voorwaarden ook voor eerdere pogingen en ondersteunde oudere gegevens, en bewaar toegekende badges bij back-up en herstel.

## Beeldstijl van de pianolessen

- **Badges.** Gebruik een eenvoudige, bijna cartooneske illustratie met duidelijke vormen op een achtergrond met kleurverloop. Gebruik de bestaande [pianotoetsen](app/src/main/assets/intro/badge-first.webp), [bladmuziek](app/src/main/assets/intro/badge-reading.webp) en [tweehandsbadge](app/src/main/assets/intro/badge-duet.webp) als referentie. Toon in het lesoverzicht alleen de hoogst behaalde pianolesbadge als sticker rechtsboven over de titel en afbeelding, met een kleine schaduw. Toon alle behaalde badges in **Oefengegevens → Badges**.
- **Houding.** Gebruik realistische, rustige beelden waarin de zithouding, voetplaatsing of handstand goed zichtbaar is. Volg de bestaande beelden voor [zithouding](app/src/main/assets/intro/posture.webp), [voeten](app/src/main/assets/intro/feet.webp) en [handstand](app/src/main/assets/intro/hand.webp).
- **Klavier, noten en vingerzetting.** Gebruik een eenvoudige schematische klavierillustratie met lichte witte toetsen, donkere zwarte toetsen en paarse of pruimkleurige accenten. Toon nootnamen en vingernummers op de relevante toetsen wanneer die nodig zijn voor de uitleg. Gebruik de [klavierillustratie](app/src/main/assets/intro/keys.webp) en de [vingerzetting voor C, D en E](app/src/main/assets/intro/fingers.webp) als referentie. Geef vingerzetting op het klavier weer met cijfers op de toetsen.

## Muziekbronnen en licenties

- Bewaar oorspronkelijke muziekbestanden altijd in `.pianoles-local/sources/`, buiten Git. Leg per bestand de oorspronkelijke download-URL, bronpagina, licentie en SHA-256-hash vast. Bewaar waar mogelijk ook de licentieverklaring of bronpagina, zodat de herkomst later aantoonbaar blijft.
- Gebruik alleen muziek waarvan vóór opname in PianoLes onbetwist en controleerbaar is vastgesteld welke licentie of publiek-domeinstatus op het concrete bronbestand van toepassing is en dat die commercieel gebruik, commerciële distributie en de uitgevoerde bewerkingen toestaat. Onderbouw dit met een verifieerbare licentieverklaring, bronvermelding of schriftelijke bevestiging van de rechthebbende. Controleer de gekozen MIDI, MusicXML-transcriptie of editie afzonderlijk. Sluit muziek met onbevestigde, tegenstrijdige of onduidelijke rechten uit totdat de rechten zijn opgehelderd.
- Vermeld bij elk stuk volledige attributie, de downloadlink van het gebruikte bronbestand, de exacte licentie met link en relevante PianoLes-bewerkingen in zowel `README.md` en `README.nl.md` als **Muziekbronnen** op web en native Android. Vermeld bij eigen bewerkingen van traditionele of historische melodieën de herkomst en link naar de PianoLes-partituur.
- Maak onderscheid tussen de rechten op de compositie en de rechten op de concrete editie, transcriptie, uitvoering of opname. Controleer de licentieverklaring bij het gekozen bronbestand. Een bestandsnaam, een vermelding in een mirror of de leeftijd van de componist volstaat op zichzelf niet als bewijs. Vraag bij onzekerheid om bevestiging of kies een andere bron voordat het stuk commercieel wordt meegeleverd.
- Koppel bronbestanden en bewijs via het lokale `manifest.json` aan de stabiele catalogus-ID. Leg bij een downloadarchief ook vast welk bestand eruit is gebruikt. Bewaar een back-up van het bronarchief op een afzonderlijke locatie en behoud bronbewijzen bij vervanging van een stuk. Beheer de bronversies van partituren, catalogus en credits in de apprepository. Publiceer de gecontroleerde afgeleide partituren met hun credits en licenties via de webexport.
- Gebruik in de credits directe downloadlinks naar de gebruikte MIDI of MusicXML. Als de uitgever alleen een archief aanbiedt, link dan naar dat archief en vermeld de gebruikte bestandsnaam. Vermeld waar beschikbaar ook de afzonderlijke bronpagina van de editie. Zorg dat credits offline leesbaar zijn en dat de bronlinks pas bij openen een internetverbinding gebruiken.
- Behoud per stuk de aangeleverde rechtenvermeldingen en noteer wijzigingen aan de muziekdata, zoals de afgeleide oefenpartij, herhalingen, tempo-aanpassingen of een ingekort fragment. Houd beide README’s en het gedeelde overzicht voor **Muziekbronnen** synchroon met de catalogus. Controleer bij bronwijzigingen of alle catalogus-ID’s een partituur en een overeenkomstige bronvermelding hebben.
- Genereer bij elke wijziging aan de muziekbronnen of hun vertalingen alle vijf publieke Muziekbronnen-pagina’s in `azalin1975/pianoles-public` opnieuw met `scripts/render-public-music-sources.py`. Controleer ze met `--check` en werk de publieke pagina’s bij via een bijbehorende pull request. Gebruik het gedeelde sjabloon en de taalbestanden van de app als bron.
- Verspreid afgeleide muziekdata uit CC BY-SA-bronnen onder dezelfde of een toegestane compatibele licentie. Laat ontvangers de toegestane hergebruiksrechten uitoefenen zonder aanvullende juridische of technische beperking. Houd deze muzieklicenties gescheiden van de eigen appcode. De publieke webapp biedt de verspreide partituren als vrij toegankelijke JSON-bestanden aan. De eigen code valt onder GPL-3.0-only, zoals vastgelegd in [LICENSE](LICENSE) en onder **Licence** in `README.md` en **Licentie** in `README.nl.md`. Voeg code of andere onderdelen van derden alleen toe als hun licentie verspreiding naast of binnen GPL-3.0 toestaat en vermeld afwijkende licenties daar.
