package com.nolan.ministry.domain

private data class Incident(val title: String, val body: String, val change: Delta)

private val incidents = listOf(
    Incident("卖封皮", "纸商按斤收走了久已拆空的旧封皮。运纸车在走廊横了半天，价钱倒很公道。", Delta(funds = 4, efficiency = -1)),
    Incident("扶正西侧的柜子", "木匠从柜脚抽出一份被用来垫平的旧报价，把它换成了木楔。最底层的抽屉终于拉得开了。", Delta(funds = -3, efficiency = 3)),
    Incident("请坐", "一位等候回信的访客带了自己的折椅。离开时他把椅子留在了门厅，临走特意叮嘱不用另给收据。", Delta(satisfaction = 3)),
    Incident("一盒蓝墨水", "本部订的是黑墨，文具铺却送来深蓝。收发员用它抄副本，正副两联自此一眼就能分开。", Delta(efficiency = 2, reputation = 1)),
    Incident("没有把手的水壶", "值日员为来客倒茶，壶把当众脱落。茶水只湿了本部自己的座次表，重抄倒用去了整个午休。", Delta(satisfaction = -1, efficiency = -2)),
    Incident("迟到的收据", "洗窗工把收据夹在了窗扇里。窗户再次打开时，账房总算付清了这笔挂账。", Delta(funds = -4, reputation = 3)),
    Incident("楼梯上的箭头", "门房在纸板上补画了最后一个转向的箭头。本日来递件的人，全都在第一次上楼时找到了门。", Delta(satisfaction = 2, efficiency = 1)),
    Incident("两打吸墨纸", "账房趁文具店清货买下两打吸墨纸。从今天起，签字不用再等上一页晾干。", Delta(funds = -2, efficiency = 2))
)

// SplitMix64 keeps its entire cursor in one Long, including when the original seed is zero.
private class Draws(var cursor: Long) {
    fun index(size: Int): Int {
        require(size > 0)
        cursor += -7046029254386353131L
        var bits = cursor
        bits = (bits xor (bits ushr 30)) * -4658895280553007687L
        bits = (bits xor (bits ushr 27)) * -7723592293110705685L
        bits = bits xor (bits ushr 31)
        return ((bits ushr 1) % size.toLong()).toInt()
    }
}

object Game {
    private val byKey by lazy { Catalog.all.associateBy(CaseTemplate::key) }

    fun template(dossier: Dossier): CaseTemplate = byKey.getValue(dossier.templateKey)

    fun start(seed: Long): Transition {
        val draws = Draws(seed)
        val empty = GameState(1, 1, seed, Metrics(80, 60, 55, 65), emptyList(), 0, 0, false)
        val first = fileNew(empty, draws)
        val firstEntry = Entry(1, EntryKind.EVENT, "收发簿启用", "案桌钥匙一把，周转金八十洛朗，另附今日来件 ${first.active.size} 份。值日员已在交接簿上签名。")
        return Transition(first, listOf(firstEntry))
    }

    fun allowed(dossier: Dossier): List<Action> {
        if (dossier.status != Status.OPEN) return emptyList()
        return buildList {
            add(Action.APPROVE)
            add(Action.REJECT)
            if (!dossier.deferred) add(Action.DEFER)
            if (!dossier.supplemented) add(Action.SUPPLEMENT)
        }
    }

    fun impact(dossier: Dossier, action: Action): Delta {
        val form = template(dossier)
        return when (action) {
            Action.APPROVE, Action.REJECT -> {
                val printed = if (action == Action.APPROVE) form.approval else form.rejection
                printed.copy(reputation = printed.reputation + if (dossier.supplemented) 1 else 0)
            }
            Action.DEFER -> Delta(satisfaction = if (dossier.urgent) -2 else -1, efficiency = 1)
            Action.SUPPLEMENT -> Delta(funds = -1, reputation = 1, efficiency = -1)
        }
    }

    fun unfunded(state: GameState, dossier: Dossier, action: Action): Int {
        if (action != Action.APPROVE) return 0
        return maxOf(0, -template(dossier).approval.funds - state.metrics.funds)
    }

    fun impact(state: GameState, dossier: Dossier, action: Action): Delta {
        val change = impact(dossier, action)
        val uncovered = unfunded(state, dossier, action)
        if (uncovered == 0) return change
        return change.copy(reputation = change.reputation - uncovered.coerceIn(2, 6))
    }

    fun decide(state: GameState, id: Long, action: Action): Transition? {
        val dossier = state.active.find { it.id == id } ?: return null
        if (action !in allowed(dossier)) return null
        val nextMetrics = state.metrics.apply(impact(state, dossier, action))
        val nextFile = when (action) {
            Action.APPROVE, Action.REJECT -> null
            Action.DEFER -> dossier.copy(status = Status.DEFERRED, returnsOn = state.day + 1, deferred = true)
            Action.SUPPLEMENT -> dossier.copy(status = Status.AWAITING, returnsOn = state.day + 2, supplemented = true)
        }
        val nextFiles = if (nextFile == null) state.active.filterNot { it.id == id }
            else state.active.map { if (it.id == id) nextFile else it }
        val finals = if (nextFile == null) 1 else 0
        val next = state.copy(metrics = nextMetrics, active = nextFiles,
            closedTotal = state.closedTotal + finals, closedToday = state.closedToday + finals)
        val form = template(dossier)
        val ruling = when (action) {
            Action.APPROVE -> "核准所请，批复已发往${form.applicant}。"
            Action.REJECT -> "原请驳回，收发室已向${form.applicant}发回执。"
            Action.DEFER -> "案卷移入候审格，第 ${state.day + 1} 日重新送上案桌。"
            Action.SUPPLEMENT -> "原附件已退回${form.applicant}，第 ${state.day + 2} 日收取补件。"
        }
        val uncovered = unfunded(state, dossier, action)
        val note = if (uncovered > 0)
            "${ruling}周转金缺 ${uncovered} 洛朗，已记临时垫支，额外扣行政信誉 ${uncovered.coerceIn(2, 6)}。"
            else ruling
        val kind = if (nextFile == null) EntryKind.CLOSURE else EntryKind.DECISION
        val record = entry(state.day, kind, dossier, "${action.label} · ${form.title}", note,
            nextMetrics - state.metrics, action)
        return Transition(next, listOf(record))
    }

