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

## Permissions (all justified in onboarding)

Accessibility service, usage access (fallback detection), display over other apps, notifications, device admin (optional, uninstall resistance).
