package com.nolan.ministry.domain

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

class GameTest {
    @Test fun everyFormHasDistinctIdentityAndCompleteContents() {
        val forms = Catalog.all
        assertTrue(forms.size >= 30)
        assertEquals(forms.size, forms.distinctBy { it.key }.size)
        assertEquals(forms.size, forms.distinctBy { it.title }.size)
        forms.forEach {
            assertTrue(listOf(it.key, it.title, it.applicant, it.category, it.request, it.evidence, it.supplement).all(String::isNotBlank))
            assertNotEquals(it.approval, it.rejection)
        }
    }

    @Test fun newGamesAndDrawsAreReproducibleButDifferentSeedsVary() {
        assertEquals(Game.start(0), Game.start(0))
        val a = Game.start(Long.MIN_VALUE).state
        val b = Game.start(Long.MAX_VALUE).state
        assertNotEquals(a.active, b.active)
        val first = Game.advance(a)
        assertEquals(first, Game.advance(a))
        assertNotEquals(a.seed, first.state.seed)
    }

    @Test fun savingAndRestoringTheDomainSnapshotContinuesTheExactSequence() {
        var state = Game.start(12).state
        state = Game.decide(state, state.active.first().id, Action.SUPPLEMENT)!!.state
        state = Game.advance(state).state
        val saved = ByteArrayOutputStream()
        ObjectOutputStream(saved).use { it.writeObject(state) }
        val restored = ObjectInputStream(ByteArrayInputStream(saved.toByteArray())).use { it.readObject() as GameState }
        assertEquals(state, restored)
        assertEquals(Game.advance(state), Game.advance(restored))
    }

    @Test fun terminalRulingsCloseOnlyOnceAndRetainTheOriginalDossier() {
        for (action in listOf(Action.APPROVE, Action.REJECT)) {
            val s = Game.start(5).state
            val paper = s.active.first()
            assertEquals(4, Game.allowed(paper).size)
            val transition = Game.decide(s, paper.id, action)!!
            assertEquals(s.metrics.apply(Game.impact(paper, action)), transition.state.metrics)
            assertEquals(s.active.size - 1, transition.state.active.size)
            assertNull(Game.decide(transition.state, paper.id, action))
            assertNull(Game.decide(s, -100L, action))
            assertEquals(1L, transition.state.closedTotal)
            assertEquals(1, transition.state.closedToday)
            val record = transition.entries.single()
            assertEquals(EntryKind.CLOSURE, record.kind)
            assertEquals(paper, record.dossier)
            assertEquals(action, record.action)
            assertEquals(transition.state.metrics - s.metrics, record.delta)
        }
    }

    @Test fun delaysAndRequestsAreDistinctFiniteAndProduceARealReturn() {
        val s = Game.start(78).state
        val id = s.active.first().id
        val deferred = Game.decide(s, id, Action.DEFER)!!.state
        assertEquals(Status.DEFERRED, deferred.active.first { it.id == id }.status)
        Action.values().forEach { assertNull(Game.decide(deferred, id, it)) }
        val returned = Game.advance(deferred)
        assertEquals(EntryKind.RETURN, returned.entries.single { it.caseId == id }.kind)
        assertNull(Game.decide(returned.state, id, Action.DEFER))
        val posted = Game.decide(returned.state, id, Action.SUPPLEMENT)!!.state
        val waiting = Game.advance(posted).state
        val pending = waiting.active.single { it.id == id }
        assertEquals(Status.AWAITING, pending.status)
        assertEquals(4, pending.returnsOn)
        assertTrue(Game.allowed(pending).isEmpty())
        val delivered = Game.advance(waiting)
        val file = delivered.state.active.single { it.id == id }
        assertTrue(file.supplemented && file.deferred)
        assertEquals(Game.template(file).supplement, delivered.entries.single { it.caseId == id }.body)
        assertEquals(listOf(Action.APPROVE, Action.REJECT), Game.allowed(file))
        assertEquals(Game.template(file).approval.reputation + 1, Game.impact(file, Action.APPROVE).reputation)
    }

    @Test fun onlyFilesPersonallyClosedTriggerTheHiddenRecordWhichNeverEndsPlay() {
        var s = Game.start(92).state
        repeat(20) { s = Game.advance(s).state }
        assertEquals(0L, s.closedTotal)
        assertFalse(s.hiddenSeen)
        val ids = s.active.take(10).map { it.id }
        assertEquals(10, ids.size)
        ids.forEach { s = Game.decide(s, it, Action.REJECT)!!.state }
        val revealed = Game.advance(s)
        assertTrue(revealed.state.hiddenSeen)
        assertEquals(1, revealed.entries.count { it.kind == EntryKind.SECRET })
        var next = revealed.state
        repeat(15) {
            val day = Game.advance(next)
            assertTrue(day.entries.none { it.kind == EntryKind.SECRET })
            next = day.state
        }
        assertEquals(revealed.state.day + 15, next.day)
    }

