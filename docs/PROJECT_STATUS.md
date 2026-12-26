# PianoLes – projectstatus

## Roadmap op prioriteit

Leg oefenactiviteiten en resultaten als eerste vast. Zonder die gegevens kun je eerdere pogingen achteraf niet reconstrueren. Een bestaand persoonlijk record kan behouden blijven, maar geeft geen volledige oefengeschiedenis.

### P0 – Oefengeschiedenis vastleggen

- [x] Bewaar oefenactiviteiten en resultaten lokaal vanaf de eerste poging op web en native Android. Leg per sessie datum en actieve oefentijd vast. Leg per poging vast welk stuk of fragment, tempo, handmodus, oefenstand en invoer zijn gebruikt, en of de poging is afgerond of afgebroken. Bewaar de beschikbare score en het aantal beoordeelde aanslagen.
- [x] Bewaar de beschikbare timinggegevens en aantallen vroege, late, gemiste en extra aanslagen bij de poging. Leg waar mogelijk vast bij welke maat of overgang ze horen, zodat latere analyses patronen kunnen tonen. Bewaar hiervoor geen microfoonopnamen.

### P1 – Voortgang terugzien en gericht oefenen

- [x] Toon in **Oefengegevens** via het grafiekicoon naast **Menu** een lokale scoregrafiek per vergelijkbare oefenvariant met historische pogingen en een recordmarkering. Toon ook timing, oefenactiviteit, foutpercentages en medailles. Vergelijk met een paar dagen eerder op basis van vergelijkbare pogingen. Signaleer dalende foutpercentages en toon welke maten of overgangen nog vaak problemen geven.
- [x] Exporteer en importeer oefengeschiedenis via **Oefengegevens** via het grafiekicoon naast **Menu** op web en native Android. Het JSON-bestand bevat sessies, pogingen, scores, timing en persoonlijke records. Import toont vooraf het aantal pogingen en records en behoudt per oefenvariant de hoogste score.
- [x] Breid back-up en herstel op web en Android uit met instellingen, rondleidingstatus en optioneel eigen muziek. Toon vóór herstel welke gegevens worden teruggezet. Bereken speelniveau en medailles opnieuw uit de herstelde gegevens.
- [x] Toon verdiende badges in een raster via **Oefengegevens → Badges** op web en Android. Neem badges, afgeronde pianolessen en opgeslagen lesstappen mee in back-ups. Voeg ze bij herstel samen met de bestaande verzameling en behoud verder gevorderde lesstappen.
- [x] Laat de leerling op web en Android zelf een begin- en eindmaat kiezen met behoud van de gekozen handmodus. De keuze staat als **Eigen fragment** bij de oefenfrasen van elk catalogusstuk en werkt met vallende noten en bladmuziek.
- [x] Laat een gekozen fragment op web en Android automatisch herhalen. Elke ronde telt als een eigen poging en de vorige score blijft in beeld. Doorspelen op tempo stopt na een ronde zonder gespeelde noten.
- [x] Open vanuit **Oefengegevens** een terugkerend lastige overgang in een volledig catalogusstuk. Oefen twee maten met aanloop en kies daarna een herkansing met dezelfde instellingen als de eerdere pogingen.
- [x] Bied op web en Android vóór het oefenen een korte invoercheck aan via **Menu → Invoer controleren**. Laat de leerling enkele noten aanslaan, toon wat de app via de microfoon of USB-MIDI herkent en geef zo nodig aanwijzingen voor de microfoonplaatsing of MIDI-verbinding.

### P2 – Persoonlijke begeleiding en nieuwe oefenvormen