    fun advance(state: GameState): Transition {
        val entries = mutableListOf<Entry>()
        val draws = Draws(state.seed)
        val openCount = state.active.size
        val handling = minOf(5, openCount / 3)
        val bonus = minOf(4, state.closedToday)
        val credit = if (state.metrics.reputation >= 75) 2 else 0
        val extraHandling = if (openCount > 0 && state.metrics.efficiency < 35) 2 else 0
        val urgentLate = state.active.any { it.urgent && state.day - it.filedDay >= 2 }
        val settlement = Delta(
            funds = 8 + bonus + credit - handling - extraHandling,
            satisfaction = if (urgentLate) -2 else 0,
            reputation = if (state.metrics.funds <= 5) -2 else 0,
            efficiency = when (openCount) { in 0..2 -> 1; in 8..Int.MAX_VALUE -> -2; else -> 0 }
        )
        var metrics = state.metrics.apply(settlement)
        val note = buildString {
            append("本日签结 ${state.closedToday} 份，留案 ${openCount} 份。周转款 8 洛朗，办结津贴 ${bonus} 洛朗，保管费 ${handling} 洛朗。")
            if (credit > 0) append("行政信誉达 75，另拨信用津贴 2 洛朗。")
            if (extraHandling > 0) append("行政效率低于 35 且仍有留案，额外支出整理费 2 洛朗。")
            if (urgentLate) append("急件已候审两日，门厅收到催询。")
            if (state.metrics.funds <= 5) append("承办人要求为所余周转金补作说明。")
            if (openCount >= 8) append("留案已占用第二张案桌。")
            if (openCount <= 2) append("案桌清爽，值日员提前理好了次日用纸。")
        }
        entries += Entry(state.day, EntryKind.SETTLEMENT, "第 ${state.day} 日结算", note, delta = metrics - state.metrics)
        if (state.day == 1 || draws.index(3) != 0) {
            val incident = incidents[draws.index(incidents.size)]
            val after = metrics.apply(incident.change)
            entries += Entry(state.day, EntryKind.EVENT, incident.title, incident.body, delta = after - metrics)
            metrics = after
        }
        val hidden = !state.hiddenSeen && state.closedTotal >= 10
        if (hidden) {
            val after = metrics.apply(Delta(reputation = 4, efficiency = -1))
            entries += Entry(state.day, EntryKind.SECRET, "本部存在证明",
                "档案员在第十份结案回执下面发现一个空栏，要求本部证明本部确实存在。他把十份回执捆在一起交了上去。晚些时候，一张盖着本部印章的收条又寄回本部。收条背面写着：明日照常开门。", delta = after - metrics)
            metrics = after
        }
        val nextDay = state.day + 1
        val carried = readmit(state.active, nextDay, entries)
        val next = state.copy(day = nextDay, metrics = metrics, active = carried,
            closedToday = 0, hiddenSeen = state.hiddenSeen || hidden)
        return Transition(fileNew(next, draws), entries)
    }

    private fun readmit(files: List<Dossier>, day: Int, entries: MutableList<Entry>): List<Dossier> =
        files.mapNotNull { file ->
            when {
                file.status != Status.OPEN && file.returnsOn <= day -> {
                    val supplemented = file.status == Status.AWAITING
                    val note = if (supplemented) template(file).supplement else "候审期已满，原卷重新呈阅。"
                    val reopened = file.copy(status = Status.OPEN)
                    entries += entry(day, EntryKind.RETURN, reopened,
                        (if (supplemented) "补件到达" else "暂缓期满") + " · " + template(file).title, note)
                    reopened
                }
                // A return gets a full day on the desk even if it crossed the routine retention deadline.
                file.status == Status.OPEN && day - file.filedDay >= 7 && file.returnsOn < day -> {
                    entries += entry(day, EntryKind.CLOSURE, file, "届满移存 · " + template(file).title,
                        "自立案起已满七个办公日，值日员依本部惯例将未签结的来件移交保管，案号保留。")
                    null
                }
                else -> file
            }
        }

    private fun fileNew(state: GameState, draws: Draws): GameState {
        val count = 3 + draws.index(3)
        val activeKeys = state.active.mapTo(HashSet()) { it.templateKey }
        val fresh = Catalog.all.filterNot { it.key in activeKeys }.toMutableList()
        val repeated = Catalog.all.filter { it.key in activeKeys }.toMutableList()
        val arrivals = (0 until count).map { offset ->
            val pool = if (fresh.isNotEmpty()) fresh else repeated
            val template = pool.removeAt(draws.index(pool.size))
            Dossier(state.nextId + offset, template.key, state.day, urgent = draws.index(4) == 0)
        }
        return state.copy(seed = draws.cursor, nextId = state.nextId + count, active = state.active + arrivals)
    }

    private fun entry(day: Int, kind: EntryKind, file: Dossier, title: String, body: String,
                      delta: Delta = Delta(), action: Action? = null) =
        Entry(day, kind, title, body, file.id, file.templateKey, delta, file, action)
}
