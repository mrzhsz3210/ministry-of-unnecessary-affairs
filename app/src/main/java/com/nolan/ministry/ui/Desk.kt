package com.nolan.ministry.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import com.nolan.ministry.DeskModel
import com.nolan.ministry.R
import com.nolan.ministry.data.SavedOffice
import com.nolan.ministry.domain.*

@Composable
fun MinistryApp(model: DeskModel) {
    val screen by model.screen.collectAsState()
    val desk = screen.office
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var overlay by rememberSaveable { mutableStateOf("") }
    val doc = desk?.state?.active?.find { it.id == selectedId }
    MaterialTheme(colorScheme = lightColorScheme(primary = Pine, onPrimary = Sheet, surface = Sheet,
        background = Parchment, onBackground = Ink, onSurface = Ink, secondary = Wax)) {
        BackHandler(enabled = (doc != null || tab != 0) && overlay.isEmpty()) {
            if (doc != null) selectedId = null else tab = 0
        }
        Column(Modifier.fillMaxSize().background(PineDeep), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.fillMaxHeight().widthIn(max = 600.dp).fillMaxWidth().background(Parchment)) {
                Row(Modifier.fillMaxWidth().background(PineDeep).padding(start = 18.dp, end = 9.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.ministry_seal), null, Modifier.size(39.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("KAISERREICH NOLAN", fontFamily = Mono, color = Brass, fontSize = 10.sp, letterSpacing = 1.8.sp)
                        Head("无用事务部", size = 21, color = Sheet)
                    }
                    TextButton(onClick = { overlay = "manual" }) { Text("部务手册", color = Brass, fontSize = 13.sp) }
                }
                RuleLine(Brass)
                if (desk == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Copy("正在开启本地档案……") }
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            doc != null -> key(doc.id) { DossierPage(doc, desk.state, screen.working,
                                onBack = { selectedId = null }, onSign = { model.decide(doc.id, it) }) }
                            tab == 0 -> Office(desk, open = { selectedId = it }, inbox = { tab = 1 },
                                end = { overlay = "end" }, busy = screen.working)
                            tab == 1 -> Inbox(desk.state) { selectedId = it }
                            else -> Archive(model, desk.revision)
                        }
                    }
                    if (doc == null) Row(Modifier.fillMaxWidth().background(PineDeep)) {
                        listOf("办公桌","收发室","档案室").forEachIndexed { index, title ->
                            val current = index == tab
                            Column(Modifier.weight(1f).clickable(role = Role.Tab) { tab = index; selectedId = null }
                                .semantics { selected = current }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Spacer(Modifier.width(34.dp).height(2.dp).background(if (current) Brass else Color.Transparent))
                                Spacer(Modifier.height(7.dp))
                                DocketIcon(index, if (current) Brass else Color(0xFFB8C6B6))
                                Text(title, color = if (current) Brass else Color(0xFFD5DECF), fontSize = 12.sp)
                                Spacer(Modifier.height(7.dp))
                            }
                        }
                    }
                }
            }
        }
        when {
            screen.error != null -> FolioDialog("案卷读写未完成", { model.open() }) {
                Copy(screen.error.orEmpty())
                Solid("重新读取", Modifier.fillMaxWidth()) { model.open() }
            }
            screen.receipt.isNotEmpty() -> {
                val daily = screen.daily
                val dismiss = {
                    model.dismissReceipt()
                    selectedId = null
                    if (daily) tab = 0
                }
                FolioDialog(if (daily) "第 ${desk!!.state.day - 1} 日结算" else "签发回执", dismiss) {
                    screen.receipt.forEach { entry ->
                        Stamp("第 ${entry.day} 日 · ${entry.kind.label}", if (entry.kind == EntryKind.SECRET) Wax else Pine)
                        if (entry.kind != EntryKind.SETTLEMENT) Head(entry.title, size = 19)
                        Copy(entry.body)
                        Caption(entry.delta.caption())
                        RuleLine()
                    }
                    if (daily) Copy("第 ${desk!!.state.day} 日已开门，新收 ${desk.state.active.count { it.filedDay == desk.state.day }} 件。")
                    Solid(if (daily) "回到办公桌" else "收好回执", Modifier.fillMaxWidth(), onClick = dismiss)
                }
            }
            overlay == "manual" -> FolioDialog("部务手册", { overlay = "" }) {
                Head("部长的第一天", size = 19)
                Copy("从办公桌上拆开一份来件，读申请与附件，选好批示再签发。办完这一件便会自动存档，今天想办几件由你决定。")
                Head("来件与移存", size = 18)
                Copy("每个办公日新收 3～5 件。暂缓件次日回桌，补件在第二个办公日送回，每卷各限一次。满七日的留件转存档案室，刚回桌的案卷保留当日签批机会。")
                Head("账房与日结", size = 18)
                Copy("财政以洛朗计，其余三项按百分制登记。经费不够仍批准，垫支将扣信誉。信誉达到 75，日结多拨 2 洛朗。效率低于 35 且仍有留案，额外支付 2 洛朗整理费。急件候审满两日，满意度会下降。")
                Head("诺岚帝国", size = 18)
                Copy("1011 年 6 月 18 日，诸城与皇帝共立帝国，定都洛维恩。二十城各有市议会。《诸城之歌》是帝国国歌。")
                Caption("《道阻且长》衍生游戏。无用事务部、来件和任期日历均为游戏创作。")
                RuleLine()
                Solid("合上手册", Modifier.fillMaxWidth()) { overlay = "" }
                if (desk != null) Ghost("重置本地存档", Modifier.fillMaxWidth()) { overlay = "reset" }
            }
            overlay == "reset" -> FolioDialog("重置本地存档？", { overlay = "" }) {
                Copy("将清除本次任期的公文、指标、密档和历史记录，重新领取第一日的来件。此操作无法撤销。")
                Ghost("保留当前任期", Modifier.fillMaxWidth()) { overlay = "" }
                Solid("确认重置", Modifier.fillMaxWidth(), !screen.working) {
                    overlay = ""; selectedId = null; tab = 0; model.reset()
                }
            }
            overlay == "end" && desk != null -> FolioDialog("结束第 ${desk.state.day} 个办公日？", { overlay = "" }) {
                Copy("今日亲签 ${desk.state.closedToday} 件，另有 ${desk.state.active.size} 件尚在办理。账房将登账，收发室将接收次日来件。")
                Solid("结算并进入次日", Modifier.fillMaxWidth(), !screen.working) { overlay = ""; model.closeDay() }
                Ghost("继续办公", Modifier.fillMaxWidth()) { overlay = "" }
            }
        }
    }
}

