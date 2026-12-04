# Partner Lock

## What it is

An early-unlock gate. When a focus session starts with Partner Lock on, ending it before the timer finishes requires a PIN that only the partner knows.

## Why not "partner's fingerprint"

Android's `BiometricPrompt` reports only success or failure. It never says which enrolled fingerprint matched, and the OS treats every enrolled finger as the same identity. A partner's finger enrolled on your phone also unlocks the phone itself, and you could use it too. So the secret has to be something other than a fingerprint.

## Design (v1: partner PIN, offline)

1. **Setup:** the partner enters a PIN (6+ digits) twice on the user's phone during setup. The app derives a salted hash (see PIN storage scheme) and stores only that. The PIN is never stored or logged (see `CONSTRAINTS.md`).
2. **Unlock:** entering the correct PIN ends the session. The check is constant-time.
3. **Lockout:** wrong attempts back off (e.g. 30 s, 5 min, 1 h, then a cap), persisted so killing the app does not reset the counter.
4. **Changing or removing the PIN** requires the current PIN.
5. **Emergency path:** none that the user alone can trigger. A documented, deliberately inconvenient path (wait out the timer) is the only fallback.

## PIN storage scheme (decided in #4, implemented in `partner-lock/.../pin`)

- **KDF:** PBKDF2WithHmacSHA256 (JDK/Android, no dependency), **600,000 iterations** by default, 32-byte output.
- **Salt:** 16 random bytes (`SecureRandom`) per PIN; the same PIN never hashes the same twice.
- **Stored value:** one string `PBKDF2WithHmacSHA256$<iterations>$<salt b64>$<hash b64>` (`StoredPin.serialize`), written through `SecretStore`. It carries its own parameters, so the iteration count can be raised later: `PinHasher.needsRehash(stored)` is true when stored iterations are below the current count, and the PIN is re-hashed on the next successful unlock.
- **Verify:** re-derive with the stored salt and iterations, compare with `MessageDigest.isEqual` (constant time). Unknown algorithm, out-of-range iterations (1..2,000,000 (bounds the cost of a tampered value)) or malformed/tampered values fail closed (`parse` returns null, `verify` returns false).
- **PIN handling:** 6 to 64 ASCII digits, else `InvalidPinException` (message never contains the PIN). The PIN is passed as `CharArray` and zeroed by `hash` and `verify`; clone it first if it is needed again (e.g. to re-hash after a successful verify). `StoredPin` and `PinHasher` `toString` are redacted.
- **Why not Argon2:** for a 6-digit PIN the real protection is the persisted lockout, not hash cost; Argon2 would add a native dependency for little gain.

## Threat model (honest)

Anchor resists impulse, not determination. The user can still: reboot to safe mode, uninstall, revoke permissions, use ADB, or factory reset. Mitigations that are in scope: device admin to make uninstall harder, re-showing the overlay after reboot, detecting permission revocation and treating it as a lock violation (notify the partner in the remote-approval epic). Out of scope: defeating a device owner who wants out. In particular `Settings.Global.BOOT_COUNT`, the boot id anchor, can be rewritten over ADB by anyone with debugging access, so the anchor is a best-effort signal, not a trusted one.

## Roadmap: remote approval (option 1)

The partner approves from their own phone with their own biometrics. A relay (free-tier Cloudflare Worker) delivers a signed, single-use, short-lived token to the user's phone. Tracked as an epic on the board; it removes the "partner must be physically present" limit and removes the secret from the user's device entirely.

## Lockout policy

`LockoutPolicy` (package `partnerlock.lockout`) persists a `LockoutState` through `LockoutStore`: failed-attempt count, a wall-clock deadline, an elapsed-realtime deadline, the elapsed reading at save time, and the boot id at save time (null when unknown).

