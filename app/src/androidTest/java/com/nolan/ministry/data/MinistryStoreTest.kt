package com.nolan.ministry.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nolan.ministry.domain.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Callable

@RunWith(AndroidJUnit4::class)
class MinistryStoreTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: MinistryDatabase
    private lateinit var store: MinistryStore
    private val filename = "store-test-${UUID.randomUUID()}.db"
    private fun connect() {
        db = Room.databaseBuilder(context, MinistryDatabase::class.java, filename).build()
        store = MinistryStore(db) { 91L }
    }
    @Before fun start() = connect()
    @After fun finish() { db.close(); context.deleteDatabase(filename) }

    @Test fun reopenKeepsExactDocketLedgerAndRandomSequence() {
        val opening = store.open()
        val id = opening.state.active.first().id
        val expected = Game.decide(opening.state, id, Action.SUPPLEMENT)!!.state
        val sent = store.decide(opening.revision, id, Action.SUPPLEMENT).office
        assertEquals(expected, sent.state)
        db.close()
        connect()
        assertEquals(sent, store.open())
        val second = store.advance(sent.revision).office
        assertEquals(Game.advance(expected).state, second.state)
        val third = store.advance(second.revision).office
        val approved = store.decide(third.revision, id, Action.APPROVE).office
        db.close()
        connect()
        assertEquals(approved, store.open())
        val file = store.page(Shelf.CLOSED).single { it.caseId == id }
        assertTrue(file.dossier!!.supplemented)
        assertEquals(listOf(EntryKind.DECISION, EntryKind.RETURN, EntryKind.CLOSURE), store.trail(id).map { it.kind })
    }

    @Test fun staleAndConcurrentCommandsSettleOnlyOnce() {
        val opening = store.open()
        val executor = Executors.newFixedThreadPool(2)
        try {
            val tasks = List(2) { Callable { store.advance(opening.revision) } }
            val results = executor.invokeAll(tasks).map { it.get() }
            assertEquals(listOf(false, true), results.map { it.entries.isNotEmpty() }.sorted())
            assertEquals(2, store.open().state.day)
            assertEquals(1, store.page(Shelf.NEWS).count { it.kind == EntryKind.SETTLEMENT })
        } finally { executor.shutdownNow() }
    }

    @Test fun interruptedWriteRollsBackBothLedgerAndDocket() {
        val opening = store.open()
        val id = opening.state.active.first().id
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER simulate_failure BEFORE INSERT ON journal BEGIN SELECT RAISE(ABORT, 'test failure'); END")
        assertThrows(android.database.sqlite.SQLiteException::class.java) {
            store.decide(opening.revision, id, Action.APPROVE)
        }
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER simulate_failure")
        assertEquals(opening, store.open())
        assertTrue(store.trail(id).isEmpty())
        assertEquals(1, store.decide(opening.revision, id, Action.APPROVE).office.state.closedToday)
    }

    @Test fun archivePagesAndResetSurviveReopening() {
        var current = store.open()
        repeat(16) {
            for (dossier in current.state.active.toList()) {
                current = store.decide(current.revision, dossier.id, Action.APPROVE).office
            }
            current = store.advance(current.revision).office
        }
        val first = store.page(Shelf.CLOSED, limit = 30)
        val second = store.page(Shelf.CLOSED, before = first.last().serial, limit = 30)
        assertEquals(30, first.size)
        assertTrue(second.isNotEmpty())
        assertTrue(second.all { it.serial < first.last().serial })
        assertTrue(store.page(Shelf.NEWS, limit = 100).any { it.kind == EntryKind.SECRET })
        val fresh = store.reset(current.revision).office
        assertTrue(store.advance(current.revision).entries.isEmpty())
        db.close()
        connect()
        assertEquals(fresh, store.open())
        assertEquals(1, fresh.state.day)
        assertEquals(0L, fresh.state.closedTotal)
        assertFalse(fresh.state.hiddenSeen)
        assertTrue(store.page(Shelf.CLOSED).isEmpty())
        assertEquals(listOf("收发簿启用"), store.page(Shelf.NEWS).map { it.title })
    }
}

