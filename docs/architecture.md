# Architecture

Kotlin, Jetpack Compose, single Gradle build, minSdk 29 (Pixel first; target the latest Android).

| Module | Responsibility | Android deps | Coverage bar |
|---|---|---|---|
| `core` | Pure Kotlin: session state machine, schedules, block-list rules, clock abstraction | none (JVM) | 90% |
| `partner-lock` | PIN hashing and verification, lockout/backoff policy, lock state | Keystore behind an interface | 90% |
| `blocking` | Foreground-app detection (AccessibilityService, UsageStats), overlay, boot/restart recovery | heavy | 50% |
| `app` | Compose UI, onboarding and permission flows, settings, persistence wiring | heavy | 50% |

## Rules of the road

- Logic lives in `core` / `partner-lock` so it is JVM-testable. `blocking` and `app` stay thin.
- Time comes from an injected `Clock`. No `System.currentTimeMillis()` in logic.
- Persistence sits behind interfaces; the PIN verifier and lock state have an in-memory fake for tests.

## Data flow

```
foreground app change (AccessibilityService)
  -> blocking: is a session active and is this app on the list? (core)
  -> yes: show overlay
overlay "end early" -> partner-lock.verify(pin) -> core.endSession()
```

## Session timing (clock tamper and reboot)

`Session` mirrors the lockout policy in `docs/partner-lock.md`.

- **Live session: elapsed only.** Remaining time comes from the monotonic counter, so setting the wall clock forward or back changes nothing.
- **Snapshot carries progress, not a start time:** `consumedMillis` (elapsed used at save) plus the elapsed and wall readings at save.
- **Restore, same boot** (current elapsed >= saved elapsed): remaining = duration - consumed - (elapsed - saved elapsed). The wall clock is ignored.
- **Restore, reboot detected** (current elapsed < saved elapsed, the counter restarted): credit the wall time since save only if it moved forward; a wall clock set back credits nothing, so the session stays active and is never shortened. Repeated reboots accumulate progress in the snapshot.
- **Never shorten when unsure:** corrupt progress and wall credit are clamped to [0, duration] (no overflow); elapsed going backwards inside a boot cannot make remaining exceed the duration.
- **Known limits (impulse, not determination):** a forward wall jump before the first restore after a reboot shortens the session (no trusted offline time); a reboot whose new elapsed reading is not below the saved one is not detected and credits only elapsed time, which errs toward a longer session. Time between the last save and a reboot is also not credited (stale snapshot), again erring long.
- **Threading:** `Session` is internally `@Synchronized` (blocking service reads, UI writes). The `EarlyEndPolicy` runs under the lock and must not call back into the session from another thread.

## Permissions (all justified in onboarding)

Accessibility service, usage access (fallback detection), display over other apps, notifications, device admin (optional, uninstall resistance).
