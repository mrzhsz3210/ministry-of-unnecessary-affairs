package com.nolan.ministry

import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nolan.ministry.data.MinistryDatabase
import com.nolan.ministry.data.MinistryStore
import com.nolan.ministry.domain.Action
import com.nolan.ministry.domain.Game
import com.nolan.ministry.ui.MinistryApp
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfficeUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var db: MinistryDatabase
    private val seed = 132L
    private val opening = Game.start(seed).state

    @Before fun enterTestOffice() {
        val activity = ui.activity
        val app = activity.application
        db = Room.inMemoryDatabaseBuilder(app, MinistryDatabase::class.java).build()
        ui.runOnUiThread {
            val desk = DeskModel(app) { MinistryStore(db) { seed } }
            activity.setContent { MinistryApp(desk) }
        }
        awaitText("今日案头")
    }

    @After fun closeTestOffice() { db.close() }

    private fun awaitText(text: String) {
        ui.waitUntil(30_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(text: String) =
        ui.onNode(hasText(text) and hasClickAction()).performClick()

    private fun scrollTap(text: String) =
        ui.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()

    private fun openFile(id: Long) {
        val number = "№ " + id.toString().padStart(5, '0')
        val match = hasText(number) and hasClickAction()
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(match)
        ui.onNode(match).performClick()
        awaitText("所请事项")
    }

    private fun sign(action: Action) {
        scrollTap(action.label)
        ui.onNodeWithText("预计", substring = true).assertExists()
        tap("签发 · ${action.label}")
        awaitText("签发回执")
        scrollTap("收好回执")
    }

    private fun closeDay(day: Int) {
        tap("办公桌")
        scrollTap("结束办公日")
        tap("结算并进入次日")
        awaitText("第 ${day} 日结算")
    }

    @Test fun signsAllFourRulingsReadsArchivesAndReopensReturnedFilesOnTime() {
        tap("收发室")
        openFile(1)
        sign(Action.APPROVE)
        tap("档案室")
        val approved = "批准 · " + Game.template(opening.active[0]).title
        awaitText(approved)
        tap(approved)
        awaitText("经手记录")
        ui.onNodeWithText("所请事项").assertExists()
        tap("‹  返回档案室")
        tap("收发室")

        openFile(2)
        sign(Action.DEFER)
        openFile(3)
        sign(Action.SUPPLEMENT)
        tap("候办")
        openFile(3)
        ui.onNodeWithText("本卷将于第 3 日重新呈阅。").assertExists()
        ui.onNodeWithText("请选择批示").assertDoesNotExist()
        tap("‹  返回")

        closeDay(1)
        ui.onNodeWithText("暂缓期满 · " + Game.template(opening.active[1]).title).assertExists()
        scrollTap("回到办公桌")
        tap("收发室")
        openFile(2)
        ui.onNodeWithText("暂缓").assertDoesNotExist()
        sign(Action.REJECT)
        closeDay(2)
        ui.onNodeWithText("补件到达 · " + Game.template(opening.active[2]).title).assertExists()
        scrollTap("回到办公桌")
        tap("收发室")
        openFile(3)
        ui.onNodeWithText("补件已收").assertExists()
        ui.onNodeWithText(Game.template(opening.active[2]).supplement).assertExists()
        ui.onNodeWithText("退回补充材料").assertDoesNotExist()
    }

    @Test fun cancellingResetKeepsTheTermAndConfirmedResetClearsItsArchive() {
        tap("收发室")
        openFile(1)
        sign(Action.APPROVE)
        closeDay(1)
        scrollTap("回到办公桌")

        tap("部务手册")
        scrollTap("重置本地存档")
        tap("保留当前任期")
        ui.onNodeWithText("任期第 002 日").assertExists()
        ui.onNodeWithText("累计亲签 1 件").assertExists()

        tap("部务手册")
        scrollTap("重置本地存档")
        tap("确认重置")
        awaitText("任期第 001 日")
        ui.onNodeWithText("累计亲签 0 件").assertExists()
        tap("档案室")
        awaitText("这个卷架还是空的。")
        tap("日报与事件")
        awaitText("收发簿启用")
        ui.onNodeWithText("第 1 日结算").assertDoesNotExist()
    }
}
