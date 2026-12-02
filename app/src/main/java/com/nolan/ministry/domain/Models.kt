package com.nolan.ministry.domain

import java.io.Serializable

enum class Action(val label: String) {
    APPROVE("批准"), REJECT("驳回"), DEFER("暂缓"), SUPPLEMENT("退回补充材料")
}

enum class Status(val label: String) {
    OPEN("待审阅"), DEFERRED("已暂缓"), AWAITING("待补件")
}

data class Delta(
    val funds: Int = 0,
    val satisfaction: Int = 0,
    val reputation: Int = 0,
    val efficiency: Int = 0
) : Serializable

data class Metrics(
    val funds: Int,
    val satisfaction: Int,
    val reputation: Int,
    val efficiency: Int
) : Serializable {
    fun apply(delta: Delta) = Metrics(
        (funds + delta.funds).coerceIn(0, 999),
        (satisfaction + delta.satisfaction).coerceIn(0, 100),
        (reputation + delta.reputation).coerceIn(0, 100),
        (efficiency + delta.efficiency).coerceIn(0, 100)
    )

    operator fun minus(earlier: Metrics) = Delta(
        funds - earlier.funds, satisfaction - earlier.satisfaction,
        reputation - earlier.reputation, efficiency - earlier.efficiency
    )
}

data class CaseTemplate(
    val key: String,
    val title: String,
    val applicant: String,
    val category: String,
    val request: String,
    val evidence: String,
    val supplement: String,
    val approval: Delta,
    val rejection: Delta
) : Serializable

data class Dossier(
    val id: Long,
    val templateKey: String,
    val filedDay: Int,
    val urgent: Boolean,
    val status: Status = Status.OPEN,
    val returnsOn: Int = 0,
    val deferred: Boolean = false,
    val supplemented: Boolean = false
) : Serializable

data class GameState(
    val day: Int,
    val nextId: Long,
    val seed: Long,
    val metrics: Metrics,
    val active: List<Dossier>,
    val closedTotal: Long,
    val closedToday: Int,
    val hiddenSeen: Boolean
) : Serializable

enum class EntryKind(val label: String) {
    DECISION("批办"), RETURN("回件"), CLOSURE("结案"), SETTLEMENT("日结"), EVENT("值日记事"), SECRET("密档")
}

data class Entry(
    val day: Int,
    val kind: EntryKind,
    val title: String,
    val body: String,
    val caseId: Long? = null,
    val templateKey: String? = null,
    val delta: Delta = Delta(),
    val dossier: Dossier? = null,
    val action: Action? = null
) : Serializable

data class Transition(val state: GameState, val entries: List<Entry>) : Serializable
