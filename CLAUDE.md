# CLAUDE.md

Rules for coding assistants and human contributors. **Taking over the work? Read [docs/reprise.md](docs/reprise.md) first**: where
things stand, what was decided and why, what comes next, how to test without a phone. Keep it true when you stop.

## What this is

An Android app that helps an elderly person sort an Immich 4 library, or the photos of the phone alone. What is not kept goes to the trash of Immich (`Trash`),
which is on from the sign in. Turned off in the options (or at the sign in with an API key), it is a **trial**: the app shows the engine's choices,
records the corrections of the person and never changes anything. See TODO.md for what is left.

## Commands

```bash
./gradlew spotlessApply                          # ktlint
./gradlew spotlessCheck test verifyRoborazziDebug lintRelease assembleRelease   # with the next line, all that the CI runs
scripts/ci/check-privacy.sh app/build/outputs/apk/release/app-release-unsigned.apk
scripts/ci/check-scripts.sh   # ShellCheck, actionlint, zizmor, Gitleaks (Docker)
./gradlew recordRoborazziDebug                   # after a wanted change of look; then look at the pictures
```

Kotlin and lint warnings are errors. The CI does not run on each push: run the
commands above before pushing.

## Modules

- `engine`: pure Kotlin, no I/O: candidates, scenes, ranking, evaluation. Documented in docs/moteur.md. `Measures` reads the pixels once
  for all (`Grids`), and must stay the same to the last bit (`MeasuresTest`): every threshold was measured on these values.
- `faces`: eyes and smile; `Network` runs the two ONNX models in plain Kotlin, checked against ONNX Runtime in the tests (1.28 at most: telemetry
  after; Dependabot is told so).
- `immich`: API client, login and key creation, `Simulation` that ties everything together.
- `app`: Compose screens, encrypted key, saved answers. `TriViewModel` holds the state (`UiState`), the answers given and who is signed in.
  One class for each other work, which changes that state and knows nothing of the view model: `Analysis`, `Sending`, `PhoneMoves`, `SignIn`,
  `Updates`, `Tidying`, `Asking`, `Memories`... `Library` tells where the photos are, `Answers` saves, `Stored` has the names of the options. `Screens.kt`
  chooses the screen (`TriApp`) and defines what a screen may do (`Actions`); one file for each other screen (`HomeScreen`,
  `SeriesScreen`, `SceneScreen`, `TidyScreens`, `PermissionScreen`...); `Layouts.kt` for wide screens; `Gallery` is the only
  code that touches the photos of the phone.

- `web`: trial of a web version (iPhone, computer, Android; docs/web.md). A Gradle build of its own that takes the files of the modules above
  and changes a few lines by rules. A rule that finds nothing stops it: after a change in the shared files, run
  `./gradlew -p web pages` (needs Rust); the CI does too. A new `Action` also goes in `Model.kt`, a new screen in `web/ui/build.gradle.kts`.
  It uses the trash with `Trash` and `Sending` as they are here, never a copy; nginx lets through only the routes that the page needs and
  never `force`: keep it so, a new route is asked to the user first. On GitHub Pages, where no nginx stands in front, it only reads.

## Rules

- **Never lose a photo.** Favorites, rated, edited or captioned photos, stacks and exposure series are always kept. Removing always means a trash
  that can be undone: the Immich trash online, the Android trash (`MediaStore.createTrashRequest`) on the phone. Never a direct delete.
- **Only the user's own photos** (`ownerId`): Immich lists a partner's shared photos too.
- **`Trash` is the only code that changes photos in Immich.** It looks at each photo again just before (owner, favorite, kept
  photo still there, trash turned on), tags what is kept first, and never sends `force`. In doubt the scene stays whole. Each
  step can be done twice. `TrashTest` cuts it at every step: keep it that way.
