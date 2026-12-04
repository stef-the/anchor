package com.stefthe.anchor.app

import com.stefthe.anchor.core.SessionSnapshot
import com.stefthe.anchor.core.SessionState
import com.stefthe.anchor.partnerlock.SecretStore
import java.io.IOException

/**
 * Everything needed to resume a session after process death. The block list is frozen here at start
 * so editing the saved list mid-session cannot weaken a locked session.
 */
data class SessionRecord(
    val snapshot: SessionSnapshot,
    val blockList: Set<String>,
    val partnerLock: Boolean,
)

sealed interface SessionLoad {
    data object None : SessionLoad

    /** A record exists but cannot be read; nothing can be enforced from it. */
    data object Corrupt : SessionLoad

    class Found(
        val record: SessionRecord,
    ) : SessionLoad
}

private const val SESSION_VERSION = "session1"

/** Persists the live session through an authenticated [SecretStore]; the format is private to this class. */
class SessionStore(
    private val secret: SecretStore,
) {
    fun load(): SessionLoad =
        try {
            val raw = secret.read()
            val record = raw?.let { parse(String(it, Charsets.UTF_8)) }
            when {
                raw == null -> SessionLoad.None
                record == null -> SessionLoad.Corrupt
                else -> SessionLoad.Found(record)
            }
        } catch (_: IOException) {
            SessionLoad.Corrupt
        }

    fun save(record: SessionRecord) {
        val s = record.snapshot
        val lines =
            listOf(
                SESSION_VERSION,
                "state=${s.state.name}",
                "started=${s.startedAtMillis}",
                "duration=${s.durationMillis}",
                "consumed=${s.consumedMillis}",
                "elapsed=${s.savedElapsedMillis}",
                "wall=${s.savedWallMillis}",
                "lock=${record.partnerLock}",
            ) + record.blockList.sorted().map { "app=$it" }
        secret.write(lines.joinToString("\n").toByteArray(Charsets.UTF_8))
    }

    fun clear() = secret.clear()

    private fun parse(text: String): SessionRecord? = runCatching { decode(text) }.getOrNull()

    private fun decode(text: String): SessionRecord {
        val lines = text.split('\n')
        check(lines[0] == SESSION_VERSION)
        val fields = lines.drop(1).associate { it.substringBefore('=') to it.substringAfter('=') }

        fun long(name: String) = checkNotNull(fields[name]?.toLongOrNull())
        val snapshot =
            SessionSnapshot(
                SessionState.valueOf(checkNotNull(fields["state"])),
                long("started"),
                long("duration"),
                long("consumed"),
                long("elapsed"),
                long("wall"),
            )
        // A missing or unreadable lock mode fails closed: the session comes back locked.
        val apps = lines.filter { it.startsWith("app=") }.map { it.removePrefix("app=") }.toSet()
        return SessionRecord(snapshot, apps, fields["lock"]?.toBooleanStrictOrNull() ?: true)
    }
}
