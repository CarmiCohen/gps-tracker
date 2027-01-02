package com.jd.app.monitor

import androidx.room.*
import com.jd.core.shared.RowStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * MonitorDatabase: Stores telemetry for both the local user and the remote tracker.
 * A unique sequenceId keeps a backfilled row from being stored twice.
 */
const val MAX_TRAIL_POINTS = 1000

/**
 * The safety cap of rows per trail, above the 31 days the thinning keeps (ISSUE-NOV27.1-O168): a full day at one row a
 * second plus the thinned older days.
 */
const val MAX_STORED_TRAIL_POINTS = 100_000

/** Also a row of the settings file (ISSUE-NOV10.8-O80). */
@Serializable
@Entity(
    tableName = "trails",
    primaryKeys = ["trackerId", "timestamp", "sequenceId"],
    indices = [Index(value = ["trackerId", "sequenceId"], unique = true)]
)
data class TrailEntity(
    val trackerId: String,
    val timestamp: Long,
    val sequenceId: Long, // Forensic monotonic counter
    val lat: Double,
    val lng: Double,
    val accuracy: Float,
    /** The row's [RowStatus.code], as stored; read it as [rowStatus]. */
    val status: String,
    val isLocalUser: Boolean = false,
    /**
     * The Sensor's own verdict that the tracker is out of the home area (ISSUE-DEC6.4-O209), from the row's `breach`;
     * null when unknown: a backfilled row, a row from a Sensor before Dec2.12 or stored before Dec6.4.
     */
    val isOutsideHome: Boolean? = null
)

/** What the stored row means (ISSUE-DEC27.16-O352 (24)). */
val TrailEntity.rowStatus: RowStatus get() = RowStatus.fromWire(status)

/** A run of missing sequence numbers, both ends included. */
data class SequenceGap(val firstMissing: Long, val lastMissing: Long)