    @Test fun idleFilesTransferAtSevenDaysAndLateSupplementsGetTheirPromisedReviewDay() {
        var s = Game.start(126).state
        val due = s.active.first().id
        val ordinary = s.active.last().id
        repeat(6) { s = Game.advance(s).state }
        s = Game.decide(s, due, Action.SUPPLEMENT)!!.state
        val day8 = Game.advance(s)
        val expiry = day8.entries.single { it.caseId == ordinary }
        assertEquals(EntryKind.CLOSURE, expiry.kind)
        assertNull(expiry.action)
        assertNotNull(expiry.dossier)
        assertTrue(day8.state.active.none { it.id == ordinary })
        assertEquals(Status.AWAITING, day8.state.active.single { it.id == due }.status)
        val day9 = Game.advance(day8.state)
        assertEquals(EntryKind.RETURN, day9.entries.single { it.caseId == due }.kind)
        assertNotNull(Game.decide(day9.state, due, Action.APPROVE))
        val day10 = Game.advance(day9.state)
        assertEquals(EntryKind.CLOSURE, day10.entries.single { it.caseId == due }.kind)
    }

    @Test fun ledgerRecordsActualChangesWhenIndicatorsReachTheirLimits() {
        val s = Game.start(22).state.copy(metrics = Metrics(0, 0, 100, 0))
        val id = s.active.first().id
        val t = Game.decide(s, id, Action.SUPPLEMENT)!!
        assertEquals(Delta(), t.entries.single().delta)
        assertEquals(s.metrics, t.state.metrics)
        assertEquals(Metrics(999, 100, 100, 100), s.metrics.apply(Delta(5000, 5000, 5000, 5000)))
    }

    @Test fun approvingAnUnfundedRequestCostsReputationAndThePreviewMatchesTheReceipt() {
        val s = Game.start(89924).state.copy(metrics = Metrics(0, 50, 50, 50))
        val costly = Catalog.all.first { it.approval.funds < 0 }
        val file = s.active.first().copy(templateKey = costly.key)
        val poor = s.copy(active = listOf(file))
        val shortage = Game.unfunded(poor, file, Action.APPROVE)
        assertEquals(-costly.approval.funds, shortage)
        val preview = Game.impact(poor, file, Action.APPROVE)
        assertEquals(costly.approval.reputation - shortage.coerceIn(2, 6), preview.reputation)
        val actual = Game.decide(poor, file.id, Action.APPROVE)!!
        assertEquals(poor.metrics.apply(preview), actual.state.metrics)
        assertTrue(actual.entries.single().body.contains("临时垫支"))
        assertEquals(0, Game.unfunded(poor, file, Action.REJECT))
    }

    @Test fun reputationAndEfficiencyChangeFutureCashFlow() {
        val base = Game.start(2323).state
        fun settlement(rep: Int, eff: Int) = Game.advance(base.copy(metrics = Metrics(50, 50, rep, eff))).entries.first()
        val normal = settlement(74, 35)
        val credited = settlement(75, 35)
        val slow = settlement(74, 34)
        assertEquals(normal.delta.funds + 2, credited.delta.funds)
        assertEquals(normal.delta.funds - 2, slow.delta.funds)
        assertTrue(credited.body.contains("信用津贴"))
        assertTrue(slow.body.contains("整理费"))
    }

    @Test fun settlementHonorsBacklogBonusesAndRecordsActualImpact() {
        var s = Game.start(64).state
        for (paper in s.active.toList()) s = Game.decide(s, paper.id, Action.APPROVE)!!.state
        val firstClosing = Game.advance(s)
        val entry = firstClosing.entries.first()
        assertEquals(EntryKind.SETTLEMENT, entry.kind)
        assertEquals(8 + minOf(4, s.closedToday), entry.delta.funds)
        assertEquals(1, entry.delta.efficiency)
        assertEquals(0, firstClosing.state.closedToday)
        assertEquals(s.closedTotal, firstClosing.state.closedTotal)
        assertTrue(firstClosing.entries.any { it.kind == EntryKind.EVENT })
        val low = s.copy(metrics = Metrics(2, 50, 50, 50))
        assertEquals(-2, Game.advance(low).entries.first().delta.reputation)
    }

    @Test fun aThousandIdleDaysHaveFiniteLiveFilesFreshIdsAndBalancedLedgers() {
        var s = Game.start(1).state
        val seenTemplates = mutableSetOf<String>()
        val events = mutableSetOf<String>()
        var quiet = false
        repeat(1000) {
            val t = Game.advance(s)
            val live = t.state.active
            val fresh = live.filter { it.filedDay == t.state.day }
            assertTrue(fresh.size in 3..5)
            assertEquals(fresh.size, fresh.map { it.templateKey }.distinct().size)
            assertEquals((s.nextId until t.state.nextId).toList(), fresh.map { it.id })
            assertEquals(live.size, live.distinctBy { it.id }.size)
            assertTrue(live.size <= 35)
            assertEquals(t.state.metrics, t.entries.fold(s.metrics) { metrics, entry -> metrics.apply(entry.delta) })
            assertTrue(live.all { it.returnsOn == 0 && it.filedDay <= t.state.day })
            seenTemplates += fresh.map { it.templateKey }
            val incident = t.entries.singleOrNull { it.kind == EntryKind.EVENT }
            if (incident == null) quiet = true else events += incident.title
            s = t.state
        }
        assertEquals(Catalog.all.size, seenTemplates.size)
        assertTrue(events.size >= 5)
        assertTrue(quiet)
    }
}