- [ ] Leg op web en Android per poging vast of de leerling vallende noten of bladmuziek gebruikte en welke hulp aanstond, zoals nootnamen en vingerzetting. Neem deze gegevens mee in back-ups. Voeg bij **Afspeelsnelheid** 60%, 70%, 80% en 90% toe.
- [x] Stel op web en Android een korte oefening voor op basis van terugkerende fouten bij de eerste twee aanslagmomenten van een maat. Toon de tellingen voor eerdere en recente vergelijkbare pogingen en laat de leerling het voorgestelde tempo aanpassen.
- [ ] Breid adaptieve voorstellen uit naar andere patronen, oefenfrasen en wijzigingen in handmodus.
- [ ] Bied een dagelijks oefenblokje van ongeveer vijf minuten aan. Wissel een passage die een paar dagen eerder goed ging af met een overgang die nog lastig is en een stukje uit het huidige of een nieuw stuk. Sluit af met een korte terugblik waarin de leerling eerst zelf kiest wat het lastigst was.
- [ ] Stel bij passages die een paar keer goed gaan stap voor stap minder hulp voor, bijvoorbeeld eerst zonder nootnamen, dan met minder vingerzetting en daarna vanaf bladmuziek. Sluit af met een poging zonder hulp. Laat de leerling de aanwijzingen direct weer aanzetten.
- [ ] Bied op web en Android de vervolglessen **Ritme en klank** aan, les 29 tot en met 33: zestienden en triolen, tellen in 6/8, opmaat en syncope, het rechterpedaal, en de melodie boven de begeleiding laten uitkomen. Laat pedaal en balans eerst op gehoor en met een zelfcheck beoordelen.
- [ ] Bied op web en Android twee losse lessen **Slim oefenen** aan, beschikbaar na les 10: een stuk bekijken voordat je begint, en oefenen met een plan. Behoud de nummers en badges van de bestaande lessen.
- [x] Beloon op web en Android het eerste volledige catalogusstuk, spelen in de maat, drie toonladders met beide handen afzonderlijk, minder gemiste aanslagen in een passage en het halen van het oorspronkelijke tempo. Ken deze vijf badges ook toe op basis van bestaand of hersteld oefenbewijs.
- [x] Beloon op web en Android een eerste volledig catalogusstuk met beide handen, vijf verschillende stukken, een geslaagde terugkeer na zeven dagen, het verbinden van aangrenzende frasen en een poging op tempo zonder gemiste of extra aanslagen. Gebruik ook eerder lokaal of hersteld oefenbewijs.
- [x] Bied via **Menu → Pianolessen** op web en Android drie introductielessen aan. Begin met een geïllustreerde zelfcheck voor houding, vind de C en speel op vier tellen, en speel een eerste melodie met optionele vingerzetting. Bewaar de lesvoortgang lokaal.
- [x] Breid Pianolessen op web en Android uit tot tien beginnerslessen met puls en rusten, noten lezen, linkerhand, articulatie, vijfvingerpositie, handwisseling en samenspel. Verdien Van blad in les 8 en Twee handen in les 10 met een beoordeelde speelpoging.
- [x] Bouw in Pianolessen op web en Android op van vallende noten naar het herkennen van C, D en E op de notenbalk. Herlees in les 5 een bekende melodie met optionele nootnamen en oefen F en G en een geschreven rust in les 8 vóór de leesproef.
- [x] Bied op web en Android tien vervolglessen **Muziek lezen** aan. Oefen beide sleutels, ritme, rusten, voortekens, overbindingen, herhalingen en speelaanwijzingen. Beloon drie leesmijlpalen en laat de eindles in beide sleutels afleggen.
- [x] Bied op web en Android acht vervolglessen **Muziek begrijpen** aan, les 21 tot en met 28: hele en halve stappen, een toonladder spelen, afstanden herkennen, de grondtoon en toonsoort, drieklanken, majeur en mineur, omkeringen en een melodie begeleiden. Laat de leerling in reeksen korte opdrachten toetsen aantikken, notenbeelden lezen en klanken vergelijken, met directe uitleg bij een fout. Rond af met de badge **Muziek begrijpen**.
- [ ] Controleer de lessen 21 tot en met 28 op een Android-toestel, met een echte piano via de microfoon en met een USB-MIDI-klavier. De Android-code is tot nu toe alleen gecompileerd.
- [x] Bied **Muziektekens** boven **Over** als offline naslagkaart aan. Toon tijdens lesoefeningen ook een muzieknooticoon naast de lesuitleg. Pauzeer de oefening bij openen. Wijs op de kaart in de rondleiding en bij de eerste notenleesles. Meld de vervolglessen eenmaal aan terugkerende gebruikers.
- [x] Toon in **Oefengegevens → Badges** waarom een badge is verdiend en welk nummer erbij hoort wanneer de beschikbare gegevens dat eenduidig aantonen.
- [x] Toon na drie mislukte afgeronde pogingen bij dezelfde eindopdracht een gerichte hint en geef de keuze tussen de aanbevolen lesstap en opnieuw proberen.
- [x] Toon op elke lesknop één hoogste medaille per oefening links van de vaste plek voor het vinkje. Onthul elke badge pas na het behalen ervan en toon voordien een anonieme plek in het badgeoverzicht. Toon alleen scores van minstens 50% in **Records en medailles**.
- [x] Toon nieuw verdiende badges als schuine, licht overlappende stickers over het resultaatvenster. Bundel badges uit eerdere oefeningen in één melding bij Oefengegevens.
- [x] Bied onder **Beginner** toonladders in C, G en F majeur aan over één octaaf, één hand tegelijk, met oefenfrasen en optionele vingerzetting op web en Android.
- [x] Toon op web en Android optionele vingerzetting boven de toetsen in de weergave met vallende noten en bij de geschreven noten in bladmuziek voor de oefenpartijen van 37 stukken en oefeningen verspreid over **Beginner**, **Makkelijk** en **Moeilijk**.
- [ ] Laat de bestaande vingerzettingsvoorstellen per oefenpartij en hand beoordelen op speelbaarheid, logische overgangen en leerwaarde.
- [x] Bied op web en Android een hoorbaar metronoomspoor voor catalogusstukken. Het staat standaard uit en heeft een eigen dempknop en volumeregeling.
- [x] Bied op web en Android een stille visuele maatpuls voor catalogusstukken, ook als de microfoon meeluistert. De gouden maatpuls toont de tel naast de oefenfeedback, ook tijdens het aftellen vanaf tel één en de aanloop naar de eerste noot. De maatpuls staat standaard uit en is via **Menu** in- en uit te schakelen.
- [x] Ondersteun een digitaal klavier via USB-MIDI als live invoer op native Android en in browsers die Web MIDI ondersteunen.

