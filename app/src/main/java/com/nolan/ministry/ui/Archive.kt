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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.*
import com.nolan.ministry.DeskModel
import com.nolan.ministry.data.*
import com.nolan.ministry.domain.*
import kotlinx.coroutines.CancellationException

private data class Query<T>(val data: T? = null, val failed: Boolean = false)

@Composable
private fun <T> query(key: Any, revision: Long, fetch: suspend () -> T): Query<T> {
    var retry by remember(key) { mutableIntStateOf(0) }
    val result by key(key, revision, retry) {
        produceState<Query<T>>(initialValue = Query()) {
            value = try { Query(fetch()) } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { Query(failed = true) }
        }
    }
    if (result.failed) Ghost("未能读取档案，点此重试", Modifier.fillMaxWidth()) { retry++ }
    return result
}

@Composable
internal fun Archive(model: DeskModel, revision: Long) {
    var shelfIdx by rememberSaveable { mutableIntStateOf(0) }
    var cursors by rememberSaveable(shelfIdx) { mutableStateOf<List<Long>>(listOf(Long.MAX_VALUE)) }
    var selected by remember { mutableStateOf<JournalRow?>(null) }
    val row = selected
    if (row != null) {
        BackHandler { selected = null }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Ghost("‹  返回档案室") { selected = null }
            Stamp("第 ${row.day} 日　${row.kind.label}", Pine)
            Head(row.title)
            Copy(row.body)
            Caption("账面影响　${row.delta.caption()}")
            row.dossier?.let { OriginalForm(it) }
            row.caseId?.let { id ->
                LabelRule("经手记录", "№ ${serial(id)}")
                val trail = query(id, revision) { model.trail(id) }
                trail.data?.forEach {
                    Paper {
                        Caption("第 ${it.day} 日　／　${it.kind.label}")
                        Head(it.title, size = 17)
                        Copy(it.body, size = 14)
                    }
                }
            }
        }
        return
    }
    val shelf = Shelf.values()[shelfIdx]
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(14.dp))
        Head("历史档案室")
        Caption("按登记顺序倒排　／　部内留存")
        Spacer(Modifier.height(12.dp))
        TabStrip(Shelf.values().map { it.label }, shelfIdx) { shelfIdx = it }
        Spacer(Modifier.height(10.dp))
        val result = query(shelf to cursors.last(), revision) { model.page(shelf, cursors.last()) }
        val rows = result.data
        if (rows == null) {
            if (!result.failed) Copy("正在调卷……")
        } else {
            key(shelf, cursors.last()) {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 10.dp)) {
                    if (rows.isEmpty()) item {
                        Paper { Copy("这个卷架还是空的。"); Caption(when (shelf) {
                            Shelf.CLOSED -> "签结第一份公文后，可在这里重读原件和回执。"
                            Shelf.LEDGER -> "经手过的签批与回件将逐条登记。"
                            Shelf.NEWS -> "结算办公日后，可在这里调阅日报。"
                        }) }
                    }
                    items(rows.take(30), key = { it.serial }) { item ->
                        Paper(Modifier.clickable(role = Role.Button) { selected = item }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Caption("第 ${dayNumber(item.day)} 日" + (item.caseId?.let { "　·　№ ${serial(it)}" } ?: ""), Modifier.weight(1f))
                                Stamp(item.kind.label, if (item.kind == EntryKind.SECRET) Wax else Pine)
                            }
                            Head(item.title, size = 17)
                            Caption(item.delta.caption())
                        }
                    }
                }
            }
            if (cursors.size > 1 || rows.size > 30) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = cursors.size > 1, onClick = { cursors = cursors.dropLast(1) }) { Text("上一页") }
                Caption("第 ${cursors.size} 页")
                TextButton(enabled = rows.size > 30, onClick = { cursors = cursors + rows[29].serial }) { Text("下一页") }
            }
        }
    }
}

