# Constraints

The project's quality bar. It applies to every agent and human. **Do not weaken it to make a change pass.** Widen scope or ask before lowering a number.

## Floor (always enforced)

- No new suppressions: `@Suppress` without a linked issue, `@Ignore`d tests, `// TODO: fix later` in place of real handling.
- No unimplemented stubs (`TODO()`, empty `catch`) on a merged path.
- No skipped or deleted tests without a reason in the commit message.
- No secrets in source or history (gitleaks in CI).
- **The partner PIN is never stored or logged in plaintext.** Store only a salted, slow hash (PBKDF2/Argon2 params in `docs/partner-lock.md`); compare in constant time. A leaked backup or a debug log must never yield the PIN.
- **Test-first for `core` and `partner-lock` logic** (state machine, PIN verifier, lockout/backoff). These are the paths where a wrong answer means a lock that opens when it shouldn't, or never opens.
- No analytics, ad or network SDKs. The app works fully offline and requests only the permissions it needs.

## Enforced with numbers

| Dimension | Rule | Checked by | Runs at |
|---|---|---|---|
| Lint/format | zero ktlint + detekt findings | `./gradlew ktlintCheck detekt` | every edit, CI |
| Tests | all unit tests green | `./gradlew testDebugUnitTest` | Stop hook (`:core`), CI |
| Coverage, critical (`core`, `partner-lock`) | line >= 90% | JaCoCo verification | CI, every PR |
| Coverage, glue (`blocking`, `app`) | line >= 50% | JaCoCo verification | CI, every PR |
| Secrets | none in source or history | `gitleaks detect --redact` | CI |
| Dependency vulns | nothing CVSS >= 7.0 | osv-scanner | CI, PR diff |
| Build | debug APK assembles | `./gradlew assembleDebug` | CI |

Android-framework glue (AccessibilityService, overlay, permissions) needs a device or emulator, so its bar is lower than pure logic by design. Push logic out of glue into `core` rather than lowering the number.

The Gradle-based rows start enforcing when the bootstrap issue lands the project. Until then CI skips them and the floor still applies.

## Measured, not yet enforced

Cold-start time and battery cost of the foreground watcher. Baseline on the Pixel first, then add a number here.
