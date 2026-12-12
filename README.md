# 无用事务部

《道阻且长》衍生的单机经营游戏，可在 iPhone 浏览器和 Android 手机上游玩。在诺岚帝国首都洛维恩，你有一张办公桌、一枚印章、八十洛朗，以及明天还得来上班的充分理由。

**[iPhone / 浏览器直接开玩](https://mrzhsz3210.github.io/ministry-of-unnecessary-affairs/)**　·　[下载 Android APK](https://github.com/mrzhsz3210/ministry-of-unnecessary-affairs/releases/download/v0.1.0/ministry-0.1.0-debug.apk)　·　[Android 版本说明](https://github.com/mrzhsz3210/ministry-of-unnecessary-affairs/releases/tag/v0.1.0)　·　[CELE杨的个人网站](https://celeyang.ok.kimi.link/)

![洛维恩部长办公桌上的来件与印章](app/src/main/res/drawable-nodpi/office_desk.webp)

## 呈新任部长亲启

> 部长阁下，候办厅的长椅在账上可以坐三人。入冬以来，穿大衣的访客最多坐下两个半。木匠请领八洛朗补齐剩下的半个人。随函附量椅用的麻绳一根，绳上三个结，最后一个目前挂在扶手外面。
>
> 候办厅木匠谨呈

你可以批这八洛朗，也可以请木匠再找三个人坐一回。要求补件的话，后天记得看看他们把名字签在了哪里。

## 第一天怎么办公

1. 在「办公桌」拆开一份公文。收发室每天从 40 种案目里抽取 3～5 件，有人申请修椅子，也有人来问队伍拐弯以后队尾由谁保管。
2. 读完申请和附件，选择**批准、驳回、暂缓或退回补充材料**，确认预计影响后再签发。暂缓件明天回桌，补件隔一天回来。批准和驳回都会留下可以重读的原卷与回执。
3. 想下班就点「结束办公日」。账房会核算财政、公民满意度、行政信誉和行政效率。任期里有八种随机记事和一份藏起来的档案。即使找到了它，第二天的邮袋也照送。

**iPhone** 用 Safari 打开上方的「直接开玩」即可。要常驻桌面，点「分享 → 添加到主屏幕 → 添加」，如果看到「作为网页 App 打开」，将它开启。第一次从主屏幕图标进入时保持联网，等「部务手册」显示「离线文件已备齐」后就可以断网办公了。[Apple 操作图解](https://support.apple.com/zh-cn/guide/iphone/iphea86e5236/ios)

**Android** 用 Android 8.0 或更高版本打开 APK 并安装，首次开门就可以离线。

两版都在签批和日结后自动存到本机。网页版与 Android 安装包各自保管任期。用 iPhone 主屏幕版游玩时，之后也从同一个图标进入；清除网站数据会清除相应存档。确实想换一批烦恼，请到「部务手册」确认重置。

## 自行开设分部

推送到 `main` 或提交拉取请求时，涉及 Android 的改动会触发[安卓测试](https://github.com/mrzhsz3210/ministry-of-unnecessary-affairs/actions/workflows/android.yml)。也可以在该页点 **Run workflow** 手动重跑。流程使用 JDK 17 构建调试版，先跑规则测试，再在全新的 Android 10 模拟器上运行界面和存档测试。打开运行记录，在 Artifacts 中下载测试报告，保留 7 天。流程不使用个人签名，不发布安装包。

项目使用 Kotlin、Jetpack Compose 和 Room。用 Android Studio 打开仓库根目录，选 JDK 17，安装 Android SDK Platform 34 和 Build Tools 34.0.0。首次构建需要联网获取依赖。

| 操作 | Windows PowerShell | macOS / Linux |
| --- | --- | --- |
| 规则测试并生成 APK | `.\gradlew.bat testDebugUnitTest assembleDebug` | `./gradlew testDebugUnitTest assembleDebug` |
| 运行设备测试（需连接手机或启动模拟器） | `.\gradlew.bat connectedDebugAndroidTest` | `./gradlew connectedDebugAndroidTest` |

生成的安装包在 `app/build/outputs/apk/debug/app-debug.apk`。0.1.0 已通过 12 项规则测试、6 项 Android 设备测试，并在断网的 Android 10 模拟器上验证了强制停止后的存档恢复。

网页版直接发布仓库 `main` 分支的 `docs/` 目录。本地运行 `python -m http.server 8000 --directory docs` 后访问 `http://localhost:8000/`。更新安卓案目或值日事件后，运行 `python tools/export-web-catalog.py` 同步文本；修改网页后运行 `python tools/web_cache.py` 更新离线资源版本。

要添一件麻烦，请翻[公文目录](app/src/main/java/com/nolan/ministry/domain/Catalog.kt)。要弄清它为什么花了这么多钱，请翻[经营与签批规则](app/src/main/java/com/nolan/ministry/domain/Game.kt)。

## 关于诺岚帝国

诺岚帝国（Kaiserreich Nolan）、首都洛维恩、货币洛朗与国歌《诸城之歌》取自《道阻且长》。无用事务部和它经手的案件为本游戏原创。部长的批示只管本部的账和来件。至于候办厅那半个座位，原作确实没有义务替我们解决。[设定取材与原稿出处](docs/设定取材.md)
