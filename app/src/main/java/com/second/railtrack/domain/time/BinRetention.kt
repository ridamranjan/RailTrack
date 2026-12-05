
package com.second.railtrack.domain.time

/**
 * Retention is measured from the time a reservation
 * was moved into the Bin.
 *
 * One day represents an elapsed period of 24 hours.
 *
 * Retention calculations use epoch milliseconds,
 * independently of the selected railway time zone
 * or device date and time formatting preferences.
 */
enum class BinRetention(
    val days: Int?
) {
    DAYS_7(7),
    DAYS_15(15),
    DAYS_30(30),
    DAYS_60(60),
    DAYS_90(90),
    NEVER(null);

    val durationMillis: Long?
        get() = days?.toLong()?.times(MILLIS_PER_DAY)

    /**
     * Inclusive cutoff for the database purge operation.
     *
     * A null cutoff means automatic deletion is disabled.
     *
     * A negative cutoff is safe when the supplied current
     * time is earlier than one complete retention period:
     * valid non-negative trash timestamps cannot match it.
     */
    fun cutoffMillis(
        nowMillis: Long
    ): Long? {
        require(nowMillis >= 0L)

        return durationMillis?.let {
            nowMillis - it
        }
    }

    /**
     * Calculate the exact expiration boundary.
     *
     * Null means either automatic deletion is disabled
     * or the expiration cannot be represented as a Long.
     *
     * Overflow must never produce an earlier deadline.
     */
    fun expiresAtMillis(
        trashedAtMillis: Long
    ): Long? {
        require(trashedAtMillis >= 0L)

        val duration =
            durationMillis ?: return null

        if (
            trashedAtMillis >
            Long.MAX_VALUE - duration
        ) {
            return null
        }

        return trashedAtMillis + duration
    }

    /**
     * An item becomes eligible at the exact cutoff.
     *
     * A clock rollback does not make an item expire
     * before the required elapsed timestamp boundary.
     */
    fun isExpired(
        trashedAtMillis: Long,
        nowMillis: Long
    ): Boolean {
        require(trashedAtMillis >= 0L)

        val cutoff =
            cutoffMillis(nowMillis) ?: return false

        return trashedAtMillis <= cutoff
    }

    companion object {

        const val MILLIS_PER_DAY =
            86_400_000L

        val DEFAULT =
            DAYS_30

        /**
         * A missing preference uses the intended
         * 30-day default.
         *
         * An unrecognized stored value disables automatic
         * deletion rather than guessing a destructive policy.
         */
        fun fromStoredName(
            name: String?
        ): BinRetention =
            if (name == null) {
                DEFAULT
            } else {
                entries.firstOrNull {
                    it.name == name
                } ?: NEVER
            }
    }
}