- [x] Voeg zes originele stukken voor één hand toe onder **Makkelijk**, elk met vaste tempo-instelling, twee oefenfrasen en optionele vingerzetting.
- [x] Herijk de moeilijkheid van de catalogus op origineel tempo aan de hand van ritme, sprongen, gelijktijdige noten en handcoördinatie.

### P3 – Verdieping

- [ ] Bied optionele vingerzetting aan voor catalogusstukken die nog geen vingerzetting hebben, afgestemd op de gekozen oefenpartij en handmodus.

- [ ] Bied een optionele nulmeting aan met korte opdrachten voor nootnauwkeurigheid, ritme en tweehandscoördinatie. Gebruik de uitkomst als voorlopige niveau-inschatting om passende oefeningen voor te stellen. Wie de meting overslaat kan op beginnersniveau starten.
- [x] Toon **Je speelniveau** bovenaan **Oefengegevens** op web en Android. Gebruik vijf spelerstitels, licht de inschatting toe en reserveer **Expert** voor volledige uitvoeringen. Toon ook herhaalde oefenresultaten op een hoger niveau als aanvulling op een aangetoonde prestatie.
- [ ] Kalibreer de drempels voor de speelniveaukaart met uiteenlopende echte oefenhistorieën, waaronder MIDI, microfoon, schermklavier en verschillende oefenstanden.
- [ ] Verhoog het tempo optioneel automatisch na meerdere beheerste herhalingen op hetzelfde tempo. Laat de leerling het vorige tempo terugzetten.
- [ ] Oefen aangrenzende fragmenten samen zodra ze afzonderlijk goed gaan, met extra aandacht voor de overgang.
- [ ] Maak van een terugkerend foutpatroon een korte oefening, bijvoorbeeld twee noten uit een lastige sprong. Laat de leerling die beweging daarna opnieuw in het fragment spelen.
- [ ] Bied losse oefeningen aan voor van blad spelen met onbekende fragmenten, ritme op één toets, gehoortraining en voor meer toonladders en arpeggio’s.

## Android-onderhoud

