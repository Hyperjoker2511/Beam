package com.hyperjoker.beam.server

import java.security.SecureRandom
import java.util.Random

/**
 * Short-lived 4-digit share codes. Each code points to one or more file ids.
 * Codes are kept in memory only. Restarting Beam ends every open link.
 */
data class ShareEntry(
    val code: String,
    val fileIds: List<String>,
    val createdAt: Long,
    val expiresAt: Long,
)

class ShareRegistry(
    private val now: () -> Long = { System.currentTimeMillis() },
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val random: Random = SecureRandom(),
    private val maxOpenShares: Int = 64,
) {
    private val shares = LinkedHashMap<String, ShareEntry>()

    @Synchronized
    fun create(fileIds: List<String>): ShareEntry {
        val uniqueIds = fileIds.distinct()
        require(uniqueIds.isNotEmpty()) { "Pick at least one file to share." }
        prune()

        var code: String? = null
        repeat(80) {
            val candidate = (1000 + random.nextInt(9000)).toString()
            if (!shares.containsKey(candidate)) {
                code = candidate
                return@repeat
            }
        }
        if (code == null) {
            for (candidate in 1000..9999) {
                val text = candidate.toString()
                if (!shares.containsKey(text)) {
                    code = text
                    break
                }
            }
        }
        val finalCode = code ?: throw IllegalStateException("There are too many open links. Close one and try again.")

        while (shares.size >= maxOpenShares) {
            shares.remove(shares.keys.first())
        }
        val createdAt = now()
        val entry = ShareEntry(
            code = finalCode,
            fileIds = uniqueIds,
            createdAt = createdAt,
            expiresAt = createdAt + ttlMs,
        )
        shares[finalCode] = entry
        return entry
    }

    @Synchronized
    fun get(code: String): ShareEntry? {
        prune()
        return shares[code]
    }

    @Synchronized
    fun revoke(code: String): Boolean = shares.remove(code) != null

    @Synchronized
    fun prune() {
        val current = now()
        val iterator = shares.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.expiresAt <= current) iterator.remove()
        }
    }

    companion object {
        const val DEFAULT_TTL_MS: Long = 6L * 60L * 60L * 1000L
    }
}