- **Two other writers, for figures only.** `FigureNotes` (behind `Backup`) keeps the sums of `Session.done` in the *metadata* of the three oldest
  tagged photos: one counter for each installation, only its own is ever changed, and nothing is written before a successful read. The others
  become `Session.elsewhere`. `Family` (behind `FamilyScores`) leaves one comment for each person in a shared album: the one they chose, or the
  one that `Family.find` knows to be for that (a score is there, or the name of the app). It is said on the home screen until they answer, and who
  left (`Stored.FAMILY_LEFT`) is never put back. Never any other album by itself. The key names and the format of the comment are forever. Never a photo name, nor an answer, in either.
- **Decisions** are saved with the answers (`SavedAnswer.real`, `Session.undone`) before they are sent, and sent until Immich
  has them. What is undone goes first. The answers of the trial are never applied without being asked.
- **Cleaning** (`Cleaning`, `Tidying`): nothing better stays in place of these photos, so any sign that somebody cares leaves
  them out. One answer per photo (`SavedAnswer.clutter`), never counted in the scores of the engine. What each page brings adds up in
  `TidyState.won`, told at the end; a trophy or a goal is told at once (`UiState.reward`). `Reminders` asks the search
  of Immich, which always answers something: a photo is shown only when it is nearer to a reminder than to all of `DEAR`.
  Measure any change of words on two search models (docs/moteur.md).
- **Duplicate photos** (`CopySearch`, started by `Analysis`): the only part that lists the photos already sorted. They come as scenes
  (`Advice.isCopies`), one in five at most. Only what goes counts as sorted, and what stays gets no tag (`Decision.sorts`). A photo is never
  in two waiting scenes: it could leave without its better version.
- **Videos** (`FilmCopies` in the engine, `Clutter.isVideo`): what Immich tells (its groups of duplicates, length, size, thumbnail) only
  chooses the candidates; `FilmSearch` then compares three pictures taken in both (`FilmReader`, `FilmStills` on Android), read by pieces. No
  doubt goes to the person as a copy: a wrong one costs a video. A copy goes only when a better one stays (`Finds.better`), and is always shown
  with it, in the screens of the series (`TidyState.scenes`, `Clutter.isSets`): one answer for all the versions. `VIDEO_ALIKE` (takes of one
  scene) keeps everything unless touched. A short video called like a photo
  of the same moment is its moving part, and is left out (`ImmichSource.alone`). `Film` reads a video by pieces to play it, with the key in a header:
  never in an address, never on the disk. Not for the phone alone.
- **Month by month** (`MonthScreens`, `Clutter.MONTH`) and the largest videos (`Clutter.isKept`): everything stays unless it is touched. What stays
  is not tagged nor counted: it was seen, not compared, and the series still have to offer it.
- **Challenge of the day** (`Challenge`): from the day alone, never one that needs a trash that is off. Nothing is lost when it is skipped.
- **No duel**: two photos side by side were tried in 0.6.3 and taken out; they are too small on a phone. The full screen compares.
- **Two sources, one engine**: `PhotoSource` lists the photos (`ImmichSource`, `PhoneSource`) and `Bin` removes them (`Trash`,
  `PhoneBin`). `Simulation` and `Cleaning` know nothing else. Without Immich the phone holds the only copy: say so wherever the
  trash is spoken of, and `PhoneBin` looks again that a kept photo is still there just before.
- **From the phone to Immich** (`SortedSums`): the SHA-1 of what was sorted is kept, and Immich photos with the same one are done.
- **A permission is always explained first** (`Ask`, `PermissionScreen`): why, what is never done, what comes next, what works
  without it. Never call Android's question from anywhere else. A new permission needs its `Ask` and its line in README.md
  and docs/fr.md.
- **Phone beside Immich** (`Gallery`, `PhoneCopies`, `PhoneAccess`): always starts from a photo in the trash of Immich and looks for the same
  bytes on the phone, never the other way round. What is left to do is in `Session.phone`.
- **Large libraries** (100 000 photos and more): filter on the server, never one request for each photo of the library, nothing
  that grows with the years in a file written again at each OK (`PhotoLog`, `Session.past`), no list of the whole library kept.
