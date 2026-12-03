# Anchor

Free, open-source focus and app-blocking for Android, with a **Partner Lock**: a PIN only your partner knows gates early unlock of a focus session. Pixel first.

Status: design and scaffolding. No release yet. See the [project board](https://github.com/users/stef-the/projects/3) and `docs/`.

## How it works

1. Pick apps and a schedule or timer. Anchor blocks them with a full-screen overlay while the timer runs.
2. To make the timer hard to cheat, your partner sets a PIN on your phone. You never see it.
3. Ending a session early needs that PIN. Wrong guesses lock you out for progressively longer.

Anchor is self-restraint, not security against someone determined to bypass it. See [`docs/partner-lock.md`](docs/partner-lock.md) for the honest threat model.

## Docs

- [`docs/architecture.md`](docs/architecture.md) modules and data flow
- [`docs/partner-lock.md`](docs/partner-lock.md) design, threat model, remote approval roadmap
- [`CONSTRAINTS.md`](CONSTRAINTS.md) quality bar and coverage tiers
- [`CONTRIBUTING.md`](CONTRIBUTING.md) branch and PR workflow
- [`CLAUDE.md`](CLAUDE.md) rules for coding agents working this repo

## Build

Requires JDK 17 and the Android SDK. Once the Gradle project lands: `./gradlew assembleDebug`.

## License

MIT. Anchor is an independent project and is not affiliated with or derived from any commercial app.