@Dao
interface TrailDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(trail: TrailEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(trails: List<TrailEntity>)

    @Query("SELECT * FROM trails WHERE trackerId = :id ORDER BY timestamp DESC LIMIT $MAX_TRAIL_POINTS")
    fun getTrail(id: String): Flow<List<TrailEntity>>

    /** Every stored row of one trail, for the map's thinned older part (ISSUE-DEC3.1-O196). */
    @Query("SELECT * FROM trails WHERE trackerId = :id")
    suspend fun getAllRows(id: String): List<TrailEntity>

    @Query("SELECT sequenceId FROM trails WHERE trackerId = :id AND isLocalUser = 0 ORDER BY sequenceId DESC LIMIT 1")
    suspend fun getLastSequenceId(id: String): Long?

    @Query("SELECT MIN(sequenceId) FROM trails WHERE trackerId = :id AND isLocalUser = 0")
    suspend fun getFirstSequenceId(id: String): Long?

    @Query("SELECT COUNT(*) FROM trails WHERE trackerId = :id AND isLocalUser = 0")
    suspend fun countRows(id: String): Int

    /** The Sensor's distinct sequences stored from [from] to [to] (ISSUE-JAN1.11-O393). */
    @Query("SELECT COUNT(DISTINCT sequenceId) FROM trails WHERE trackerId = :id AND isLocalUser = 0 AND sequenceId BETWEEN :from AND :to")
    suspend fun countSequencesBetween(id: String, from: Long, to: Long): Long

    /** The sequence of the oldest row by time: the next row [pruneOldestRows] deletes (ISSUE-NOV15.6-O100 part 6). */
    @Query("SELECT sequenceId FROM trails WHERE trackerId = :id AND isLocalUser = 0 ORDER BY timestamp ASC LIMIT 1")
    suspend fun getOldestSequenceId(id: String): Long?

    /**
     * Returns every hole between stored rows, newest first. The table is the only record of
     * what is missing, so a hole stays findable until it is filled (ISSUE-NOV6.3-O32).
     * A hole with both sides older than [thinnedUpToMs] was made by thinning and is left out (ISSUE-NOV27.1-O168).
     * Uses the unique index. Window functions are avoided: they need API 30 and minSdk is 26.
     * The alias `kept` must not be an SQLite keyword (`stored` is one; Room's parser rejects it, O72).
     */
    @Query(
        """
        SELECT firstMissing, lastMissing FROM (
            SELECT kept.sequenceId + 1 AS firstMissing, kept.timestamp AS lowerMs,
                (SELECT MIN(later.sequenceId) FROM trails later
                 WHERE later.trackerId = :id AND later.isLocalUser = 0
                 AND later.sequenceId > kept.sequenceId) - 1 AS lastMissing
            FROM trails kept
            WHERE kept.trackerId = :id AND kept.isLocalUser = 0
            AND kept.sequenceId < (SELECT MAX(sequenceId) FROM trails WHERE trackerId = :id AND isLocalUser = 0)
            AND NOT EXISTS (
                SELECT 1 FROM trails adjacent
                WHERE adjacent.trackerId = :id AND adjacent.isLocalUser = 0
                AND adjacent.sequenceId = kept.sequenceId + 1
            )
        ) hole
        WHERE hole.lowerMs >= :thinnedUpToMs OR (
            SELECT above.timestamp FROM trails above
            WHERE above.trackerId = :id AND above.isLocalUser = 0 AND above.sequenceId = hole.lastMissing + 1
        ) >= :thinnedUpToMs
        ORDER BY firstMissing DESC
        """
    )
    suspend fun getSequenceGaps(id: String, thinnedUpToMs: Long = Long.MIN_VALUE): List<SequenceGap>

    /** The time of the row with the lowest sequence, the upper side of a missing start (ISSUE-NOV27.1-O168). */
    @Query("SELECT timestamp FROM trails WHERE trackerId = :id AND isLocalUser = 0 ORDER BY sequenceId ASC LIMIT 1")
    suspend fun getFirstSequenceTime(id: String): Long?

    /** The rows of one trail, the Sensor's or this phone's own, older than [beforeMs]: the rows thinning looks at. */
    @Query("SELECT * FROM trails WHERE trackerId = :id AND isLocalUser = :isLocalUser AND timestamp < :beforeMs")
    suspend fun getRowsBefore(id: String, isLocalUser: Boolean, beforeMs: Long): List<TrailEntity>

    @Delete
    suspend fun deleteRows(rows: List<TrailEntity>): Int

    /**
     * Files this Monitor's own rows of ID [from] under its new ID [to] (ISSUE-NOV22.7-O135); a row [to] already holds at
     * the same time is replaced. The Sensor's rows stay where they are.
     */
    @Query("UPDATE OR REPLACE trails SET trackerId = :to WHERE trackerId = :from AND isLocalUser = 1")
    suspend fun moveLocalTrail(from: String, to: String)

    /** Files the Sensor's rows of ID [from] under its new ID [to]: the Sensor renamed itself (ISSUE-JAN1.2-O386). */
    @Query("UPDATE OR REPLACE trails SET trackerId = :to WHERE trackerId = :from AND isLocalUser = 0")
    suspend fun moveSensorTrail(from: String, to: String)

    /**
     * The rows older than [beforeMs] of the Sensor's trails ([sensor]) and this phone's own ([own]), of every tracker
     * (ISSUE-NOV27.1-O167); [beforeMs] `Long.MAX_VALUE` counts them all.
     */
    @Query("SELECT COUNT(*) FROM trails WHERE ((:sensor AND isLocalUser = 0) OR (:own AND isLocalUser = 1)) AND timestamp < :beforeMs")
    suspend fun countRowsBefore(sensor: Boolean, own: Boolean, beforeMs: Long): Int

    /** Deletes the rows [countRowsBefore] counts and returns their number: the map CLEAR's kept span (ISSUE-NOV27.1-O167). */
    @Query("DELETE FROM trails WHERE ((:sensor AND isLocalUser = 0) OR (:own AND isLocalUser = 1)) AND timestamp < :beforeMs")
    suspend fun deleteRowsBefore(sensor: Boolean, own: Boolean, beforeMs: Long): Int

    /** Every stored row, for the settings file (ISSUE-NOV10.8-O80). */
    @Query("SELECT * FROM trails")
    suspend fun getAll(): List<TrailEntity>

    @Query("SELECT DISTINCT trackerId FROM trails")
    suspend fun getTrackerIds(): List<String>

    /**
     * Keeps the newest [keep] rows of one tracker and returns the number deleted.
     * Limited by count, not age, so a tracker always keeps its newest rows and
     * [getLastSequenceId] cannot fall to 0 and request a full backfill.
     * The primary key makes timestamps unique per tracker and serves this lookup.
     * With [keep] rows or fewer the lookup is NULL and nothing is deleted.
     */
    @Query(
        """
        DELETE FROM trails WHERE trackerId = :id AND timestamp <= (
            SELECT timestamp FROM trails WHERE trackerId = :id
            ORDER BY timestamp DESC LIMIT 1 OFFSET :keep
        )
        """
    )
    suspend fun pruneOldestRows(id: String, keep: Int): Int

    /** The time up to which [pruneOldestRows] would delete, or null when it deletes nothing (ISSUE-NOV25.22-O145). */
    @Query("SELECT timestamp FROM trails WHERE trackerId = :id ORDER BY timestamp DESC LIMIT 1 OFFSET :keep")
    suspend fun getPruneCutoff(id: String, keep: Int): Long?

    @Query("SELECT MIN(timestamp) FROM trails WHERE trackerId = :id")
    suspend fun getOldestTime(id: String): Long?

    @Query("SELECT * FROM trails WHERE trackerId = :id AND timestamp <= :upToMs")
    suspend fun getRowsUpTo(id: String, upToMs: Long): List<TrailEntity>

    /** One trail's rows of [fromMs] until before [toMs]: a day for the archive (ISSUE-NOV25.22-O145). */
    @Query("SELECT * FROM trails WHERE trackerId = :id AND timestamp >= :fromMs AND timestamp < :toMs ORDER BY timestamp")
    suspend fun getRowsBetween(id: String, fromMs: Long, toMs: Long): List<TrailEntity>
}

@Database(entities = [TrailEntity::class], version = 5, exportSchema = false)
abstract class MonitorDatabase : RoomDatabase() {
    abstract fun trailDao(): TrailDao
}

/** Adds [TrailEntity.isOutsideHome] and keeps the stored trails (ISSUE-DEC6.4-O209). */
val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE trails ADD COLUMN isOutsideHome INTEGER")
    }
}
