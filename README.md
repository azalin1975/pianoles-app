# PianoLes

**English** · [Nederlands](README.nl.md)

PianoLes helps you practise the piano offline with falling notes. Play an acoustic or digital piano through the microphone, or practise with several fingers on the on-screen keyboard.

- **Play or listen.** Choose from 77 pieces at five levels and beginner exercises in C, G and F major, or import your own MP3, WAV and MIDI files into your local library.
- **Practise your way.** Play with one hand, two hands or all notes. For suitable pieces, choose a guided practice section, let bars of your choice repeat automatically and set the tempo from 0.25x to 2.5x.
- **Read from sheet music.** All library pieces and scale exercises have sheet music for their practice parts and available sections. Choose the display in Menu. The reading line follows the exercise. In both displays, notes played on time light up gold for as long as you hold them within their duration.
- **Choose how the piece moves on.** In **Guided practice**, PianoLes waits for the right keys. In **Play at tempo**, the piece keeps going. An optional countdown gives you time before the notes start to fall.
- **Review your timing.** Pause for an interim analysis, or play the piece to the end for your final analysis, score and any medal.
- **Adjust the keyboard and sound.** Show note names, give the practice keys more space, and set the volume of your own part and the backing track separately, or mute them.
- **Use the app in portrait or landscape.** Your preferences are saved locally. On Android, the screen stays on while you practise.

## Availability