- **Ladder:** 3 free wrong attempts, then blocks of 30 s, 5 min, 1 h. "Free" means the first three wrong guesses start no block; the 4th wrong guess is still verified, and the block starts when it is recorded. `freeAttempts` must be >= 0 and every `backoffMillis` entry > 0 (checked at construction); every further failure stays at 1 h. A correct PIN resets everything.
- **Blocked means rejected, not counted:** an attempt during a block does not add to the count or extend the block.
- **Within one boot, elapsed time is authoritative.** The elapsed deadline is monotonic, so setting the wall clock forward or backward changes nothing.
- **Boot id anchor:** an injectable `BootIdProvider` (default `Unavailable`, returns null) names the current boot; the app implements it (`BootCountProvider`) with `Settings.Global.BOOT_COUNT`, persisted by `SecretLockoutStore` as optional `boot=` and `credit=` lines (old records load with no boot id; malformed or non-positive values throw). The id is persisted in `LockoutState.bootId` on every save. A provider that returns null or throws means "unknown" (never an error, never credit) and keeps the last known anchor.
- **Reboot detection:** when the saved and current ids are both known, a different id is a reboot and the same id is the same boot, whatever the elapsed counter says. Otherwise (no provider, old saved state, unreadable id) a current elapsed reading below the saved one means a reboot.
- **Same boot:** elapsed time is authoritative (monotonic), so wall-clock changes change nothing. With an anchored state the remaining time is also capped at the block as granted.
- **After a reboot:** remaining = max(wall deadline - now, original - uptime - allowance), then clamped to [0, original block]. Uptime is the elapsed reading since boot; the allowance (`rebootWallCreditMillis`, default 5 min) bounds the credit for time powered off. A wall clock set forward before the first check therefore cannot buy more than the per-block allowance plus uptime; an honest short power-off is still credited. The deadline is rebased and stamped with the new id at once, so later wall changes are ignored. A state saved without an id (default provider, or written before this field existed) keeps the old rule: remaining = wall deadline - now, clamped to the original block.
- **Unsure cases keep the block.** A wall clock set back before a reboot is capped at the original block length, so it cannot shorten the block and cannot extend it past what was granted. Block time is never credited from anything but one of the two clocks.
- **Known limits:** without a boot id (no provider, or the boot count unreadable or non-positive), moving the wall clock forward after a reboot before the first check shortens that one block, and a reboot that leaves the new elapsed reading at or above the saved one is not detected (credits elapsed; errs longer). With the anchor, cycling reboots with a forward clock gains the allowance once per block plus real uptime; honest long power-offs are under-credited (errs longer). Within the "impulse, not determination" threat model above.
- **Counting:** call `beginAttempt()` before comparing the PIN. It persists the count first, so killing the process mid-check cannot skip a failure; `recordSuccess()` resets. `LockoutStore.load()` must throw on corruption, never return a fresh state.
- **Concurrency:** every `LockoutPolicy` method runs under one process-wide lock, so several instances on one store (activity + service) cannot both read failures=N and both save N+1. This covers one process only; a store shared across processes must make load/save atomic itself.
- **Fail closed:** callers should use `tryBeginAttempt()`, which returns `AttemptResult.Blocked` (with the cause) on any exception from the store or policy, and `Allowed` only after the attempt was counted and persisted. `beginAttempt()` itself throws; a caller that catches and proceeds fails open, which is a bug. Treat only `Allowed` as permission (match `is Allowed`); a `Blocked` with an error has `remainingMillis` 0. `remainingBlockMillis()` also throws on store failure, so a caller that catches it must treat that as blocked. Corrupt saved state never crashes the reboot path: an impossible block length is capped at the longest backoff step.

## App wiring limits

- **Known bypass:** a locked session persisted before a reboot is restored by crediting wall time since the save. Setting the clock forward past the session length and rebooting completes it without the PIN (no trusted time offline). Within the "impulse, not determination" threat model.
- **Unrestorable persisted session:** if the saved snapshot cannot be rebuilt, the app keeps the saved block list and lock flag enforced with a maximum-length replacement session and leaves the record on disk (never "no session").