- **Selection** (`Selection`): its scenes and its log of compared photos are apart from those of the whole library. An
  album looked through leaves the list until its `updatedAt` changes or it grows (`DONE_ALBUMS`), marked only when it is left.
- **Tag** `Trash.TAG`: tells what was sorted, whatever the phone or the installation. Never rename it.
- **Both sides** (from stage 2): sorting acts on the photos of the phone and on those of Immich. The same photo
  is recognized by its SHA-1 (Immich `checksum`), never by its name or date.
- **Never make the person wait**: propose from the first page while the rest is listed, download ahead, no file
  write or network on the main thread. Never a large total to do on screen.
- **Read-only key** (`Connector.READ`) until the person turns the trash on; then `Connector.CHANGE` and `EXTRA` (figures, family) too, after a new login.
  Without `EXTRA` everything else works, and the app offers to sign in once more (`Kept.KEY_TOO_OLD`).
  A key given by the person (`Connector.needed`) is checked, never changed nor deleted.
- **SSO** (`Connector.startSso`/`finishSso`, `SsoTab`): in an Auth Tab only, never a WebView nor an ordinary tab. The return address is
  that of the Immich app, the one that services already accept; an intent filter for it would take answers meant for that app.
- **The password is never stored or logged.** Https unless the person typed `http://`, and clear http only to home
  addresses (`ServerAddress`); never a silent step down to http. No redirect
  is followed: it could carry the key elsewhere.
- **Updates** (`Releases`, `ApkInstaller`, docs/release.md): from this repository's GitHub releases only, never
  installed unless the signature is the installed app's, or a key that it named (`ApkInstaller.follows`), never an older one. No GitHub token in the app. Off in `dev`, whose key is public.
- **Nothing leaves the home** (the update check aside): no Google SDK that talks to Google (Play Services, Firebase, ML Kit),
  no telemetry, crash reporter or LLM. Do not add MediaPipe Tasks (it reports usage to Google) nor ONNX Runtime (29 MB, and to Microsoft from 1.29); `scripts/ci/check-privacy.sh`
  checks the APK. Photos are never written on the phone.
- **Battery**: no work out of sight nor long before it is needed (`Pace`): two series ahead, while the app is open. No alarm.
  Two exceptions, both asked for, both with a silent notification and its button to stop (`Notices.working`): nothing goes on out of sight without
  them. While the phone charges, on Wi-Fi (`Preparation`, planned when the app is left, once the person agreed: `Ask.CHARGE`, offered once on the home screen; the work is in `Ahead`): the videos are compared, then
  `Ahead.PAGES` screens of series wait. It only reads: what goes to the trash, the figures and the family wait for the screen (`awake`). It rests as
  long as it works, and stops while the phone is warm (`Charging.isWarm`). Never planned when notifications are refused. Android only says that a phone charges 15 minutes after it gained 1 %: plugged in already, the job does not wait for that, and `Preparation` looks at the plug by itself. The model may thus be
  created without a screen: what it starts must wait for `visible`. The other one: the search of the very first series goes on when the app is left (`FirstSearch`, `searchAway`), until
  that series is there, one hour at most, and never again (`SEARCHED`). The costly work last: faces
  are read once the scenes are known. What is noted after each group is added at the end of a file (`PhotoLog`).
- **Size**: 8 MB at most and no native library, checked by `check-privacy.sh`. A new dependency must be worth its weight.
- **Large libraries**: tens of thousands of photos on a real phone. Nothing that compares each photo with all the others, and at most
  `PICTURES_IN_MEMORY` decoded pictures at once (Android gives 256 MB).
- **Stability**: an odd photo or answer is left out, it never stops the app (`Compared.mistake`).
- **Simple first**: one action per screen, large buttons, plain words, normal text that follows the size set in Android, no jargon ("API key",
  "server", "cluster"), a word as well as a color.
- **As few decisions as possible**: a photo is always chosen beforehand, and one OK validates the whole series on
  screen, never more than what is on screen: a card has all the photos of its scene up to nine, then a button that opens it. Opening a scene is for the exceptions.