| Platform | How to start |
| --- | --- |
| Android 8.0 and later | Native app. Download the latest published Android APK from [GitHub Releases](https://github.com/azalin1975/pianoles-app/releases/latest). |
| Browser | [Start PianoLes](https://azalin1975.github.io/pianoles-public/app/) or use the [local web preview](#web-preview-and-tests). |

Under **Menu → Language** you can choose Dutch, English, French, Spanish, German or the system language. By default, the web version follows the browser language and Android follows the system language. If a language is not supported, PianoLes uses English.

## Practising and listening

1. Open **Menu** and choose a **Practice piece**. Under **How you play**, choose **Microphone** or **On-screen keyboard**. With the on-screen keyboard, you can practise silently and with headphones. With **Microphone** or **MIDI**, choose **Check your input** first to see which notes PianoLes recognises. You get hints if no notes or unclear notes come in.
2. Choose **Guided practice** or **Play at tempo**. **Countdown before practice** is on by default. After 3–2–1, the notes start falling from the top.
3. Tap **Start practice** or **Play in time**. Press a key when the note reaches the line above the keyboard. Hold down the requested keys of a chord at the same time.
4. Tap **Pause** for an interim analysis. Close it with **OK** and choose **Resume practice** to continue the same attempt. At the end you see your score, any medal and the final analysis. The analysis shows early, late, missed and extra notes, with examples for each note. With the microphone this is an estimate, especially for chords.
5. Use **Listen** for the full performance without input, or **Restart** to return to the start of the piece or section. In landscape, these buttons are in the top bar.

### Pieces, hands and your own audio

The library contains 83 pieces and exercises. **Beginner** has six scale exercises and three well-known melodies. **Easy** offers ten pieces with a manageable practice part at the original tempo. The other pieces are divided into **Difficult** (30), **Advanced** (25) and **Extra difficult** (9). The levels take into account rhythm, tempo, leaps, simultaneous notes and hand coordination. With **All notes**, the part you play can be harder than the practice part.

- **1 hand** uses the practice melody. **2 hands** is available for 49 pieces. Pink marks the left hand and light purple the right hand. With **All notes** you also play the accompaniment.
- **Practice sections** are available for all 37 pieces and exercises with fingering. In a two-hand arrangement, you can practise the right hand, the left hand or both hands for each section. In a one-hand arrangement, you practise the available part.
- With **Your own passage**, at the bottom of the same list, you choose the first and last bar yourself for any library piece. The selected hand mode still applies. With **Repeat automatically**, the passage starts again after each round until you tap **Pause**. You see the round number and the score of the previous round. In **Play at tempo**, repeating stops after a round in which you play nothing.
- **Import audio** is in **Choose a piece**. PianoLes uses the MIME type of the file and keeps the original files locally. **My music** shows the file name with the type MP3, WAV or MIDI, also after you reopen the app. For WAV and MP3, melody recognition works best with one note at a time. Standard MIDI files of type 0 and 1 are played with a piano sound and can also contain chords.

### Tempo, sound and display

- **Playback speed** offers 0.25x, 0.5x, 1x (default), 1.5x, 2x and 2.5x.
- **Your part** and **Backing track** each have a volume slider and a mute button. Backing notes are half visible at full volume and disappear when the backing track is muted. In **Play at tempo** with the microphone, the app stays silent so that it does not pick up its own sound.
- Under **Menu → Visual aids**, you choose separately whether to use the countdown, note names, the glow on the next note, highlighting when you press and hold a key, focus on practice notes, the beat indicator and fingering. The switch at the top turns them all on or off. Fingering is shown for pieces and practice parts that have it.
- PianoLes saves your preferences locally, processes imported audio on the device and does not keep microphone recordings. The settings menu is closed each time the app starts. **Music sources**, **How practice works** and **About** open information windows with a fixed **OK** button. The content can scroll when space is limited.

## How practice works

### Find the right keys, then keep time

Use **Listen** to hear where musical phrases start and end, which notes are held, and how the melody fits with the bass. In **Guided practice**, you can then work out which keys to play and in what order. The app waits at a difficult note so you can try it again right away. In **Play at tempo**, the timeline keeps moving. You practise keeping your place and staying in time, even if you miss a note along the way.

You can slow the tempo to make a passage manageable and raise it step by step later. Choose one specific focus per attempt, such as a leap, a chord or even short notes. Research with advanced piano students found a link between accuracy during practice and the quality of their performance the next day. A separate experiment with beginners showed that varying the practice tempo can affect how movements are learned, while the effects on timing in that experiment were small. These studies support the design choice to practise movement and timing separately. They did not test PianoLes itself. [Duke, Simmons & Cash (2009)](https://doi.org/10.1177/0022429408328851) · [Caramiaux et al. (2018)](https://doi.org/10.1371/journal.pone.0193580)

### How the app chooses practice notes

For library pieces, the practice notes are fixed in the arrangement. PianoLes selects them based on the piece, the hand mode and the chosen section. The score of an earlier attempt does not change that selection.

| Choice | Which notes you play | Learning goal |
| --- | --- | --- |
| **1 hand** | The saved practice melody. | Learn the melody you hear and the order of the keys with one hand first. |
| **2 hands** | The saved left-hand and right-hand parts. One hand may also rest at a given point. | Add a bass line or another second part and practise coordinating both hands. |
| **All notes** | The notes of the performance, grouped when they start almost together. | Play the other voices and chords in the available performance as well. |
| **Practice sections** | A fixed passage with its own learning goal. In a two-hand arrangement, you choose right, left or both hands. | Work on a short musical phrase or movement. In a two-hand arrangement, put the hands together once you can play the parts separately. |

For example, the first section of *Frère Jacques* starts with **C–D–E–C**. The goal is to practise that movement with a relaxed hand. In the two-hand version, the first C is played with a G in the left hand. This lets you learn the melody first and then practise starting both notes together. You can find this choice in the [score data for Frère Jacques](app/src/main/assets/songs/vader-jacob.json). The [structure of the score data](#maintaining-the-music-library) describes how other pieces are built.

For **imported audio**, PianoLes tries to extract a single melody line from the sound. A clear recording with one note at a time is easier to recognise. The app does not derive separate left-hand and right-hand parts from it.

### What the feedback can tell you

The **countdown** gives you time to get your hands ready. The falling bar shows which key to press and when. Its length helps you tell short notes from long ones. **Note names** help you find pitches. **Focus on practice notes** gives the relevant range more space on the on-screen keyboard. You can also turn off note names and focus to practise with less visual help.

Use the **timing analysis** to choose what to practise next. If a note is late every time, for example, that is a reason to practise the transition into it more slowly. The analysis compares your notes with the selected performance and speed. The microphone estimates pitch and timing from sound, especially for chords. The app assesses the notes you play. It does not score fingering, pedalling or musical expression.

## Development

Place the esbuild **0.28.2** executable for your platform at `.pianoles-local/tools/esbuild/esbuild` and make it executable. The web preview generates one minified bundle, `app.min.js`, from the modules in `app/src/main/web/`. The source code and local scores are tracked in Git.

The other project documents, including [AGENTS.md](AGENTS.md) and the files in [docs](docs), are in Dutch.

### Translations

Web and native Android use the same offline [language files](app/src/main/assets/languages). Use [`en.json`](app/src/main/assets/languages/en.json) as the reference for the keys and [`nl.json`](app/src/main/assets/languages/nl.json) to check the original meaning.

#### Adding a language

1. Choose a lowercase code for the language, for example `it` for Italian. Copy `en.json` to `it.json` and translate all values. Keep the keys, **PianoLes**, the formatting, and the source and licence links. Leave placeholders such as `{1}` and `{2}` intact. Reorder them where needed so that the sentence reads naturally.
2. Add `language_it` with the value `Italiano` to all language files, including the new one. The language menu shows each name in its own language.
3. Import `it.json` in [`translations.js`](app/src/main/web/translations.js) and add the file to `dictionaries` under the code `it`. In [`index.html`](app/src/main/assets/index.html), add an option to `languageDialog` with `data-language="it"` and `data-message="language_it"`.
4. Put `it` in the same position in `SUPPORTED_LANGUAGES` in [`Translations.java`](app/src/main/java/nl/pianoles/Translations.java). Android uses this list for the language menu and includes the JSON files in the app automatically.
5. Add the code to the catalogue check in [`translations.test.cjs`](tests/unit/translations.test.cjs), and add an assertion that a regional variant such as `it-IT` resolves to `it`. For the English fallback test, use a language that is not supported yet. Also add a scenario to [the browser test](tests/integration/browser.test.cjs). In the web preview, check the language menu, that the choice survives a reload, and the automatic choice in a new session. On Android, check that the language file loads offline. On both platforms, go through the menu, the tour, the practice sections and a practice result.

#### Maintaining texts and practice sections

Add every new text to all language files under the same English key. Web uses `text()` or a `data-message` attribute. Android uses `Translations.text()`. Translate buttons, messages and practice tips in context, and use the same terms in the tour and the menu.

For each practice section, translate both the title and the specific practice goal. The score refers to the matching keys, for example `phrase_vader_jacob_2_title` and `phrase_vader_jacob_2_goal`. When you change a text, keep the catalogue ID, the order of the sections and their start and end points intact. Older scores are matched to a translation when their Dutch text equals the value in `nl.json` at the same section position. If you change that Dutch reference text, update the recognition of older scores as well.

The shared [music sources template](app/src/main/shared/music-sources.html) holds the source links and licences. For translated descriptions, refer to a key with `{{key}}` or `{{key|value}}`.

### Visual beat indicator

Turn on **Menu → Visual beat indicator** to see a gold diamond next to the practice feedback for library pieces. The white number shows the beat, the edge fills as the bar progresses and a larger diamond marks beat one. Each beat gets a short glow. With the beat indicator or the click track on, the countdown starts on beat one. Both follow the same tempo and keep counting during the lead-in to the first note. Without a countdown, the lead-in itself starts on beat one. With reduced motion, progress jumps from beat to beat and the glow is left out. The setting is off by default, also works when you practise with the microphone, and is independent of the audible metronome. In **Guided practice**, the beat indicator waits for the next note to be played.

### Backup and restore

Open **Practice data** with the chart icon next to **Menu**. Choose **Export** to save a JSON backup of your practice history, timing, personal bests and settings. The backup includes your language, tour status, practice and display preferences, mixer and last selected piece. Tick **Include my music** to include your imported MP3, WAV and MIDI files. Together, those files can be up to 16 MiB. The complete JSON file can be up to 24 MiB.

On web or Android, choose **Choose a file to import**. PianoLes checks the file and shows what you are about to restore before you confirm. New attempts and music are added, existing attempts are kept, and the highest record for each variant stays in place. Settings from a complete backup replace the current settings. The last selected piece is restored as soon as it is available. Older history backups can still be imported. The playing level and the medals follow from the restored practice data. Microphone recordings and microphone permission are handled separately by the app or the platform and are not part of the backup file.

### Your playing level

At the top of **Practice data** is an estimate based on your complete local practice history. The card uses the titles **Beginner**, **Basic level**, **Intermediate player**, **Advanced player** and **Expert**. It indicates whether the estimate is based on a first result, repeated practice results or complete performances. If you repeatedly practise at a higher level, the card shows this next to the level you have demonstrated. The title **Expert** requires complete performances at the highest library level.

**How does PianoLes estimate my level?** explains which attempts can count. Your own music without a known library difficulty and separate records without practice history carry no weight.

The provisional thresholds for both platforms are in `app/src/main/assets/practice-level-rules.json`. Repeats count as evidence over several days, while each catalogue ID counts only once towards variety across pieces. Day boundaries are in UTC, so that the same imported history gives the same result on web and Android. The app recalculates the card from the restored practice history. No separate rank is stored.

### Reviewing fingerings

Open a piece or exercise with fingering and choose a practice section. Turn on **Practise fingering** in the section picker and choose **Apply**. For the whole piece, you can also turn on fingering under **Menu → Practise fingering**. Review the suggested fingers on the keyboard and check the numbers on the sheet music as well. Repeat with **Key moments** and then with **Off**. Record comments per piece, section or bar, practice part, hand and note. Note which alternative finger makes the transition before and after it easier. The scales use their existing sequences. The other sequences are precomputed suggestions for review, made for the PianoLes practice parts.

The optional `fingering` in a score contains one character per triplet of the corresponding practice part. `targets` follows the single-line practice part. `left` and `right` follow the rows of `handTargets`. Use `1`–`5` for the fingers, `A`–`E` for the same fingers at key moments, and `0` where there is no note or no suggestion. When you make changes, check the whole piece and the extracted practice section on both platforms. If you change onsets or the order of the part, the fingers must be realigned with the right notes.

### Web preview and tests

```bash
./scripts/preview-web.sh
node --experimental-test-isolation=none --test tests/unit/*.test.cjs
```

Open [the web preview](http://127.0.0.1:8000/). The script rebuilds the JavaScript bundle when files change. Pass a port as the first argument to start the preview on a different port. To run the tests, use a recent Node.js version that supports loading ES modules from CommonJS.

### Public web app on GitHub Pages

The web app lives under `/pianoles-public/app/`. GitHub Pages serves the complete static package directly, without the Jekyll layout or the visitor statistics of the information pages. The browser downloads the files on the first visit. **Menu → About** reports when offline practice is available. You can then add the app to the home screen from the browser menu if you like. The browser may clear local storage, so export a backup regularly. The web app does not sync with Android automatically.

Use Python 3.10 or later with Pillow, the local esbuild and a checkout of the public site on its own working branch. Replace the example path with the actual website directory. If the credits have changed, regenerate the music sources first. Update the dates of any information pages you changed. The export manages the date of `app/index.html` itself.

```bash
site=/path/to/pianoles-public
python3 scripts/render-public-music-sources.py "$site" --check
python3 scripts/export-web.py "$site" --preview
python3 scripts/export-web.py "$site" --preview --check
node tests/check-public-web.cjs "$site"
```

Repeat the two export commands without `--preview` from the clean, merged release directory before you submit the website commit for approval. Check the diff and `app/release.json`. A trial export is marked `preview` and must never be part of the public commit. The export stops when it finds unknown files. Check those by hand for outdated or unintended content.

`scripts/web-assets.txt` lists the lesson files, styles and fonts that may be included. The catalogue determines which scores are shipped. Every public score contains the source links and the five translated credits under `musicCredits`, including adaptations and licence details. The music licences are separate from the app code. The service worker checks the SHA-256 of all files before the new version becomes available. An update waits until the old app windows are closed. User data is kept outside this cache.

### Integration tests

GitHub Actions also runs the browser and Java integration tests. To run them locally, you need Node.js 24, npm and a JDK with `java` and `javac` on your path. Install the test tools outside the source files:

```bash
test_tools="$(mktemp -d)"
npm install --prefix "$test_tools" --no-save esbuild@0.28.2 playwright-core@1.57.0
"$test_tools/node_modules/.bin/playwright-core" install chromium
NODE_PATH="$test_tools/node_modules" PIANOLES_ESBUILD="$test_tools/node_modules/.bin/esbuild" \
  node --experimental-test-isolation=none --test tests/integration/*.test.cjs
```

The tests use a local Chromium browser and a simulated Android recorder. The real microphone, permission dialog and file picker still need a test on a device.

### Building for Android

The native APK reads the version from `VERSION` and packages the shared catalogue and scores. Android does not use a JavaScript bundle or WebView for this. The native settings are saved as soon as you change them. Preferences from the hybrid WebView version are not carried over.

The local build uses JDK 17, Gradle 8.11.1, Android Gradle Plugin 8.9.2, Android SDK 36 and Build Tools 35.0.0. The APK script also uses Build Tools 34.0.0 for the existing APK verification. The project has no Gradle Wrapper. The expected local paths are in the [build script](scripts/build-android-apk.sh). For the offline build, make sure the Gradle dependencies are in the local cache.

```bash
./scripts/build-android-apk.sh
```

Build from the committed source files with the existing `.pianoles-local/android-user/debug.keystore`. The script checks the APK signature and the version, and writes the APK to `dist/PianoLes-<version>-<commit-hash>.APK`, using twelve characters of the source commit. For an update, compare the signing certificate with that of the previous APK. Publish the file as a separate release asset with a version tag on the exact source commit. `.pianoles-local/` and built APKs stay out of Git. See [AGENTS.md](AGENTS.md) (in Dutch) for the development and release rules.

### Building for Google Play

Both Android builds open the lesson directly and use the package name `nl.pianoles`. Use `release` for the Play bundle and `debug` for the APK that is distributed directly. Before the first Play upload, record which certificate Play uses to sign the app. If it differs from the certificate of the existing APK, users must export their practice data before they remove that installation.

Keep the separate Play upload keystore locally as `.pianoles-local/play/upload.jks`. Use the alias of the upload key registered in Play Console. The script asks for the password locally, verifies the bundle signature and writes the signed AAB to `dist/`.

```bash
./scripts/build-google-play-bundle.sh <upload-key-alias>
```

The Play build uses R8 to remove unused code, optimise code and shorten names. Unused Android resources are removed as well. The debug build stays readable. The `:app:bundleRelease` task checks the R8 settings, the renamed classes, the embedded mapping file and the shared files in the AAB. The names of practice modes and section parts are preserved for existing records and backups.

After signing, the script stores the mapping file from the AAB in `.pianoles-local/play/mappings/<version>/<commit>/<sha256-of-mapping>/mapping.txt`. Keep a secure backup of it outside Git. To make crash reports readable with R8 Retrace, use the file that belongs to the bundle in question. The SHA-256 prevents a new build with a different mapping from overwriting the previous one.

For the public privacy URL, create an HTML page with your real publisher name and public privacy contact. The generator uses the five in-app translations of the privacy notice.

```bash
python3 scripts/render-play-privacy.py --publisher 'PianoLes' --email 'privacy@example.org' > /tmp/pianoles-privacy.html
```

Publish the page at a publicly accessible HTTPS URL and enter it in Play Console. The privacy text is also available offline in **Menu → About**. Use the [release checklist](docs/PROJECT_STATUS.md#gerealiseerd--publicatie-op-google-play) (in Dutch) for the other Play Console steps.

## Maintaining the music library

The [catalogue](app/src/main/assets/song-catalog.json) contains the title, composer, duration and support flags for each piece. Each stable ID refers to one local JSON file in [songs](app/src/main/assets/songs), which is loaded when the piece is selected. Keep the ID when a title changes, so that the saved music choice stays valid.

| Field | Fields per event |
| --- | --- |
| `targets` | Start time, duration, MIDI pitch |
| `playback` | Start time, duration, MIDI pitch, velocity |
| `handTargets` | Start time, left-hand MIDI pitch, right-hand MIDI pitch. Zero means a rest. |
| `practicePhrases` | Title, learning goal, start and end of the section |

Times and note durations are in hundredths of a second. Turn on `twoHands` and `hasPhrases` in the catalogue when the matching data is available. For new practice sections, check the section boundaries, the hand span and how melody and bass work together.

The sheet music is a derived practice edition. The bar and tempo grid follows the archived MIDI or MusicXML source and the app's tempo changes, repeats and excerpts. For the three PianoLes arrangements, the notation uses the PianoLes practice tempo. The script `python3 scripts/generate-sheet-music.py` updates the notation and checks for every practice part that all played notes appear in the score. The rhythm notation uses rounded values and simplified voice leading. The existing music credits and source licences also apply to this derived notation.

## Music sources

This list covers all included pieces and exercises. The licence applies to the performance, transcription or source edition listed. The library uses only sources whose published terms permit commercial reuse and the adaptations described.

PianoLes plays the note data using its own piano sound and derives a simplified melody and, where available, a two-hand part from it. The timing in the source is converted to hundredths of a second. Each entry says whether the piece is repeated, sped up or used as an excerpt.

### Licence terms

- **CC BY and CC BY-SA.** Commercial use is allowed under the terms of the licence version listed. Keep the creator, source, licence and any existing rights notices, and state the adaptation. Note data derived from BY-SA sources is offered under the same licence or a permitted compatible licence, with no extra restrictions on reuse. Each piece lists its source licence. [Source and terms](https://www.mutopiaproject.org/legal.html)
- **Public domain and CC0.** The source states public domain or offers its own contribution under CC0. The source, creator and adaptation remain listed here. The original status may vary by country. [Source and terms](https://creativecommons.org/publicdomain/zero/1.0/)

### Source archive and distribution

The local development archive is in `.pianoles-local/sources/` and stays out of Git. `manifest.json` links the catalogue ID to the stored source file, the source URL and the SHA-256 hash. The three local arrangements refer to the project scores. Keep a copy of the source archive in a separate backup location as well.

For these licences, Creative Commons does not require a public Git repository or your own mirror of all original MIDI files. When you distribute the music, do pass on the required credits and licences and let recipients reuse the distributed CC music data under those terms. For a paid release, a separate, unlocked download with the derived scores actually distributed, the credits and the licences is a practical way to make those rights visible. Only publish pieces there whose source licence has been sufficiently confirmed. A separate download does not replace the licence terms for the bundle itself. [CC BY-SA 3.0, full terms](https://creativecommons.org/licenses/by-sa/3.0/legalcode) · [Creative Commons FAQ](https://creativecommons.org/faq/)

### By piece

The same credits are available offline in **Menu → Music sources**. The [public music sources](https://azalin1975.github.io/pianoles-public/en/music-sources/) use the same template and the same five language files. When you add a piece or change a source, also update the [shared overview in the app](app/src/main/shared/music-sources.html).

When you change the template, the catalogue or the translations used, regenerate all five public pages in a local checkout of `pianoles-public`. Include the generated pages in the corresponding public pull request.

```bash
python3 scripts/render-public-music-sources.py ../pianoles-public
python3 scripts/render-public-music-sources.py ../pianoles-public --check
```

#### Beginner

| Piece and composer | Performance, transcription or arrangement | Source and licence | PianoLes adaptation |
| --- | --- | --- | --- |
| C major scale · right hand | PianoLes | [Score (JSON)](app/src/main/assets/songs/c-major-scale-right.json) | Original exercise over one octave at 60 beats per minute, with fingering for each practice section. |
| C major scale · left hand | PianoLes | [Score (JSON)](app/src/main/assets/songs/c-major-scale-left.json) | Original exercise over one octave at 60 beats per minute, with fingering for each practice section. |
| G major scale · right hand | PianoLes | [Score (JSON)](app/src/main/assets/songs/g-major-scale-right.json) | Original exercise over one octave at 60 beats per minute, with fingering for each practice section. |
| G major scale · left hand | PianoLes | [Score (JSON)](app/src/main/assets/songs/g-major-scale-left.json) | Original exercise over one octave at 60 beats per minute, with fingering for each practice section. |
| F major scale · right hand | PianoLes | [Score (JSON)](app/src/main/assets/songs/f-major-scale-right.json) | Original exercise over one octave at 60 beats per minute, with fingering for each practice section. |
| F major scale · left hand | PianoLes | [Score (JSON)](app/src/main/assets/songs/f-major-scale-left.json) | Original exercise over one octave at 60 beats per minute, with fingering for each practice section. |
| Twinkle, Twinkle, Little Star · Traditional | PianoLes, local melody and bass arrangement | [PianoLes score (JSON)](https://azalin1975.github.io/pianoles-public/scores/altijd-is-kortjakje-ziek.json) · Public domain for the historical melody. Original practice arrangement under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). | Project data and Git history. No external MIDI source recorded. Traditional melody, also known as Ah vous dirai-je, maman. Also used in piano lesson 28, with [chords by PianoLes](app/src/main/assets/intro/intro-theory-8.json). [Dutch Song Database (Nederlandse Liederenbank)](https://www.liederenbank.nl/resultaatlijst.php?actie=incipitnorm&kaart=1&lan=nl&limit=30&offset=0&zoek=3632) |
| Ode to Joy · Ludwig van Beethoven | PianoLes, local melody and bass arrangement | [PianoLes score (JSON)](https://azalin1975.github.io/pianoles-public/scores/ode-aan-de-vreugde.json) · Public domain for the historical melody. Original practice arrangement under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). | Project data and Git history. No external MIDI source recorded. Finale of Beethoven’s Ninth, Op. 125. Historical score from 1824. [Staatsbibliothek zu Berlin](https://staatsbibliothek-berlin.de/die-staatsbibliothek/abteilungen/musik/sammlungen/bestaende/l-van-beethoven-9-sinfonie/ueber-die-9-sinfonie/) |
| Frère Jacques · Traditional | PianoLes, local melody and bass arrangement | [PianoLes score (JSON)](https://azalin1975.github.io/pianoles-public/scores/vader-jacob.json) · Public domain for the historical melody. Original practice arrangement under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). | Project data and Git history. No external MIDI source recorded. Traditional round Frère Jacques, documented in print in La clé du Caveau (1811). [Historical scores](https://imslp.org/wiki/Fr%C3%A8re_Jacques_%28Rameau%2C_Jean-Philippe%29) |

#### Easy

| Piece and composer | Performance, transcription or arrangement | Source and licence | PianoLes adaptation |
| --- | --- | --- | --- |
| Canon in D · Johann Pachelbel | Jim Paterson (mfiles.co.uk), contribution to Mutopia published with permission · Mutopia-2009/09/07-1700 | [CanonInD.mid](https://www.mutopiaproject.org/ftp/PachelbelJ/CanonInD/CanonInD.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1700) · [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) | Licence on the official source page. Pitches and velocities match the MIDI, with repeats where applicable. Note count: 138 in the source, 138 in PianoLes. |
| Humming Song, Op. 68 No. 3 · Robert Schumann | Philippe Hézaine, Mutopia · Mutopia-2011/09/18-651 | [schumann-op68-03-chanson-fredonnee.mid](https://www.mutopiaproject.org/ftp/SchumannR/O68/schumann-op68-03-chanson-fredonnee/schumann-op68-03-chanson-fredonnee.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=651) · [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) | Complete source file at the original tempo. An easier practice part and a simplified two-hand arrangement. Derived note data is available under CC BY-SA 3.0. |
| Melody, Op. 68 No. 1 · Robert Schumann | Philippe Hézaine, Mutopia · Mutopia-2007/02/11-647 | [schumann-op68-01-melodie.mid](https://www.mutopiaproject.org/ftp/SchumannR/O68/schumann-op68-01-melodie/schumann-op68-01-melodie.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=647) · [CC BY-SA 2.5](https://creativecommons.org/licenses/by-sa/2.5/) | Complete source file at the original tempo. An easier practice part and a simplified two-hand arrangement. Derived note data is available under CC BY-SA 2.5. |
| Old French Song, Op. 39 No. 16 · Pyotr Ilyich Tchaikovsky | David McNamara, Mutopia · Schirmer, 1904, Mutopia-2015/11/27-2080 | [16OldFrenchSong.mid](https://www.mutopiaproject.org/ftp/TchaikovskyPI/O39/16OldFrenchSong/16OldFrenchSong.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=2080) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Licence on the official source page. Pitches and velocities match the MIDI, with repeats where applicable. Note count: 188 in the source, 376 in PianoLes. |
| Evening Walk · PianoLes | Original PianoLes composition | [Score (JSON)](app/src/main/assets/songs/avondwandeling.json) · Original PianoLes content | One note at a time with the right hand, 4/4 at 76 beats per minute, repeated and divided into two practice sections with fingering. |
| A New Day · PianoLes | Original PianoLes composition | [Score (JSON)](app/src/main/assets/songs/een-nieuwe-dag.json) · Original PianoLes content | One note at a time with the right hand, 4/4 at 84 beats per minute, repeated and divided into two practice sections with fingering. |
| Along the River · PianoLes | Original PianoLes composition | [Score (JSON)](app/src/main/assets/songs/langs-de-rivier.json) · Original PianoLes content | One note at a time with the left hand, 3/4 at 80 beats per minute, repeated and divided into two practice sections with fingering. |
| Light Rain · PianoLes | Original PianoLes composition | [Score (JSON)](app/src/main/assets/songs/lichte-regen.json) · Original PianoLes content | One note at a time with the right hand, 4/4 at 80 beats per minute, repeated and divided into two practice sections with fingering. |
| Music Box · PianoLes | Original PianoLes composition | [Score (JSON)](app/src/main/assets/songs/muziekdoosje.json) · Original PianoLes content | One note at a time with the right hand, 3/4 at 78 beats per minute, repeated and divided into two practice sections with fingering. |
| Take It Easy · PianoLes | Original PianoLes composition | [Score (JSON)](app/src/main/assets/songs/rustig-aan.json) · Original PianoLes content | One note at a time with the left hand, 4/4 at 72 beats per minute, repeated and divided into two practice sections with fingering. |

#### Difficult

| Piece and composer | Performance, transcription or arrangement | Source and licence | PianoLes adaptation |
| --- | --- | --- | --- |
| Air, BWV 1068 · Johann Sebastian Bach | Jeff Covey, Mutopia · Bach-Gesellschaft, Mutopia-2008/10/28-242 | [bach-air-score.mid in the official MIDI archive](https://www.mutopiaproject.org/ftp/BachJS/BWV1068/bach-air/bach-air-mids.zip) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=242) · [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) | Recreated from the official score file. PianoLes plays all four parts with a piano sound, rounds the timing to hundredths of a second, and uses the first violin part for one-hand practice. Note count: 516 in the source, 516 in PianoLes. The derived [note data](app/src/main/assets/songs/air-bwv-1068.json) is offered under CC BY-SA 3.0. The source edition is available without warranty. |
| Appassionata – Andante con moto · Ludwig van Beethoven | Andreas Scherer, Mutopia ·  · Mutopia-2014/03/28-288 | [LVB_Sonate_57_2.mid](https://www.mutopiaproject.org/ftp/BeethovenLv/O57/LVB_Sonate_57_2/LVB_Sonate_57_2.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=288) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source, with a simplified two-hand arrangement. 1492 notes in the playback version. |
| Arabesque, Op. 100 No. 2 · Friedrich Burgmüller | Bas Wassink, Mutopia · Mutopia-2013/01/12-203 | [25EF-02.mid](https://www.mutopiaproject.org/ftp/BurgmullerJFF/O100/25EF-02/25EF-02.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=203) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Complete source file at the original tempo. An easier practice part and a simplified two-hand arrangement. |
| Arietta, Op. 12 No. 1 · Edvard Grieg | midiviz, new transcription and MIDI · C.F. Peters/Ruthardt, Sibley 1802/22702, IMSLP 336077, compared with Horneman 1867 | [grieg_op12_1_arietta.mid](https://zz85.github.io/midiviz/midis/grieg_op12_1_arietta.mid) · [Source page](https://zz85.github.io/midiviz/midis/) · [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/) | CC0 is stated in the MIDI file itself and in the source index. PianoLes repeated the excerpt. The playback version preserves both overlapping B-flat notes at the transition from bar 16 to 17. Note count: 263 in the source, 526 in PianoLes. |
| Ave Maria, D 839 · Franz Schubert | Ph. Raynaud, Mutopia · C.F. Peters, volume I, Mutopia-2007/10/13-1054 | [SchubertF-D839_AveMaria.mid](https://www.mutopiaproject.org/ftp/SchubertF/D839/SchubertF-D839_AveMaria/SchubertF-D839_AveMaria.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1054) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Licence on the official source page. Pitches and velocities match the MIDI, with repeats where applicable. Note count: 2335 in the source, 2335 in PianoLes. |
| Pleading Child, Op. 15 No. 4 · Robert Schumann | Ying-Chun Liu, Mutopia ·  · Mutopia-2013/01/05-366 | [SchumannOp15No04.mid](https://www.mutopiaproject.org/ftp/SchumannR/O15/SchumannOp15No04/SchumannOp15No04.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=366) · [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) | Performance played 4 times with a short rest between repeats. A practice part based on the source. 888 notes in the playback version. |
| Clair de lune · Claude Debussy | Keith OHara, Mutopia ·  · Mutopia-2010/12/21-1778 | [debussy_Ste_Bergamesq_Clair.mid](https://www.mutopiaproject.org/ftp/DebussyC/L75/debussy_Ste_Bergamesq_Clair/debussy_Ste_Bergamesq_Clair.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1778) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Tempo increased to keep the complete piece within five minutes. A practice part based on the source, with a simplified two-hand arrangement. 1468 notes in the playback version. |
| The Merry Farmer, Op. 68 No. 10 · Robert Schumann | Philippe Hézaine, Mutopia ·  · Mutopia-2007/02/11-659 | [schumann-op68-10-gai-laboureur.mid](https://www.mutopiaproject.org/ftp/SchumannR/O68/schumann-op68-10-gai-laboureur/schumann-op68-10-gai-laboureur.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=659) · [CC BY-SA 2.5](https://creativecommons.org/licenses/by-sa/2.5/) | Performance played 3 times with a short rest between repeats. A practice part based on the source, with a simplified two-hand arrangement. 1056 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 2.5. |
| An Important Event, Op. 15 No. 6 · Robert Schumann | Ying-Chun Liu, Mutopia ·  · Mutopia-2013/01/05-374 | [SchumannOp15No06.mid](https://www.mutopiaproject.org/ftp/SchumannR/O15/SchumannOp15No06/SchumannOp15No06.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=374) · [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) | Performance played 4 times with a short rest between repeats. A practice part based on the source, with a simplified two-hand arrangement. 1760 notes in the playback version. |
| Für Elise · Ludwig van Beethoven | Stelios Samelis, Mutopia ·  · Mutopia-2015/08/18-931 | [fur_Elise_WoO59.mid](https://www.mutopiaproject.org/ftp/BeethovenLv/WoO59/fur_Elise_WoO59/fur_Elise_WoO59.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=931) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source, with a simplified two-hand arrangement. Tempo reduced to 80% of the source MIDI tempo. 905 notes in the playback version. |
| Gnossienne No. 1 · Erik Satie | © 2015 Knute Snortum, Mutopia · Éditions Salabert, Paris, 1913, Mutopia-2015/07/23-2035 | [no_1.mid](https://www.mutopiaproject.org/ftp/SatieE/Gnossienne/no_1/no_1.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=2035) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | Licence on the official source page. Pitches and velocities match the MIDI, with repeats where applicable. Note count: 832 in the source, 832 in PianoLes. |
| Gymnopédie No. 1 · Erik Satie | Evin Robertson, Mutopia · Dover Edition, Mutopia-2014/12/14-37 | [gymnopedie_1.mid](https://www.mutopiaproject.org/ftp/SatieE/gymnopedie_1/gymnopedie_1.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=37) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Licence on the official source page. Pitches and velocities match the MIDI, with repeats where applicable. Note count: 282 in the source, 282 in PianoLes. |
| Gymnopédie No. 2 · Erik Satie | Evin Robertson, Mutopia ·  · Mutopia-2012/12/23-38 | [gymnopedie_2.mid](https://www.mutopiaproject.org/ftp/SatieE/gymnopedie_2/gymnopedie_2.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=38) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source, with a simplified two-hand arrangement. 371 notes in the playback version. |
| Gymnopédie No. 3 · Erik Satie | Evin Robertson, Mutopia ·  · Mutopia-2012/12/23-39 | [gymnopedie_3.mid](https://www.mutopiaproject.org/ftp/SatieE/gymnopedie_3/gymnopedie_3.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=39) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source, with a simplified two-hand arrangement. 326 notes in the playback version. |
| In the Hall of the Mountain King, Op. 46 No. 4 · Edvard Grieg | Coyau, Mutopia ·  · Mutopia-2013/12/07-1888 | [Dans_l_antre_du_roi_de_la_montagne.mid](https://www.mutopiaproject.org/ftp/GriegE/O46/Dans_l_antre_du_roi_de_la_montagne/Dans_l_antre_du_roi_de_la_montagne.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1888) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source, with a simplified two-hand arrangement. 1453 notes in the playback version. |
| Mazurka in F-sharp minor, Op. 6 No. 1 · Frédéric Chopin | Ryan Prince, Mutopia ·  · Mutopia-2009/06/23-1687 | [Mazurka-Op6-No1.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O6/Mazurka-Op6-No1/Mazurka-Op6-No1.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1687) · [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) | A practice part based on the source, with a simplified two-hand arrangement. 889 notes in the playback version. |
| Minuet in G, BWV Anh. 114 · Christian Petzold | Allen Garvin, Mutopia · Bach-Gesellschaft, Mutopia-2017/01/19-75. Mutopia lists J.S. Bach. PianoLes attributes the minuet to Christian Petzold. | [anna-magdalena-04.mid](https://www.mutopiaproject.org/ftp/BachJS/BWVAnh114/anna-magdalena-04/anna-magdalena-04.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=75) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Licence on the official source page. Pitches and velocities match the MIDI, with repeats where applicable. Note count: 204 in the source, 612 in PianoLes. |
| Moment musical in F minor, D 780 No. 3 · Franz Schubert | Claude Chaudron, Mutopia ·  · Mutopia-2007/08/11-1023 | [MomentsNo3.mid](https://www.mutopiaproject.org/ftp/SchubertF/D780/MomentsNo3/MomentsNo3.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1023) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Performance played 2 times with a short rest between repeats. A practice part based on the source. 2118 notes in the playback version. |
| Moonlight Sonata – Adagio sostenuto · Ludwig van Beethoven | Stewart Holmes, Mutopia ·  · Mutopia-2007/02/11-276 | [moonlight1.mid in MIDI archive](https://www.mutopiaproject.org/ftp/BeethovenLv/O27/moonlight/moonlight-mids.zip) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=276) · [CC BY-SA 2.5](https://creativecommons.org/licenses/by-sa/2.5/) | A practice part based on the source. 1142 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 2.5. |
| Moonlight Sonata – Allegretto · Ludwig van Beethoven | Stewart Holmes, Mutopia ·  · Mutopia-2007/02/11-276 | [moonlight2.mid in MIDI archive](https://www.mutopiaproject.org/ftp/BeethovenLv/O27/moonlight/moonlight-mids.zip) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=276) · [CC BY-SA 2.5](https://creativecommons.org/licenses/by-sa/2.5/) | A practice part based on the source. 373 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 2.5. |
| Nocturne in E-flat major, Op. 9 No. 2 · Frédéric Chopin | Renato Biolcati Rinaldi, Mutopia · G. Schirmer, New York, 1881, Mutopia-2014/12/18-1590 | [chopin_nocturne_op9_n2.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O9/chopin_nocturne_op9_n2/chopin_nocturne_op9_n2.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1590) · [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) | Licence on the official source page. Pitches and velocities match the MIDI, with repeats where applicable. Note count: 1242 in the source, 1242 in PianoLes. |
| Morning Prayer, Op. 39 No. 1 · Pyotr Ilyich Tchaikovsky | Rem Zolotykh, Mutopia · Mutopia-2015/07/09-2032 | [01MorningPrayer.mid](https://www.mutopiaproject.org/ftp/TchaikovskyPI/O39/01MorningPrayer/01MorningPrayer.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=2032) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Complete source file at the original tempo. An easier practice part and a simplified two-hand arrangement. |
| Pathétique – Adagio cantabile · Ludwig van Beethoven | Chris Sawer, Mutopia ·  · Mutopia-2011/10/25-295 | [pathetique-2.mid](https://www.mutopiaproject.org/ftp/BeethovenLv/O13/pathetique-2/pathetique-2.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=295) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source. 1629 notes in the playback version. |
| Prelude in A, Op. 28 No. 7 · Frédéric Chopin | Magnus Lewis-Smith, Mutopia · Mutopia-2015/01/17-470 | [Chop-28-7.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O28/Chop-28-7/Chop-28-7.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=470) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Complete source file at the original tempo. An easier practice part and a simplified two-hand arrangement. |
| Prelude in C, BWV 846 · Johann Sebastian Bach | Tobias Erbsland, Mutopia ·  · Mutopia-2011/09/12-5 | [wtk1-prelude1.mid](https://www.mutopiaproject.org/ftp/BachJS/BWV846/wtk1-prelude1/wtk1-prelude1.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=5) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source. 549 notes in the playback version. |
| Prelude in E minor, Op. 28 No. 4 · Frédéric Chopin | Magnus Lewis-Smith, Mutopia ·  · Mutopia-2016/10/28-468 | [Chop-28-4.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O28/Chop-28-4/Chop-28-4.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=468) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Performance played 2 times with a short rest between repeats. A practice part based on the source, with a simplified two-hand arrangement. 1200 notes in the playback version. |
| Raindrop Prelude, Op. 28 No. 15 · Frédéric Chopin | Magnus Lewis-Smith, Mutopia ·  · Mutopia-2015/01/16-471 | [Chop-28-15.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O28/Chop-28-15/Chop-28-15.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=471) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source, with a simplified two-hand arrangement. 1518 notes in the playback version. |
| Sonata facile, KV 545 – Andante · Wolfgang Amadeus Mozart | Alejandro Sierra, Mutopia ·  · Mutopia-2007/07/22-1007 | [K545-2.mid](https://www.mutopiaproject.org/ftp/MozartWA/KV545/K545-2/K545-2.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1007) · [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) | A practice part based on the source, with a simplified two-hand arrangement. 1324 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 3.0. |
| Träumerei, Op. 15 No. 7 · Robert Schumann | Ying-Chun Liu, Mutopia ·  · Mutopia-2005/12/27-504 | [SchumannOp15No07.mid](https://www.mutopiaproject.org/ftp/SchumannR/O15/SchumannOp15No07/SchumannOp15No07.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=504) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Performance played 2 times with a short rest between repeats. A practice part based on the source, with a simplified two-hand arrangement. 678 notes in the playback version. |
| Of Foreign Lands and Peoples, Op. 15 No. 1 · Robert Schumann | Ying-Chun Liu, Mutopia ·  · Mutopia-2006/01/01-354 | [SchumannOp15No01.mid](https://www.mutopiaproject.org/ftp/SchumannR/O15/SchumannOp15No01/SchumannOp15No01.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=354) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Performance played 4 times with a short rest between repeats. A practice part based on the source. 888 notes in the playback version. |

#### Advanced

| Piece and composer | Performance, transcription or arrangement | Source and licence | PianoLes adaptation |
| --- | --- | --- | --- |
| Aeolian Harp Étude, Op. 25 No. 1 · Frédéric Chopin | Roland Goretzki, Mutopia ·  · Mutopia-2013/03/23-489 | [chopin-op-25-01.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O25/chopin-op-25-01/chopin-op-25-01.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=489) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Performance played 2 times with a short rest between repeats. A practice part based on the source, with a simplified two-hand arrangement. 4426 notes in the playback version. |
| Appassionata – Allegro ma non troppo (excerpt) · Ludwig van Beethoven | Stelios Samelis, Mutopia ·  · Mutopia-2007/03/12-937 | [LVB_Sonate_57_3.mid](https://www.mutopiaproject.org/ftp/BeethovenLv/O57/LVB_Sonate_57_3/LVB_Sonate_57_3.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=937) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Opening excerpt shortened to a maximum of five minutes. A practice part based on the source, with a simplified two-hand arrangement. 4039 notes in the playback version. |
| Ballade No. 2, S. 171 (excerpt) · Franz Liszt | Vassily Checkin, Mutopia ·  · Mutopia-2014/02/23-236 | [ballade.mid](https://www.mutopiaproject.org/ftp/LisztF/ballade/ballade.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=236) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Opening excerpt shortened to a maximum of five minutes. A practice part based on the source, with a simplified two-hand arrangement. 983 notes in the playback version. |
| Chromatic Étude, Op. 10 No. 2 · Frédéric Chopin | Roland Goretzki, Mutopia ·  · Mutopia-2013/03/23-508 | [10-02-i.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O10/10-02-i/10-02-i.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=508) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Performance played 2 times with a short rest between repeats. A practice part based on the source, with a simplified two-hand arrangement. 2916 notes in the playback version. |
| Deuxième Arabesque · Claude Debussy | Knute Snortum, Mutopia ·  · Mutopia-2014/12/14-1994 | [debussy_Arabesque_2.mid](https://www.mutopiaproject.org/ftp/DebussyC/L66/debussy_Arabesque_2/debussy_Arabesque_2.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1994) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | A practice part based on the source. 1803 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 4.0. |
| Fantaisie-Impromptu, Op. 66 · Frédéric Chopin | Guy D. Lederfein, Mutopia ·  · Mutopia-2009/09/05-1693 | [chopin_fantaisie-impromptu.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O66/chopin_fantaisie-impromptu/chopin_fantaisie-impromptu.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1693) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source, with a simplified two-hand arrangement. 3014 notes in the playback version. |
| Grande valse brillante, Op. 18 · Frédéric Chopin | First Editions of Fryderyk Chopin’s Music, © 2017–2021 The Fryderyk Chopin Institute (nifc.pl), chopinscores.org; Noctave edition | [chopin-valse-op18.mxl](https://noctavepiano.com/partitions/chopin-valse-op18/chopin-valse-op18.mxl) · [Source page](https://noctavepiano.com/en/sheet-music/chopin-valse-op18/) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) · [Original transcription](https://github.com/pl-wnifc/humdrum-chopin-first-editions/blob/95dfb105c1669c72d10b04088566154f12d3dc1c/kern/018-1-BH.krn) | MusicXML timing and repeats converted (386 bars played). Tied notes merged. Grace notes omitted. Tempo increased to keep the complete piece within five minutes. A practice part based on the source. 4252 notes in the playback version. |
| Impromptu in A-flat major, D 899 No. 4 (excerpt) · Franz Schubert | Ph. Raynaud, Mutopia ·  · Mutopia-2008/09/28-1552 | [SchubertF-D899-4-Impromptu.mid](https://www.mutopiaproject.org/ftp/SchubertF/D899/SchubertF-D899-4-Impromptu/SchubertF-D899-4-Impromptu.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1552) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Opening excerpt shortened to a maximum of five minutes. A practice part based on the source, with a simplified two-hand arrangement. 4302 notes in the playback version. |
| Impromptu in E-flat major, D 899 No. 2 · Franz Schubert | Ph. Raynaud, Mutopia ·  · Mutopia-2008/09/28-1551 | [SchubertF-D899-2-Impromptu.mid](https://www.mutopiaproject.org/ftp/SchubertF/D899/SchubertF-D899-2-Impromptu/SchubertF-D899-2-Impromptu.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1551) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Tempo increased to keep the complete piece within five minutes. A practice part based on the source. 3145 notes in the playback version. |
| Impromptu in G-flat major, D 899 No. 3 · Franz Schubert | Ph. Raynaud, Mutopia ·  · Mutopia-2015/11/26-1193 | [SchubertF-D899-3-Impromptu.mid](https://www.mutopiaproject.org/ftp/SchubertF/D899/SchubertF-D899-3-Impromptu/SchubertF-D899-3-Impromptu.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1193) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Tempo increased to keep the complete piece within five minutes. A practice part based on the source. 2730 notes in the playback version. |
| Les sons et les parfums tournent dans l’air du soir · Claude Debussy | Knute Snortum, Mutopia ·  · Mutopia-2015/03/25-2002 | [L117-prel-4.mid](https://www.mutopiaproject.org/ftp/DebussyC/L117/L117-prel-4/L117-prel-4.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=2002) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | A practice part based on the source, with a simplified two-hand arrangement. 1143 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 4.0. |
| Nocturne in D-flat major, Op. 27 No. 2 · Frédéric Chopin | Keith OHara, Mutopia ·  · Mutopia-2012/02/12-486 | [chopin-nocturne-8.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O27/chopin-nocturne-8/chopin-nocturne-8.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=486) · [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) | A practice part based on the source. 1806 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 3.0. |
| Pathétique – Rondo · Ludwig van Beethoven | Chris Sawer, Mutopia ·  · Mutopia-2013/01/08-296 | [pathetique-3.mid](https://www.mutopiaproject.org/ftp/BeethovenLv/O13/pathetique-3/pathetique-3.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=296) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source, with a simplified two-hand arrangement. 2385 notes in the playback version. |
| Prelude and Fugue in C minor, BWV 847 · Johann Sebastian Bach | Davide Castellone, Mutopia ·  · Mutopia-2006/07/02-550; Urs Metzger, Mutopia ·  · Mutopia-2014/03/02-1941 | [bwv847a.mid](https://www.mutopiaproject.org/ftp/BachJS/BWV847/bwv847a/bwv847a.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=550) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) · [fuga2.mid](https://www.mutopiaproject.org/ftp/BachJS/BWV847/fuga2/fuga2.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1941) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | Prelude and fugue combined with a short rest between them. A practice part based on the source. 1841 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 4.0. |
| Prelude and Fugue in D major, BWV 850 · Johann Sebastian Bach | Itay Perl, Mutopia ·  · Mutopia-2008/07/30-1496; Sven Reichard, Mutopia ·  · Mutopia-2018/10/08-2233 | [bwv850a.mid](https://www.mutopiaproject.org/ftp/BachJS/BWV850/bwv850a/bwv850a.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1496) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) · [bwv850b.mid](https://www.mutopiaproject.org/ftp/BachJS/BWV850/bwv850b/bwv850b.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=2233) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | Prelude and fugue combined with a short rest between them. A practice part based on the source. 1490 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 4.0. |
| Prelude in B-flat major, Op. 23 No. 2 · Sergei Rachmaninoff | Abel Cheung, Mutopia ·  · Mutopia-2014/08/15-1960 | [rach-prelude23-02.mid](https://www.mutopiaproject.org/ftp/RachmaninoffS/O23/rach-prelude23-02/rach-prelude23-02.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1960) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | A practice part based on the source, with a simplified two-hand arrangement. 3157 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 4.0. |
| Prelude in C-sharp minor, Op. 3 No. 2 · Sergei Rachmaninoff | Petro Kostandy, Mutopia ·  · Mutopia-2015/07/09-2033 | [rach-prelude-op3-no2.mid](https://www.mutopiaproject.org/ftp/RachmaninoffS/O3/rach-prelude-op3-no2/rach-prelude-op3-no2.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=2033) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | A practice part based on the source, with a simplified two-hand arrangement. 1725 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 4.0. |
| Prelude in G minor, Op. 23 No. 5 · Sergei Rachmaninoff | Joram Berger, Mutopia ·  · Mutopia-2015/09/28-2001 | [rach-prelude23-05.mid](https://www.mutopiaproject.org/ftp/RachmaninoffS/O23/rach-prelude23-05/rach-prelude23-05.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=2001) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | A practice part based on the source, with a simplified two-hand arrangement. 3858 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 4.0. |
| Première Arabesque · Claude Debussy | Keith OHara, Mutopia ·  · Mutopia-2011/10/25-1777 | [debussy_Arabesque_1.mid](https://www.mutopiaproject.org/ftp/DebussyC/L66/debussy_Arabesque_1/debussy_Arabesque_1.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1777) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source, with a simplified two-hand arrangement. 1448 notes in the playback version. |
| Revolutionary Étude, Op. 10 No. 12 · Frédéric Chopin | Roland Goretzki, Mutopia ·  · Mutopia-2018/05/15-743 | [op-10-12-wfi.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O10/op-10-12-wfi/op-10-12-wfi.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=743) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source. 2082 notes in the playback version. |
| Sonata facile, KV 545 – Allegro · Wolfgang Amadeus Mozart | Alejandro Sierra, Mutopia ·  · Mutopia-2013/09/01-998 | [K545-1.mid](https://www.mutopiaproject.org/ftp/MozartWA/KV545/K545-1/K545-1.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=998) · [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) | A practice part based on the source, with a simplified two-hand arrangement. 1288 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 3.0. |
| Sonata facile, KV 545 – Rondo · Wolfgang Amadeus Mozart | Alejandro Sierra, Mutopia ·  · Mutopia-2007/08/22-1027 | [K545-3.mid](https://www.mutopiaproject.org/ftp/MozartWA/KV545/K545-3/K545-3.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1027) · [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) | Performance played 2 times with a short rest between repeats. A practice part based on the source, with a simplified two-hand arrangement. 1748 notes in the playback version. PianoLes distributes the derived note data under CC BY-SA 3.0. |
| The Entertainer · Scott Joplin | Chris Sawer, Mutopia ·  · Mutopia-2016/11/25-263 | [entertainer.mid](https://www.mutopiaproject.org/ftp/JoplinS/entertainer/entertainer.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=263) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source. 2621 notes in the playback version. |
| Turkish March, K. 331 · Wolfgang Amadeus Mozart | Rune Zedeler and Chris Sawer, Mutopia ·  · Mutopia-2015/08/13-108 | [KV331_3_RondoAllaTurca.mid](https://www.mutopiaproject.org/ftp/MozartWA/KV331/KV331_3_RondoAllaTurca/KV331_3_RondoAllaTurca.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=108) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | A practice part based on the source, with a simplified two-hand arrangement. 1614 notes in the playback version. |
| Black Key Étude, Op. 10 No. 5 · Frédéric Chopin | Roland Goretzki, Mutopia ·  · Mutopia-2007/02/11-926 | [chp-10-05.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O10/chp-10-05/chp-10-05.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=926) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Performance played 2 times with a short rest between repeats. A practice part based on the source. 3256 notes in the playback version. |

#### Extra difficult

| Piece and composer | Performance, transcription or arrangement | Source and licence | PianoLes adaptation |
| --- | --- | --- | --- |
| Ballade No. 1 in G minor, Op. 23 · Frédéric Chopin | Javier Ruiz-Alma, Mutopia · Mutopia-2014/07/19-1959 | [chopin-op23-ballade-1.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O23/chopin-op23-ballade-1/chopin-op23-ballade-1.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1959) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | Complete source file at the original tempo. Simplified parts are available. Choose All notes to play the full arrangement. Derived note data is available under CC BY-SA 4.0. |
| Ballade No. 4 in F minor, Op. 52 · Frédéric Chopin | Bruce J Keeler, Mutopia · Mutopia-2016/10/28-422 | [ballade-4.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O52/ballade-4/ballade-4.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=422) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Complete source file at the original tempo. Simplified parts are available. Choose All notes to play the full arrangement. |
| La Campanella · Franz Liszt | Noctave edition, from MuseScore 5570847, based on MuseScore 106022 (anonymous transcription) | [liszt-la-campanella.mxl](https://noctavepiano.com/partitions/liszt-la-campanella/liszt-la-campanella.mxl) · [Source page](https://noctavepiano.com/en/sheet-music/liszt-la-campanella/) · [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/) · [Original transcription](https://musescore.com/score/5570847) | MusicXML timing and repeats converted (145 bars played). Tied notes merged. Grace notes omitted. A practice part based on the source, with a simplified two-hand arrangement. 4270 notes in the playback version. |
| Moonlight Sonata – Presto agitato · Ludwig van Beethoven | Stewart Holmes, Mutopia · Mutopia-2007/02/11-276 | [moonlight3.mid in the MIDI archive](https://www.mutopiaproject.org/ftp/BeethovenLv/O27/moonlight/moonlight-mids.zip) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=276) · [CC BY-SA 2.5](https://creativecommons.org/licenses/by-sa/2.5/) | Complete source file at the original tempo. Simplified parts are available. Choose All notes to play the full arrangement. Derived note data is available under CC BY-SA 2.5. |
| Pathétique – Grave, Allegro molto e con brio · Ludwig van Beethoven | Chris Sawer, Mutopia · Mutopia-2009/09/13-299 | [pathetique-1.mid](https://www.mutopiaproject.org/ftp/BeethovenLv/O13/pathetique-1/pathetique-1.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=299) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Complete source file at the original tempo. Simplified parts are available. Choose All notes to play the full arrangement. |
| Sonata in C minor, Op. 10 No. 1 – Allegro molto e con brio · Ludwig van Beethoven | Stelios Samelis, Mutopia · Mutopia-2006/06/12-778 | [LVB_Sonate_10no1_1.mid](https://www.mutopiaproject.org/ftp/BeethovenLv/O10/LVB_Sonate_10no1_1/LVB_Sonate_10no1_1.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=778) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Complete source file at the original tempo. Simplified parts are available. Choose All notes to play the full arrangement. |
| Toccata and Fugue in D minor, BWV 565 · Johann Sebastian Bach | Anonymous Mutopia transcription · Bach-Gesellschaft-Ausgabe, 1867, Mutopia-2011/09/11-1780 | [ToccataFugue.mid](https://www.mutopiaproject.org/ftp/BachJS/BWV565/ToccataFugue/ToccataFugue.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1780) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Licence on the official source page. Pitches and velocities match the MIDI, with repeats where applicable. Note count: 3651 in the source, 3651 in PianoLes. |
| Waterfall Étude, Op. 10 No. 1 · Frédéric Chopin | Roland Goretzki, Mutopia ·  · Mutopia-2007/01/25-914 | [chp-10-01.mid](https://www.mutopiaproject.org/ftp/ChopinFF/O10/chp-10-01/chp-10-01.mid) · [Source page](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=914) · [Public domain](https://www.mutopiaproject.org/legal.html#publicdomain) | Performance played 2 times with a short rest between repeats. A practice part based on the source. 2674 notes in the playback version. |
| Winter Wind Étude, Op. 25 No. 11 · Frédéric Chopin | First Editions of Fryderyk Chopin’s Music, © 2017–2021 The Fryderyk Chopin Institute (nifc.pl), chopinscores.org; Noctave edition | [chopin-etude-op25-11.mxl](https://noctavepiano.com/partitions/chopin-etude-op25-11/chopin-etude-op25-11.mxl) · [Source page](https://noctavepiano.com/en/sheet-music/chopin-etude-op25-11/) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) · [Original transcription](https://github.com/pl-wnifc/humdrum-chopin-first-editions/blob/95dfb105c1669c72d10b04088566154f12d3dc1c/kern/025-1b-LE-011.krn) | MusicXML timing and repeats converted (96 bars played). Tied notes merged. Grace notes omitted. A practice part based on the source, with a simplified two-hand arrangement. 3170 notes in the playback version. |

## Licence

The PianoLes source code is licensed under the [GNU General Public License version 3](LICENSE) (GPL-3.0-only). You may use, modify and distribute the code. If you distribute a modified version, you must also release the corresponding source code under the same licence. The app comes without warranty.

The GPL-3.0 also applies to PianoLes's own lesson texts, illustrations, sound examples, exercises and compositions, unless another licence is stated below or with the item.

These parts keep their own licence:

| Part | Licence |
| --- | --- |
| Scores from external sources and arrangements with their own notice, in `app/src/main/assets/songs/` | The licence listed for each piece under [Music sources](#music-sources). |
| Font Awesome Free icons | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| Bravura notation font | [SIL Open Font License 1.1](app/src/main/assets/fonts/Bravura-LICENSE.txt) |

## Credits and icons

Based on an idea by Sophie van Niel.

© 2026 · Alex van Niel

Written entirely with AI assistance.

Icons: [Font Awesome Free 7.3.1](https://fontawesome.com/) by Fonticons, Inc. ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)). Converted from SVG to vector drawables for Android.

The music symbols use [Bravura](https://github.com/steinbergmedia/bravura/tree/37b194378b710cc40e406ab6c4b07608bb9548ae) by Steinberg Media Technologies GmbH. [SIL Open Font License 1.1](app/src/main/assets/fonts/Bravura-LICENSE.txt)

The medals keep their own appearance. Open ideas are listed in [PROJECT_STATUS.md](docs/PROJECT_STATUS.md) (in Dutch).
