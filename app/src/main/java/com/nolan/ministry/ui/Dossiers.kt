package com.nolan.ministry.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.nolan.ministry.domain.*

@Composable
internal fun Inbox(s: GameState, open: (Long) -> Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var category by rememberSaveable { mutableStateOf("所有类别") }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    val categories = remember { listOf("所有类别") + Catalog.all.map { it.category }.distinct().sorted() }
    val files = s.active.filter {
        (category == "所有类别" || Game.template(it).category == category) &&
            when (filter) { 0 -> it.status == Status.OPEN; 1 -> it.status != Status.OPEN; else -> true }
    }.sortedWith(if (sort == 0) fileOrder else compareBy({ it.filedDay }, { it.id }))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Head("公文收发室")
            Caption("任期第 ${dayNumber(s.day)} 日　／　共 ${s.active.size} 份在办")
        }
        item { TabStrip(listOf("待签","候办","全部"), filter) { filter = it } }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MenuField(category, categories) { category = categories[it] }
                val orders = listOf("急件优先","按立案日")
                MenuField(orders[sort], orders) { sort = it }
            }
        }
        if (files.isEmpty()) item { Paper { Copy("这一格没有来件。"); Caption("可切换收文格或类别查看其他公文。") } }
        items(files, key = { it.id }) { file ->
            val form = Game.template(file)
            Paper(Modifier.clickable(role = Role.Button) { open(file.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("№ ${serial(file.id)}", Modifier.weight(1f), fontSize = 13.sp, color = Quiet, fontFamily = Mono)
                    if (file.urgent) { Stamp("急件"); Spacer(Modifier.width(5.dp)) }
                    Stamp(file.status.label, Pine)
                }
                Head(form.title, size = 19)
                Caption("第 ${file.filedDay} 日立案　·　${form.category}　·　${form.applicant}")
                if (file.status != Status.OPEN) Caption("第 ${file.returnsOn} 日回桌", color = Wax)
            }
        }
    }
}

@Composable
private fun MenuField(label: String, choices: List<String>, choose: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) { Text("$label  ▾", color = Pine, fontSize = 13.sp) }
        DropdownMenu(expanded, { expanded = false }) {
            choices.forEachIndexed { index, value ->
                DropdownMenuItem(text = { Text(value) }, onClick = { choose(index); expanded = false })
            }
        }
    }
}

@Composable
internal fun OriginalForm(file: Dossier) {
    val form = Game.template(file)
    Paper {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("№ ${serial(file.id)}", Modifier.weight(1f), fontSize = 14.sp, color = Quiet, fontFamily = Mono)
            Stamp(if (file.urgent) "急　件" else "平　件", if (file.urgent) Wax else Pine)
        }
        Head(form.title, size = 23)
        Caption("立案于第 ${file.filedDay} 日　／　${form.category}")
        RuleLine()
        Caption("递件人", color = Wax)
        Copy(form.applicant)
        Caption("所请事项", color = Wax)
        Copy(form.request)
        Caption("随件附呈", color = Wax)
        Copy(form.evidence)
        if (file.supplemented && file.status != Status.AWAITING) {
            RuleLine()
            Stamp("补件已收", Pine)
            Copy(form.supplement)
        }
    }
}

@Composable
internal fun DossierPage(file: Dossier, state: GameState, busy: Boolean, onBack: () -> Unit, onSign: (Action) -> Unit) {
    var choice by rememberSaveable { mutableStateOf<Action?>(null) }
    val allowed = Game.allowed(file)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹  返回", color = Pine, fontSize = 16.sp) }
            Spacer(Modifier.weight(1f))
            Caption("呈签卷宗　／　第 ${state.day} 日", Modifier.padding(end = 8.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OriginalForm(file)
            if (allowed.isEmpty()) {
                Paper {
                    Stamp(file.status.label, Pine)
                    Copy("本卷将于第 ${file.returnsOn} 日重新呈阅。")
                }
            } else {
                LabelRule("部长批示", "择一签发")
                for (pair in allowed.chunked(2)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { action ->
                            val selected = choice == action
                            Column(Modifier.weight(1f).background(if (selected) Pine else Sheet, Slip)
                                .border(1.dp, if (selected) Pine else Rule, Slip)
                                .clickable(enabled = !busy, role = Role.RadioButton) { choice = action }
                                .semantics { this.selected = selected }.padding(12.dp)) {
                                Text(action.label, color = if (selected) Sheet else Ink, fontFamily = Serif,
                                    fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Caption(when (action) {
                                    Action.APPROVE -> "依申请办理"
                                    Action.REJECT -> "发回书面回执"
                                    Action.DEFER -> "次日回桌"
                                    Action.SUPPLEMENT -> "隔一日交回"
                                }, color = if (selected) Brass else Quiet)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (allowed.isNotEmpty()) {
            val selected = choice?.takeIf { it in allowed }
            Column(Modifier.fillMaxWidth().background(Sheet).padding(horizontal = 16.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (selected != null) {
                    val delta = state.metrics.apply(Game.impact(state, file, selected)) - state.metrics
                    Caption("预计　${delta.caption()}", color = Pine)
                    if (delta.funds != 0) Caption("签后结余　${state.metrics.funds + delta.funds} 洛朗")
                    val missing = Game.unfunded(state, file, selected)
                    if (missing > 0) Caption("需挂账 $missing 洛朗，将影响信誉。", color = Wax)
                }
                Solid(selected?.let { "签发 · ${it.label}" } ?: "请选择批示", Modifier.fillMaxWidth(),
                    selected != null && !busy) { selected?.let(onSign) }
            }
        }
    }
}