- **Any screen size**: a screen with photos and buttons goes through `Framed` (buttons beside the photos when it is wider than
  high), the home through `Blocks`, words stay within `WIDEST`. Check with `ScreensTest`, « every screen works on... ».
- **First what promises**: `Candidates.isLikely` orders the groups. In a library already sorted, most of what is left holds nothing
  to choose: comparing it first makes the person wait for minutes. A wait that lasts says why (`UiState.lookedInVain`).
- **Look-alikes of Immich are a lead, never a decision**: they make the start fast (`PhotoSource.promising`), the pictures decide.
- **« Je »** is the app when it tells what it is doing. Never in what is touched to open a screen or in the options: people read it as
  themselves (« Comment je choisis » looked like a setting). « J'ai compris » is the person: fine.
- **« Comment l'application choisit »** (`HowScreen`) tells what the engine does: its weights come from `Weights`; change its words with the rules.
- **Words**: one for each idea: garder, mettre à la corbeille, série, annuler (undo), retour (another page). Never écarter, lot, en trop.
- **A page of a document is never put with another** (`Paper`, `Grouping.isPage`): they look alike and each one counts.
- **What leaves** wears `Leaving` (a small trash and `PALE`), never the paleness alone. Options go under one of the four `Part`.
- **« Annuler le dernier OK »** is on the reward, above the series, at the ends and at the top of « Corbeille »; not on the home screen.
- **The last OK** of the day is kept on disk (`lastDone`) to be undone after a restart; a new selection forgets it.
- **`Ask.MANAGE`** comes at the second confirmation of Android, once the person has seen what it saves.
- **Look**: large rounded blocks (`Block`, `Tick`, `ProgressRing` in `Shapes.kt`), one main button that never moves.
- **Composition decides between two sharp photos**, never against closed eyes or a blur, and is never a reason to call a removal safe. It
  only knows faults, against the other shots: never show it as a mark of beauty.
- **One picture, one mark**: the server finds the faces of each file on its own, so two versions first get the same ones (`Grouping.withSameFaces`).
- **Immich's search by meaning finds subjects, it does not judge**: measured, it is chance between two shots, and it prefers the blurred one.
- **Engine rules**: raise `AnswerStore.RULES` when photos left apart before may now be put together, else they are never looked at again.
- **A touch always shows something**: never ignore one silently, except the second of a double tap (`LOOK`).
- **Double taps** (`Taps`): ignored at the root when what is on screen changed since the first one, at the same place. `Page` and
  `Framed` tell it (`NewPlace`); so must what replaces a part of a screen. A dialog is a `Question`. `TapsTest` taps twice on every
  button: add each new screen there. The OK of a series also waits `LOOK` when it comes by itself.
- **Game** (`Play.kt`, `RewardScreen`): rewards real work, takes nothing back, always lets the person stop. No notification, but the one of
  the first series.
- **No screen leaves by itself**: the reward did, and put the next OK under a finger going for « Ça suffit ». Two buttons of opposite
  meanings never take the same place from one screen to the next.
- **A refused key** (`Connections.expire`) forgets only the key: the address and the user stay, so that the sorting is found again by the
  same person and by nobody else.
- **Weak network**: reads are tried again (`ImmichApi.request`), the analysis restarts alone; the scenes already found stay usable.
- **Home screen**: figures that say something to the person, one short sentence for each chart, nothing that counts down or
  blames for a day without sorting. The day of an answer (`SavedAnswer.day`) is never sent.
- **Old photos** (`Memories`, `MemoryViewer`): one request for the years, one for each of a few of them, after the first series; the place only
  for the photo that is opened. Never a photo that waits to be sorted, was not kept or was hidden (names only, on the phone). Nothing is kept
  nor trashed from there.
- **Link to Immich** (`ImmichLink`): `immich://asset?id=`, to the named app only, else `/photos?at=` on the saved server. Never my.immich.app,
  which would tell the id outside. That app has no link to a date: it opens the photo, whose menu leads to the timeline.