- [ ] Vervang verouderde Android-API-aanroepen voor de terugknop, schermindeling, toegankelijkheid en MIDI. Controleer het gedrag op de oudste ondersteunde en een recente Android-versie.
- [ ] Test een schone installatie via Google Play op Android 8.0 en Android 16. Controleer schermindeling, microfoontoestemming, offline oefenen, import en export. [Buildconfiguratie](../app/build.gradle)
- [ ] Controleer bij updates de [doel-API-eisen](https://support.google.com/googleplay/android-developer/answer/11926878), de privacylink, de [verklaring over gegevensveiligheid](https://support.google.com/googleplay/android-developer/answer/10787469), de doelgroep en de inhoudsclassificatie. Houd rekening met microfoongebruik en het [Families-beleid](https://support.google.com/googleplay/android-developer/answer/9893335) als kinderen tot de doelgroep behoren.
- [ ] Controleer voor de gekozen distributielanden de rechten op de concrete muziekbronnen en controleer de credits en licenties in de releasebundel. Zorg dat gebruikers de rechten op de meegeleverde CC BY- en CC BY-SA-partituren kunnen uitoefenen, ook met eventuele Play-beveiliging. Beoordeel een aparte onbeveiligde download van de meegeleverde partituren met credits en licenties als extra voorziening. [Muziekbronnen en licenties](../README.nl.md#muziekbronnen) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/legalcode)

## Platformuitbreiding

- [ ] Maak een versie van PianoLes voor iPhone en iPad (iOS en iPadOS).

## Ontwerpnotities bij openstaande ideeën

### Vingerzetting als oefenhulp

Zet **Vingerzetting oefenen** aan of uit in de frasekiezer. Via **Menu → Vingerzetting oefenen** kies je ook voor het hele stuk **Uit**, **Sleutelmomenten** of **Alle cijfers**. De cijfers verschijnen tijdens het oefenen en blijven zichtbaar bij pauze. Bij reset en na afloop verdwijnen ze. Kies een oefenfrase en begin zo mogelijk met één hand. Gebruik **Gewoon oefenen** om elke aanslag op eigen tempo te spelen. Herhaal de frase met minder cijfers en speel daarna op tempo. Bij beide handen loopt de nummering van 1 voor de duim tot 5 voor de pink.

De drie toonladders volgen hun bestaande gecontroleerde reeksen. De overige stukken hebben voorstellen per aanslag in de oefenarrangementen. Neem bij de muzikale beoordeling ook de noten vóór en na een positiewissel mee. Controleer of herhaalde noten, sprongen en zwarte toetsen met een ontspannen hand speelbaar zijn. Bekijk bij een tweehandsfrase ook de handen afzonderlijk. De reeks in de volledige uitvoering kan afwijken van de oefenpartij.

PianoLes beoordeelt de herkende aanslagen en timing via de bestaande feedback. De gebruikte vinger blijft een zelfcontrole. Korte techniekenoefeningen rond één beweging kunnen later de bestaande oefenfrasen aanvullen.

## Gerealiseerd – Publicatie op Google Play

- [x] Vanaf 0.27.3 optimaliseert en obfusceert R8 de code voor Google Play. De DEX-code is 34,5% kleiner dan in 0.27.2. De build controleert de optimalisatie, de gedeelde bestanden en de ingesloten mapping voor crashrapporten. Het ondertekeningsscript archiveert de mapping lokaal. Bij de upload van 0.27.3 verscheen de eerdere waarschuwing in Play Console niet meer.
- [x] PianoLes 0.27.2 is uitgebracht op Google Play. De lokale Android App Bundle voor `nl.pianoles` is gecontroleerd op versiecode `2700299` en ondertekening met de uploadsleutel `pianoles-upload`. [Lokaal bouwen](../README.nl.md#bouwen-voor-google-play)
- [x] Overstap van de losse APK naar Google Play via back-up en herstel. Maak via **Oefengegevens → Exporteren** een back-up en controleer of het JSON-bestand buiten de app is opgeslagen. Verwijder dan pas PianoLes en installeer de app via Google Play. Selecteer de back-up via **Oefengegevens → Importbestand kiezen** en tik op **Importeren**.
- [x] Werk de Android-toolchain en de buildconfiguratie bij naar SDK 36. Voorzie afzonderlijke builds voor Google Play en directe APK-distributie. Voeg een lokaal script voor de ondertekende Play-bundel en een generator voor het openbare privacybeleid in vijf talen toe. [Bouwen voor Google Play](../README.nl.md#bouwen-voor-google-play)
- [x] Verwijder in 0.19.4 het offline activatieproces uit beide Android-builds en verwijder de registratie-interface en sleutelgenerator.
- [x] Publiceer het privacybeleid via HTTPS in vijf talen en link ernaar vanuit **Over** op web en Android. [Privacybeleid](https://azalin1975.github.io/pianoles-public/privacy/)
- [x] Bereid het pictogram, de functieafbeelding en schermafbeeldingen voor de winkelvermelding voor. [Winkelmateriaal](../store/google-play/)

## Afgeronde verbeteringen in 0.19.0

- [x] Ondersteun Nederlands, Engels, Frans, Spaans en Duits op web en native Android. Via **Menu → Taal** kan de gebruiker een taal kiezen of de systeemtaal volgen, op web de browsertaal. Voor andere systeem- of browsertalen gebruikt PianoLes Engels.
- [x] Toon de titel en het specifieke oefendoel van elke oefenfrase in de gekozen taal. Herken ook de Nederlandse teksten uit oudere partituren met behoud van noten en timing.
- [x] Maak de Engelse appteksten natuurlijker. Gebruik bijvoorbeeld **Backing track** voor de volumeregeling van de begeleiding en **Timing so far** voor de tussentijdse analyse.
- [x] Houd het menulabel gelijk bij openen en sluiten in alle vijf talen. Geef de taalkeuze op web in portretmodus ruimte tot het oefenscherm en verbeter op Android de afstanden bij **Invoer voor oefenen** en **Oefenstand**.
- [x] Verwijder het iOS-project en de bijbehorende bouwinstructies. PianoLes wordt voorlopig ontwikkeld voor web en native Android.
