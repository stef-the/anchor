package com.stefthe.anchor.blocking

import com.stefthe.anchor.core.Session
import com.stefthe.anchor.core.SessionState

/** Answers "should this foreground package be blocked now". Fails open for ignored packages. */
class BlockDecider(
    private val session: Session,
    private val blockList: Set<String>,
    private val ignored: Set<String>,
) {
    fun shouldBlock(packageName: String): Boolean =
        session.state == SessionState.Active && packageName !in ignored && packageName in blockList
}