@Composable
internal fun FolioDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 590.dp).background(Sheet, Slip).border(1.dp, Rule, Slip)) {
            Row(Modifier.fillMaxWidth().background(Pine).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Head(title, Modifier.weight(1f), 20, Sheet)
                IconButton(onClick = onDismiss) { Text("×", color = Brass, fontSize = 26.sp, modifier = Modifier.semantics { contentDescription = "关闭" }) }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(17.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

internal val fileOrder = compareByDescending<Dossier> { it.urgent }.thenBy { it.filedDay }.thenBy { it.id }

@Composable
private fun Office(desk: SavedOffice, open: (Long) -> Unit, inbox: () -> Unit, end: () -> Unit, busy: Boolean) {
    val s = desk.state
    val ready = s.active.filter { it.status == Status.OPEN }.sortedWith(fileOrder)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().heightIn(min = 148.dp).background(PineDeep)) {
            Image(painterResource(R.drawable.office_desk), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Color(0xDD122A22),Color(0x80182B22),Color.Transparent))))
            Column(Modifier.padding(start = 21.dp, end = 16.dp, top = 21.dp, bottom = 18.dp)) {
                Text("洛维恩　／　部长办公室", color = Brass, fontSize = 12.sp, letterSpacing = 1.sp)
                Spacer(Modifier.height(10.dp))
                Head("今日案头", size = 32, color = Sheet)
                Spacer(Modifier.height(6.dp))
                Text("任期第 ${dayNumber(s.day)} 日", color = Sheet, fontFamily = Mono, fontSize = 14.sp)
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            LabelRule("呈部长亲启", "待签 ${ready.size} 件")
            val first = ready.firstOrNull()
            if (first != null) {
                val form = Game.template(first)
                Paper {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("№ ${serial(first.id)}", Modifier.weight(1f), color = Quiet, fontFamily = Mono, fontSize = 13.sp)
                        Stamp(if (first.urgent) "急　件" else "待　签", if (first.urgent) Wax else Pine)
                    }
                    Head(form.title, size = 21)
                    Caption("${form.category}　·　${form.applicant}")
                    Solid("拆阅公文", Modifier.fillMaxWidth()) { open(first.id) }
                }
            } else Paper { Copy("桌上的公文已办完。"); Caption("可前往收发室查阅候办件，或结束今日办公。") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Ghost("收发簿 · ${s.active.size} 件", Modifier.weight(1f), inbox)
                Solid("结束办公日", Modifier.weight(1f), !busy, end)
            }
            LabelRule("部门账面", "累计亲签 ${s.closedTotal} 件")
            MetricsTable(s.metrics)
            desk.latestBalance?.let {
                LabelRule("上日简报")
                Copy(it.body, size = 14)
            }
            Spacer(Modifier.height(1.dp))
        }
    }
}

@Composable
private fun MetricsTable(m: Metrics) {
    val values = listOf(Triple("部门财政", m.funds, "洛朗"), Triple("公民满意度", m.satisfaction, "/100"),
        Triple("行政信誉", m.reputation, "/100"), Triple("行政效率", m.efficiency, "/100"))
    Column(Modifier.fillMaxWidth().background(Sheet).border(1.dp, Rule)) {
        values.chunked(2).forEachIndexed { i, pair ->
            if (i > 0) RuleLine()
            Row(Modifier.height(IntrinsicSize.Min)) {
                pair.forEachIndexed { j, (label, number, unit) ->
                    if (j > 0) Spacer(Modifier.width(1.dp).fillMaxHeight().background(Rule))
                    Column(Modifier.weight(1f).padding(horizontal = 13.dp, vertical = 8.dp)) {
                        Caption(label)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(number.toString(), color = Pine, fontFamily = Serif, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Caption("  $unit")
                        }
                    }
                }
            }
        }
    }
}

