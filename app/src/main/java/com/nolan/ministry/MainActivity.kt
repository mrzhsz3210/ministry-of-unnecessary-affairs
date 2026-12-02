package com.nolan.ministry

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nolan.ministry.data.*
import com.nolan.ministry.domain.*
import com.nolan.ministry.ui.MinistryApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val desk = ViewModelProvider(this)[DeskModel::class.java]
        setContent { MinistryApp(desk) }
    }
}

data class DeskScreen(
    val office: SavedOffice? = null,
    val working: Boolean = false,
    val error: String? = null,
    val receipt: List<Entry> = emptyList(),
    val daily: Boolean = false
)

class DeskModel(application: Application, storeFactory: () -> MinistryStore) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, { MinistryStore(MinistryDatabase.get(application)) })

    private val store by lazy(storeFactory)
    private val mutable = MutableStateFlow(DeskScreen())
    val screen = mutable.asStateFlow()

    init { open() }

    private fun runWork(block: () -> DeskScreen) {
        if (mutable.value.working) return
        mutable.value = mutable.value.copy(working = true, error = null)
        viewModelScope.launch {
            try {
                mutable.value = withContext(Dispatchers.IO) { block() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("Ministry", "Office transaction failed", e)
                mutable.value = mutable.value.copy(working = false,
                    error = "未能完成本地读写。请检查手机剩余空间，再重新打开案卷。")
            }
        }
    }

    fun open() = runWork { DeskScreen(office = store.open()) }

    fun decide(id: Long, action: Action) {
        val expected = mutable.value.office?.revision ?: return
        runWork {
            val result = store.decide(expected, id, action)
            DeskScreen(result.office, receipt = result.entries)
        }
    }

    fun closeDay() {
        val expected = mutable.value.office?.revision ?: return
        runWork {
            val result = store.advance(expected)
            DeskScreen(result.office, receipt = result.entries, daily = true)
        }
    }

    fun reset() {
        val expected = mutable.value.office?.revision ?: return
        runWork { DeskScreen(store.reset(expected).office) }
    }

    fun dismissReceipt() { mutable.value = mutable.value.copy(receipt = emptyList(), daily = false) }

    suspend fun page(shelf: Shelf, before: Long) = withContext(Dispatchers.IO) { store.page(shelf, before) }
    suspend fun trail(caseId: Long) = withContext(Dispatchers.IO) { store.trail(caseId) }
}

