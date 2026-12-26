# CLAUDE.md

Rules for coding assistants and human contributors.

## What this is

An Android app that helps an elderly person sort an Immich 4 library. Stage 1 is a **simulation**: it
compares the engine's choices with the person's and never changes anything. See TODO.md for the stages.

## Commands

```bash
./gradlew spotlessApply                          # ktlint
./gradlew spotlessCheck test lintRelease assembleRelease   # with the next line, all that the CI runs
scripts/ci/check-privacy.sh app/build/outputs/apk/release/app-release-unsigned.apk
```

Kotlin and lint warnings are errors. The CI does not run on each push (counted minutes): run the
commands above before pushing.

## Modules

- `engine`: pure Kotlin, no I/O: candidates, scenes, ranking, evaluation. Documented in docs/moteur.md.
- `faces`: eyes and smile with ONNX Runtime; same code on the JVM (tests) and on Android.
- `immich`: API client, login and key creation, `Simulation` that ties everything together.
- `app`: Compose screens, encrypted key, saved answers.

## Rules

- **Never lose a photo.** In doubt the engine keeps. Nothing is deleted outside the Immich trash, ever.
- **Read-only key** during stage 1 (`Connector.PERMISSIONS`): do not widen it.
- **The password is never stored or logged.** Clear http only to home addresses (`ServerAddress`). No redirect
  is followed: it could carry the key elsewhere.
- **Nothing leaves the home**: no Google service, telemetry, crash reporter or LLM. Do not add MediaPipe
  Tasks (it reports usage to Google) nor ONNX Runtime 1.29+ (to Microsoft); `scripts/ci/check-privacy.sh`
  checks the APK. Photos are never written on the phone.
- **Simple first**: one action per screen, large text and buttons, plain words, no jargon ("API key",
  "server", "cluster"), a word as well as a color. The vote never shows the engine's advice.
- User-facing text in English (`values/`) and French (`values-fr/`). Docs in French, code comments in
  English that explain why.
- `applicationId` `co.milcent.immichtri` is forever.
- Changing a weight or a threshold: update docs/moteur.md and say on which answers it was measured.
- Test pictures: never commit photos of people, never retouch a real face.
