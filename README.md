# VocalLab

> An open-source English speaking practice app for Android, built around one
> daily habit: say one thing clearly, every day.

![Platform](https://img.shields.io/badge/platform-Android-green)
![Status](https://img.shields.io/badge/status-active%20development-teal)

VocalLab is a personal speaking coach. You read a sentence aloud, get an AI
pronunciation report (accuracy, fluency, intonation, rhythm), and receive
exactly one next action. Scenario dialogues correct only the single error
that most hurts understanding, then ask one follow-up question — output
first, correction second.

## Features

- **Shadowing studio** — sentence library with TTS reference audio, recording,
  AI scoring report, and a single routed next step based on your weakest item
- **Scenario dialogue** — multi-turn conversation practice (daily standup,
  explaining a PR, code review, IELTS-style topics, and more)
- **Growth profile** — cloud-synced practice history with per-sentence
  reports, weak-word tracking, and mastery bands
- **Bring your own AI** — Firebase AI Logic by default, or bind your own
  API key / OpenAI-compatible endpoint locally at runtime; no key is ever
  packaged into the APK
- **Privacy** — recordings stay on device by default; Firestore rules are
  default-deny with per-user isolation

## Build

Requirements: JDK 17+, Android SDK. Clone and build with Gradle:

```bash
./gradlew assembleDebug
```

`google-services.json` is not included in this repository; supply your own
Firebase project configuration to enable cloud features, or run the
local-only paths.

## Notes

- Scores are AI single-sentence pronunciation scores across four items.
  They are not IELTS or any other exam scores.
- Practice material uses only public or self-written examples.

## License

Personal open-source project. See repository files for details.