- **Buttons**: `BigButton` for the next step, `SecondButton`, else `SmallButton` with an icon; no bare text button.
- **Icon**: two photos and a bunch of flowers on yellow, sources in `docs/logo`. Never the flower of Immich, a trademark. Themed version
  in `ic_launcher_monochrome` (cut out shapes).
- **Colors**: only the roles of the phone's dynamic scheme (`MaterialTheme.colorScheme`), never a fixed color, except
  black and white around a full screen photo. That screen is dark by day too (`DarkTheme`). Drawings have their own: the visitors, and
  the autumn leaves of the confetti, since blue leaves say nothing of the autumn (`LEAVES`).
- **Seasons** (`Season`): whole months, the country from the time zone, never a place asked nor a network. Null in the tropics and in doubt:
  the app as it always was. Only for drawings, never a holiday, never a hurry. Tests give the season, they never depend on today's.
- User-facing text in English (`values/`) and French (`values-fr/`). README.md in English and docs/fr.md in French say the
  same: change both. The other docs in French, code comments in English that explain why.
- **Logs** (tag `Florilege`): error types and status codes only, never an address, a name or a file name. They are part of
  what the person sends (`Report`), so that nobody needs the log of Android. The same goes for the last failure (`Crash`): class
  names and frames, kept on the phone until the report is made.
- `dev` build type: what testers install, minified like the release. `app/dev.jks` is public, never sign a
  release with it.
- **Test versions**: raise `devBuild` in `version.properties` before handing out an APK; the options show it.
- **Visitors** (`Visits.kt`, `VisitScreens.kt`, `VisitorDrawings.kt`): never beside photos to sort, never over the main buttons,
  nobody when animations are off, nothing to miss. The first ones come early (first opening, second OK). Drawn in code; enum names are stored, never rename them.
  One comes only in its season (`Visitor.season`): not counted in the notebook (`USUAL`) nor shown there before it was met, so that nothing
  is missing the rest of the year. The rare ones (`Visitor.hours`) neither. The very first visitor is never one of these.
- CI: three jobs side by side (scripts, tests, release). `lintVitalRelease` is left out there since `lintRelease` looks for more. The
  cache is written by main only: that is why the CI also runs on main when the build changes.
- **Dependencies**: `gradle/verification-metadata.xml` holds the SHA-256 of each file Gradle downloads; an unknown one stops the
  build. A version changes: run `./gradlew --write-verification-metadata sha256 spotlessCheck test verifyRoborazziDebug lintRelease
  assembleRelease assembleDev`, read the diff (only what was expected), remove what is no longer used, and when `aapt2` changes
  add its `osx` and `windows` files too, by hand. Dependabot's pull requests stay red until this is done on their branch. An update
  made by hand waits too until the version is 7 days old, as for Dependabot. Never turn the check off to get through.
  Gradle may forget a `.module`, which a full cache hides: try once with an empty `GRADLE_USER_HOME` before pushing.
- Actions in the workflows are pinned by hash: `release.yml` runs next to the signing key. Its `tests` and `build` jobs have no secret, no cache
  and a machine each: no test code runs where the APK is built. Only `publish`, without Gradle, signs. A release goes to
  everyone, unless the owner asks otherwise; a pre-release, which no phone is told about, is only for a new feature that may lack polish
  or tests (docs/release.md). After a change in `scripts/release`: `check-scripts.sh`, `test-signing.sh`.
  No `trap` in `signing-lib.sh`: it would run in the caller, whose variables name the key folders.
- `applicationId` `co.milcent.florilege` is forever.
- Changing a weight or a threshold: update docs/moteur.md and say on which answers it was measured.
- **Tests**: strategy in docs/tests.md. A bug gets a test that fails without the fix. A check that has never failed
  proves nothing: see it fail once (`AccessibilityProbeTest`).
- **Way back**: each screen has its `BackHandler`. `followsBack`, at the root, only draws the gesture: one screen at a time, never two.
- **Gestures** always have a button that does the same; what changes by itself is read out (`liveRegion`); the rest in
  docs/ergonomie.md.
- Test pictures: never commit photos of people, never retouch a real face.
