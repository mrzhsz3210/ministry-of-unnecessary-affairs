package com.nolan.ministry.data

import android.content.Context
import androidx.room.*
import com.nolan.ministry.domain.*
import java.util.concurrent.Callable
import java.security.SecureRandom

@Entity(tableName = "office")
data class OfficeRow(
    @PrimaryKey val slot: Int = 1, val revision: Long, val day: Int, val nextId: Long, val seed: Long,
    @Embedded val metrics: Metrics, val closedTotal: Long, val closedToday: Int, val hiddenSeen: Boolean
)

@Entity(tableName = "pending", primaryKeys = ["id"])
data class PendingRow(@Embedded val dossier: Dossier)

@Entity(tableName = "journal", indices = [Index("caseId"), Index("kind"), Index("day")])
data class JournalRow(
    @PrimaryKey(autoGenerate = true) val serial: Long = 0,
    val day: Int, val kind: EntryKind, val title: String, val body: String,
    val caseId: Long?, val templateKey: String?, @Embedded(prefix = "change_") val delta: Delta,
    @Embedded(prefix = "original_") val dossier: Dossier?, val action: Action?
) {
    companion object {
        fun from(e: Entry) = JournalRow(0, e.day, e.kind, e.title, e.body, e.caseId, e.templateKey, e.delta, e.dossier, e.action)
    }
}

enum class Shelf(val label: String, val kinds: List<EntryKind>) {
    CLOSED("结案卷宗", listOf(EntryKind.CLOSURE)),
    LEDGER("办文记录", listOf(EntryKind.DECISION, EntryKind.RETURN, EntryKind.CLOSURE)),
    NEWS("日报与事件", listOf(EntryKind.SETTLEMENT, EntryKind.EVENT, EntryKind.SECRET))
}

@Dao
interface MinistryDao {
    @Query("SELECT * FROM office WHERE slot = 1") fun office(): OfficeRow?
    @Query("SELECT * FROM pending ORDER BY id") fun pending(): List<PendingRow>
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putOffice(row: OfficeRow)
    @Insert fun addPending(rows: List<PendingRow>)
    @Query("DELETE FROM pending") fun clearPending()
    @Insert fun append(rows: List<JournalRow>)
    @Query("DELETE FROM journal") fun clearJournal()
    @Query("SELECT * FROM journal WHERE kind IN (:kinds) AND serial < :before ORDER BY serial DESC LIMIT :limit")
    fun page(kinds: List<EntryKind>, before: Long, limit: Int): List<JournalRow>
    @Query("SELECT * FROM journal WHERE caseId = :id ORDER BY serial") fun trail(id: Long): List<JournalRow>
    @Query("SELECT * FROM journal WHERE kind = 'SETTLEMENT' ORDER BY serial DESC LIMIT 1") fun latestBalance(): JournalRow?
}

@Database(entities = [OfficeRow::class, PendingRow::class, JournalRow::class], version = 1, exportSchema = false)
abstract class MinistryDatabase : RoomDatabase() {
    abstract fun desk(): MinistryDao

    companion object {
        @Volatile private var instance: MinistryDatabase? = null
        fun get(context: Context): MinistryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, MinistryDatabase::class.java, "ministry.db")
                .build().also { instance = it }
        }
    }
}

data class SavedOffice(val state: GameState, val revision: Long, val latestBalance: JournalRow?)
data class Receipt(val office: SavedOffice, val entries: List<Entry>)

class MinistryStore(private val db: MinistryDatabase, private val nextSeed: () -> Long = { SecureRandom().nextLong() }) {
    private val dao = db.desk()

    private fun <T> atomic(block: () -> T): T = db.runInTransaction(Callable { block() })

    private fun read(row: OfficeRow) = SavedOffice(
        GameState(row.day, row.nextId, row.seed, row.metrics, dao.pending().map { it.dossier }, row.closedTotal, row.closedToday, row.hiddenSeen),
        row.revision, dao.latestBalance()
    )

    private fun save(t: Transition, revision: Long): Receipt {
        val s = t.state
        dao.putOffice(OfficeRow(1, revision, s.day, s.nextId, s.seed, s.metrics, s.closedTotal, s.closedToday, s.hiddenSeen))
        dao.clearPending()
        dao.addPending(s.active.map(::PendingRow))
        dao.append(t.entries.map(JournalRow::from))
        return Receipt(SavedOffice(s, revision, dao.latestBalance()), t.entries)
    }

    fun open(): SavedOffice = atomic {
        dao.office()?.let(::read) ?: save(Game.start(nextSeed()), 1).office
    }

    private fun mutate(expected: Long, transition: (GameState) -> Transition?): Receipt = atomic {
        val row = checkNotNull(dao.office())
        val current = read(row)
        if (row.revision != expected) return@atomic Receipt(current, emptyList())
        transition(current.state)?.let { save(it, expected + 1) } ?: Receipt(current, emptyList())
    }

    fun decide(expected: Long, id: Long, action: Action) = mutate(expected) { Game.decide(it, id, action) }
    fun advance(expected: Long) = mutate(expected, Game::advance)
    fun reset(expected: Long): Receipt = mutate(expected) {
        dao.clearJournal()
        Game.start(nextSeed())
    }
    fun page(shelf: Shelf, before: Long = Long.MAX_VALUE, limit: Int = 31) = dao.page(shelf.kinds, before, limit)
    fun trail(caseId: Long) = dao.trail(caseId)
}

