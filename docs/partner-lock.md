# Partner Lock

## What it is

An early-unlock gate. When a focus session starts with Partner Lock on, ending it before the timer finishes requires a PIN that only the partner knows.

## Why not "partner's fingerprint"

Android's `BiometricPrompt` reports only success or failure. It never says which enrolled fingerprint matched, and the OS treats every enrolled finger as the same identity. A partner's finger enrolled on your phone also unlocks the phone itself, and you could use it too. So the secret has to be something other than a fingerprint.

## Design (v1: partner PIN, offline)

1. **Setup:** the partner enters a PIN (6+ digits) twice on the user's phone during setup. The app derives a salted hash and stores only that. The PIN is never stored or logged (see `CONSTRAINTS.md`).
2. **Unlock:** entering the correct PIN ends the session. The check is constant-time.
3. **Lockout:** wrong attempts back off (e.g. 30 s, 5 min, 1 h, then a cap), persisted so killing the app does not reset the counter.
4. **Changing or removing the PIN** requires the current PIN.
5. **Emergency path:** none that the user alone can trigger. A documented, deliberately inconvenient path (wait out the timer) is the only fallback.

## Threat model (honest)

Anchor resists impulse, not determination. The user can still: reboot to safe mode, uninstall, revoke permissions, use ADB, or factory reset. Mitigations that are in scope: device admin to make uninstall harder, re-showing the overlay after reboot, detecting permission revocation and treating it as a lock violation (notify the partner in the remote-approval epic). Out of scope: defeating a device owner who wants out.

## Roadmap: remote approval (option 1)

The partner approves from their own phone with their own biometrics. A relay (free-tier Cloudflare Worker) delivers a signed, single-use, short-lived token to the user's phone. Tracked as an epic on the board; it removes the "partner must be physically present" limit and removes the secret from the user's device entirely.

## Lockout policy

`LockoutPolicy` (package `partnerlock.lockout`) persists a `LockoutState` through `LockoutStore`: failed-attempt count, a wall-clock deadline, an elapsed-realtime deadline, and the elapsed reading at save time.

- **Ladder:** 3 free wrong attempts, then blocks of 30 s, 5 min, 1 h; every further failure stays at 1 h. A correct PIN resets everything.
- **Blocked means rejected, not counted:** an attempt during a block does not add to the count or extend the block.
- **Within one boot, elapsed time is authoritative.** The elapsed deadline is monotonic, so setting the wall clock forward or backward changes nothing.
- **Reboot detection:** the elapsed counter restarts at boot, so a current elapsed reading below the saved one means a reboot. Then only the wall deadline survives: remaining = wall deadline - now, floored at 0, and the elapsed deadline is rebased immediately so later wall changes are ignored again.
- **Unsure cases keep the block.** A wall clock set back before a reboot is capped at the original block length, so it cannot shorten the block and cannot extend it past what was granted. Block time is never credited from anything but one of the two clocks.
- **Known limit:** moving the wall clock forward after a reboot but before the first check shortens that one block (no trusted time source offline). A reboot that leaves the new elapsed reading at or above the saved one (failure within the first minutes of boot, reboot, quick check) is not detected and credits the elapsed counter instead; this errs toward a longer block. Both are within the "impulse, not determination" threat model above.
- **Counting:** call `beginAttempt()` before comparing the PIN. It persists the count first, so killing the process mid-check cannot skip a failure; `recordSuccess()` resets. `LockoutStore.load()` must throw on corruption, never return a fresh state.
