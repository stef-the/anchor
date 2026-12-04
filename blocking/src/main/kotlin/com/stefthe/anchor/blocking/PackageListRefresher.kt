package com.stefthe.anchor.blocking

/** The packages that must never count as a blocked app: the current home launcher(s) and enabled keyboards. */
data class PackageLists(
    val launchers: Set<String>,
    val inputMethods: Set<String>,
) {
    fun transient(): Set<String> = transientPackages(inputMethods)

    fun ignored(ownPackage: String): Set<String> = defaultIgnoredPackages(ownPackage, launchers, transient())
}

/**
 * Keeps [current] in step with the system. [refresh] re-resolves at most once per
 * [minIntervalMillis] unless forced, and keeps the previous lists if resolving throws.
 */
class PackageListRefresher(
    private val resolve: () -> PackageLists,
    private val now: () -> Long,
    private val minIntervalMillis: Long,
) {
    private var lastResolved = now()

    var current: PackageLists = runCatching(resolve).getOrDefault(PackageLists(emptySet(), emptySet()))
        private set

    /** True if the lists changed. */
    @Synchronized
    fun refresh(force: Boolean = false): Boolean {
        val t = now()
        if (!force && t - lastResolved < minIntervalMillis) return false
        lastResolved = t
        val next = runCatching(resolve).getOrDefault(current)
        return (next != current).also { current = next }
    }
}
