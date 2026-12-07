<!-- translated-from: README.md @ 7152d0485ffb -->
<div align="center">

<img src="../media/logo.png" alt="Mika" width="88" />

# Mika

**你手机上的 AI 助理：说一句话，它替你操作 App、上网，把事办成。**

它在一块看不见的后台屏上干活，你照样刷你的手机。

<a href="https://github.com/wangzan101/Mika/releases/latest"><img src="https://img.shields.io/badge/%E4%B8%8B%E8%BD%BD%20APK-%E5%AE%89%E5%8D%93%2011%2B-2ea043?style=for-the-badge&logo=android&logoColor=white" alt="下载 APK" /></a>

<a href="https://github.com/wangzan101/Mika/stargazers"><img src="https://img.shields.io/github/stars/wangzan101/Mika?style=flat&logo=github&label=Star&color=1f6feb" alt="stars" /></a>
<a href="https://github.com/wangzan101/Mika/releases"><img src="https://img.shields.io/github/downloads/wangzan101/Mika/total?label=%E4%B8%8B%E8%BD%BD&color=2ea043" alt="downloads" /></a>
<a href="https://github.com/wangzan101/Mika/releases/latest"><img src="https://img.shields.io/github/v/release/wangzan101/Mika?include_prereleases&label=%E7%89%88%E6%9C%AC" alt="version" /></a>
<a href="../../LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-lightgrey" alt="license" /></a>

<br/>

<a href="https://trendshift.io/repositories/326940#achievements"><img src="https://trendshift.io/api/badge/trendshift/repositories/326940/daily?language=Kotlin" alt="#1 Kotlin Repository of the Day" width="250" height="55" /></a>
<a href="https://trendshift.io/repositories/326940#achievements"><img src="https://trendshift.io/api/badge/trendshift/repositories/326940/weekly?language=Kotlin" alt="#1 Kotlin Repository of the Week" width="250" height="55" /></a>
<a href="https://trendshift.io/repositories/326940#achievements"><img src="https://trendshift.io/api/badge/trendshift/repositories/326940/daily" alt="#5 Repository of the Day" width="250" height="55" /></a>

<br/>

[English](../../README.md) · 简体中文 · [繁體中文](README.zh-Hant.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md)

<br/>

<img src="../media/wechat-send-side.gif" alt="一句话，Mika 在后台屏上打开微信、找到联系人、发出消息" width="640" />

<sub>一句话「给文件传输助手发一条消息」：左边是 Mika 的对话，右边是它在后台屏上的每一步（加速 4 倍，聊天列表已打码）</sub>

</div>

## 必读

v0.2.48：侧栏标题改为「Mika Fork-北宇智控」，「MCP 连接器」改为「连接容器」，「空间」改为「空间应用」；重设计创建空间应用工作台，内置 7 套离线网页风格（含苹果官网风）与自由定制、沉浸式全屏网页容器及运行态实时换肤。

v0.2.47：本地空间可从聊天创建，并支持侧栏置顶、隐藏和从文件库找回。新增每日早报快照、订货草稿示例。未引入云托管；W25 尚待真机验证。

v0.2.46：侧栏新增「知识图谱」和「空间构建」。前者直达图谱和记忆管理；后者直接列出最近使用的小应用，并可打开或新建空间。新建只预填对话草稿。签名构建见 GitHub Actions，三星 W25 仍待真机验证。

2026-11-25 19:19（UTC+8）：v0.2.25 已发布，可覆盖 v0.2.24。同一屏上已经看清的连续操作会按顺序做，页面变化、失败、取消和确认会停住。看不清仍会看图。关于应用里的更新记录是中文。没有三星真机结果。

2026-11-25 16:26（UTC+8）：v0.2.24 已发布，可覆盖 v0.2.23。目标已经确定时先在本地打开，再读新屏幕。PR 103 已合并，签名发布成功。本机核对了两个安装包的摘要、版本和证书。没有三星真机结果。

近期各版本的中文更新说明见[仓库首页更新记录](../../README.md#近期版本更新说明)。


2026-11-25 的公开系统设置页直达写在首页必读。v0.2.23 已发布，证书与 v0.2.22 相同，可覆盖安装。JVM 单测通过不等于三星真机已验收。开发者选项可关掉「直接打开要去的页面」。

### 2026-11-22 23:21

- **日期**：2026-11-22 23:21（UTC+8）
- **更新人**：小美
- **测试结果**：PR #101 已合并，v0.2.22 已发布，versionCode 2022。本机已下载两个安装包，哈希与 GitHub 摘要一致，证书与 v0.2.21 相同，可覆盖安装。本机没有 Android SDK，本轮没有跑 gradle 测试；以 PR 检查和签名发布 workflow 的结果为准。发布 workflow 的 Android 16 模拟器只跑了既有冒烟测试。没有本轮 do_steps 教导的模拟器截图。真机未验证。固定流程“点搜索框 → 输入 → 点搜索”跑 5 次待用户验，不写成真机已确认批量调用。
- **来源**：用户 2026-11-22 晚定提速顺序先做 1 再做 2；这个项目不用逐项问授权，全部允许，直接推进。
- **状态**：v0.2.22 已发布。parallel_call_skipped 反馈改成教模型把已知的连续手机步骤放进一次 do_steps；执行器没动。do_each + screenmap（优化 2）下一轮再做。

### 2026-11-21 19:47

- **日期**：2026-11-21 19:47（UTC+8）
- **更新人**：小美
- **测试结果**：PR #100 已合并，v0.2.21 已发布，versionCode 2021。本机已下载两个安装包，哈希与 GitHub 摘要一致，证书与 v0.2.20 相同，可覆盖安装。本机没有 Android SDK，本轮没有跑 gradle 测试；以 PR 检查和签名发布 workflow 的结果为准。发布 workflow 的 Android 16 模拟器只跑了既有冒烟测试。没有本轮弧形菜单的模拟器截图。真机未验证。用户 19:24 附的视频是 v0.2.20 的表现，不写成真机已确认修复。
- **来源**：用户 2026-11-21 19:17、19:24（UTC+8）说 v0.2.20 快捷菜单打不开；这个项目不用逐项问授权，全部允许，直接推进。
- **状态**：v0.2.21 已发布。把 CapsuleArcPresenter.kt 恢复到 v0.2.19 状态，快捷菜单恢复 v0.2.19 的行为，能打开；飞出前半秒底部两颗芯片短暂重叠的问题会回来，等拿到真机崩溃日志再重新修。

### 2026-11-21 19:15

- **日期**：2026-11-21 19:15（UTC+8）
- **更新人**：小美
- **测试结果**：PR #99 已合并，v0.2.20 已发布，versionCode 2020。本机已下载两个安装包，哈希与 GitHub 摘要一致，证书与 v0.2.19 相同，可覆盖安装。本机没有 Android SDK，本轮没有跑 gradle 测试；以 PR 检查和签名发布 workflow 的结果为准。发布 workflow 的 Android 16 模拟器只跑了既有冒烟测试。没有本轮弧形菜单飞出的模拟器截图。真机未验证。用户 17:16 附的视频是 v0.2.19 的表现，不写成真机已确认修复。
- **来源**：用户 2026-11-21 17:16、17:17（UTC+8）的修复和发布要求；18:13 亲口说这个项目不用逐项问授权，全部允许，直接推进。
- **状态**：v0.2.20 已发布。四个芯片共用一个飞行时钟、同步飞出，飞出只走最后 1/4 路程并由小变大、淡入，全程不重叠；落位/收起复用开菜单时量好的位置。

### 2026-11-21 16:30

- **日期**：2026-11-21 16:30（UTC+8）
- **更新人**：小美
- **测试结果**：PR #98 已合并，v0.2.19 已发布，versionCode 2019。本机已下载两个安装包，哈希与 GitHub 摘要一致，证书与 v0.2.18 相同，可覆盖安装。本机没有 Android SDK，本轮没有跑 gradle 测试；以 PR 检查和签名发布 workflow 的结果为准。发布 workflow 的 Android 16 模拟器只跑了既有冒烟测试。没有本轮弧形菜单的模拟器截图。真机未验证。用户 15:38 附的截图是 v0.2.18 的表现，不写成真机已确认修复。
- **来源**：用户 2026-11-21 15:36、15:38（UTC+8）的修复和发布要求，15:48 批准。
- **状态**：v0.2.19 已发布。悬浮窗口展开快捷菜单后，动画结束把窗口挪回芯片自己的位置并缩到芯片大小，「截屏」和「隐藏助手」不再叠在同一行，四个窗口也不再互相盖着挡点按。

### 2026-11-21 12:01

- **日期**：2026-11-21 12:01（UTC+8）
- **更新人**：Cursor Agent
- **测试结果**：PR CI 与签名发布 CI 通过。本机已下载两个安装包，哈希与 GitHub 摘要一致，证书与 v0.2.17 相同，versionCode 2018。发布 workflow 的 Android 16 模拟器只跑了既有冒烟测试。没有本轮界面截图。真机未验证。没有按下跳动的视频，不写成真机已修好。四段项目状态在仓库首页必读。
- **来源**：用户 2026-11-21 11:21、11:22、11:31（UTC+8），以及父协调者 12:00 的发布核对。
- **状态**：v0.2.18 已发布。系统侧键留在原来的数字助手页里接通语音，不打开完整通话主界面。菜单语音才打开应用内通话页。普通手机电话仍没有 Mika 工具。

### 2026-11-21 11:05

- **日期**：2026-11-21 11:05（UTC+8）
- **更新人**：Cursor Agent
- **测试结果**：PR CI 与签名发布 CI 通过。发布 workflow 的 Android 16 模拟器只跑了既有冒烟测试。没有菜单截图。真机未验证。四段项目状态在仓库首页必读。
- **来源**：用户 2026-11-21 10:47（UTC+8）说「发布」。
- **状态**：v0.2.17 已发布，versionCode 2017，包名和证书与 v0.2.16 相同。问天气且未指定城市时，坐标只发给 Open-Meteo。

### 2026-11-21 09:02

- **日期**：2026-11-21 09:02（UTC+8）
- **更新人**：Cursor Agent
- **测试结果**：代码已改。CI run 44840865653 此前失败，修复后的提交还没推送，不能写成 CI 通过。模拟器未验证。真机未验证。
- **来源**：用户 2026-11-21 08:53（UTC+8）确认从 PR 95 继续。四段项目状态在仓库首页必读。
- **状态**：不合并、不发布。屏图只接入了能直接套上的部分，任务循环尚未接线。

### 2026-11-13

- **日期**：2026-11-13（UTC+8）
- **更新人**：Grok Build via Cursor cloud agent
- **测试结果**：`python3 tools/i18n/translations.py check` 通过。`./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin --stacktrace` 通过（5344 tests, 0 failures, 2 skipped；debug APK 与 androidTest 编译成功）。
- **来源**：老板 2026-11-13 design previews
- **状态**：代码已写完，未真机验证

### 2026-11-13 · 0.1.43

- **日期**：2026-11-13（UTC+8）
- **更新人**：Grok Build via Cursor cloud agent
- **测试结果**：`python3 tools/i18n/translations.py check` 通过。`./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin` 通过（5352 tests, 0 failures, 2 skipped；debug APK 与 androidTest 编译成功）。
- **来源**：老板 2026-11-13 06:39、06:41、06:43、06:49、06:50、06:55、06:56、06:58、06:59 真机反馈
- **状态**：代码已写完，未真机验证
- **说明**：接听设置每一项只编辑自己，音频通道只留一行。仅 AI 接听陌生号码默认关闭，通讯录联系人由本人接；没有通讯录权限时不打开该开关，也不把联系人当成陌生人。响铃超时转 AI 默认关闭，连续响铃 10 秒无人接听后转入 AI；本人接听和已识别的联系人先由人接，白名单排除不会被超时打破。AI 音色放进实时语音模型配置，显示「温柔女声」这类名称，已保存的音色保留。新建和编辑通话任务、通用应答、定时任务的语音输入改成和主页一样的底部输入栏：点按打字，长按说话，键盘弹起时输入栏上移，保存按钮不被挡住。「默认交代」改名为「通用应答」，副标题不变，已保存内容保留。回到首页时输入框自动聚焦并弹出键盘；空对话在输入框上方靠左显示「创建自动化任务」「创建AI电话业务」「个人助手」。输入框里的灰色提示按入口轮换，聚焦或开始输入后停止。首页去掉写死的四条示例；有本机使用记录时按频率和最近使用生成最多 4 条，点一下填入输入框、不直接发送，没有记录则不显示这张卡片。统计只存在本机，不上传。首页右上角与侧栏重复的附件和新建对话按钮已去掉；未保存草稿仍由侧栏「新对话」留住。

## 一句话，办成一件事

<table>
<tr>
<td align="center" width="33%"><img src="../media/wechat-group.gif" width="230" alt="翻完微信群，总结今天聊了啥" /><br/><b>「总结一下群里今天聊了啥」</b><br/><sub>后台翻完聊天记录再总结</sub></td>
<td align="center" width="33%"><img src="../media/amazon-cart.gif" width="230" alt="在购物网站挑充电器加进购物车" /><br/><b>「30 美元以内、4.5 星以上的充电器」</b><br/><sub>挑好加进购物车，停在结账前</sub></td>
<td align="center" width="33%"><img src="../media/xhs-summary.gif" width="230" alt="总结一位博主最近发的内容" /><br/><b>「总结这个博主最近发了什么」</b><br/><sub>打开 App 逐条看完再整理</sub></td>
</tr>
</table>

<details>
<summary>更多演示</summary>

<table>
<tr>
<td align="center" width="33%"><img src="../media/boss-greet.gif" width="230" alt="在招聘网站上给 3 个岗位打招呼" /><br/>在招聘网站上给 3 个岗位打招呼</td>
<td align="center" width="33%"><img src="../media/google-flights.gif" width="230" alt="找最便宜的直飞航班" /><br/>找旧金山到纽约最便宜的直飞</td>
<td align="center" width="33%"><img src="../media/hacker-news.gif" width="230" alt="读出首页前 5 条和分数" /><br/>读出新闻站首页前 5 条</td>
</tr>
<tr>
<td align="center"><img src="../media/job-greet.jpg" width="230" alt="找岗位、打招呼" /><br/>找岗位、打招呼</td>
<td align="center"><img src="../media/music-vip.jpg" width="230" alt="看广告领听歌权益" /><br/>看广告领听歌权益</td>
<td align="center"><img src="../media/food-order.jpg" width="230" alt="凑满减点外卖，付款前问你" /><br/>凑满减点外卖，付款前问你</td>
</tr>
</table>

</details>

## 为什么是 Mika

| | |
|---|---|
| 📱 **不占你的屏幕** | 在一块单独的后台屏上打开 App、点、打字、翻页，你照常用手机；想看就点开小画面 |
| 🧩 **什么 App 都能用** | 像人一样看屏幕、找按钮，不需要 App 开放接口，也不用事先适配 |
| 🌐 **网页上直接叫它** | 内置浏览器里，对着正在看的这一页说一句，它就在这一页上干活；你一碰页面它就停 |
| 🧠 **越用越会** | 记住你说过的偏好；办成的事自动总结成技能，下次更快更稳 |
| 🔒 **数据只在你手机上** | 没有 Mika 服务器；用你自己的模型 Key，或用 ChatGPT、xAI、OpenRouter 账号登录 |
| 🆓 **开源、免费** | Apache-2.0，代码全部公开 |

## 三步开始

1. **下载安装**：从 [Releases](https://github.com/wangzan101/Mika/releases/latest) 下载 APK。
2. **连上模型**：设置 › 模型，选一家服务商填 API Key，或者直接用账号登录（[模型与登录](../models.md)）。
3. **要操作手机 App 时**：按设置里「设置手机操作」的向导，在手机上配对一次无线调试（[设置指南](../setup-guide.md)）。只聊天、上网、处理文件可以跳过这一步。

然后说一句试试：「帮我订明天早上 9:40 和 10:00 的闹钟」「每天早上 8 点看看天气，下雨才告诉我」。

> 💡 手边有电脑？把这句话发给电脑上的 AI 助手，它会帮你装好：<br/>
> `请按 https://github.com/wangzan101/Mika/blob/main/docs/install-with-agent.md 的步骤，帮我把 Mika 安装到通过 USB 连着的安卓手机上。`

## 能做什么

| | |
|---|---|
| **操作 App** | 读长列表和聊天记录、点击输入、分享文字进 App；登录、验证码、付款请你接管 |
| **上网** | 内置电脑版浏览器，登录状态保留，能读页面、下载上传；翻页有节奏，遇到拦截交给你 |
| **此刻的屏幕** | 双击悬浮胶囊，把你正在看的这一屏发给 Mika：「这个怎么回」「帮我记下来」 |
| **定时与条件** | 「明早 9 点提醒我」「每周五做某件事」，到点在原对话里执行 |
| **随时插话、随时停** | 任务进行中继续说话补充要求，还没处理的可以长按撤回或修改；停下后交代做到哪了，说「继续」接着做 |
| **按住说话** | 输入框按住说话，字填进框里改了再发；悬浮胶囊长按说话，松开直接发出。用手机自带的语音识别，没有时可选服务商的语音模型 |
| **文件与计算** | 每个对话一个 Linux 沙箱，跑 Python、Node 和 shell，处理你发来的文件（arm64） |
| **电脑上也能用** | 电脑上的 AI 工具通过 CLI + Skill 或 MCP 给 Mika 派任务（[从电脑使用 Mika](../computer.md)） |

默认是**询问模式**：只有花钱（下单、付款）先问你，其他事直接做完；也可以换成**自主模式**。详见[询问与自主](../modes.md)。

每一项怎么用、有哪些细节，见[详细说明](../features.md)。

<details>
<summary>已经写了使用知识的 App 和网站（没写到的照样能用）</summary>

<!-- generated:knowledge:start -->
<!-- 这一段由 ./gradlew updateReadme 生成，不要手改 -->
| 类别 | 内置 |
|---|---|
| **App** | 支付宝、Android 设置、百家号、哔哩哔哩、BOSS直聘、Chrome、得到、抖音、飞书、Gmail、京东、即刻、快手、领英、美团、拼多多、QQ邮箱、淘宝、Telegram、今日头条、Uber、Uber Eats、微信、微博、WhatsApp、X、闲鱼、小红书、知乎 |
| **网站** | Amazon、哔哩哔哩、Google Calendar、豆瓣、抖音、GitHub、Instagram、Gmail、Google Maps、Telegram、百度贴吧、微博、搜狗微信、WhatsApp、小红书、小宇宙、YouTube、知乎、BOSS直聘 |
| **通用做法**（技能） | 改 Mika 自己的设置、把内容整理成文字、处理 PDF 文档、查清一件事、消息与邮件、做小应用、写技能 |
<!-- generated:knowledge:end -->

</details>

<details>
<summary>支持的模型服务商</summary>

<!-- generated:providers:start -->
<!-- 这一段由 ./gradlew updateReadme 生成，不要手改 -->
内置 DeepSeek、通义千问、阿里云百炼 Token Plan、Kimi、智谱、智谱 Coding Plan、硅基流动、火山方舟、MiniMax、阶跃星辰、腾讯混元、百度千帆、OpenRouter、Requesty、OpenCode Go、Anthropic、Gemini、OpenAI、xAI、Mistral、Groq、Ollama、LM Studio 等服务商预设；其他服务商选「自定义」，OpenAI 兼容、Anthropic、Gemini、OpenAI Responses 接口都能接。
<!-- generated:providers:end -->

也可以不填 Key：ChatGPT（Plus / Pro）、xAI / Grok、OpenRouter 账号登录。添加模型的步骤和各家登录的注意事项见[模型与登录](../models.md)。

</details>

## 能在哪些手机上用

| | 要求 |
|---|---|
| 聊天、上网、文件 | 安卓 11 及以上 |
| 操作手机 App | 安卓 12 及以上；**推荐安卓 14+**（后台屏有自己的焦点，不影响你在主屏打字） |
| Linux 沙箱 | arm64 设备 |

不确定自己的手机行不行？设置 › 恢复与修复 › **兼容性自检**，一分钟跑完 12 项，结果可以一键[反馈给我们](https://github.com/wangzan101/Mika/issues/new?template=device-report.yml)。

## 隐私与安全

- **没有 Mika 服务器**：你的话、屏幕内容只发给你自己配置的模型服务商。
- API Key、记忆加密保存在手机上；对话、运行记录只存在本机；检查更新只访问 GitHub。
- 自动操作第三方 App 和网站可能违反它们的用户协议，请自行判断。重要的事用询问模式，并检查结果。详见[免责声明](../disclaimer.md)。

<details>
<summary><b>常见问题</b></summary>

**无线调试自己关掉了？** 安卓在换 Wi-Fi、重启后会关掉它。Mika 会在你允许的前提下自己打开；连不上就回到「设置手机操作」重新配对。

**系统里找不到无线调试？** 有的手机系统去掉了这一项，可以用电脑经 USB 启动手机助手，见[设置指南](../setup-guide.md)。

**有的页面读不到、截不到？** 付款、输密码这类页面禁止截屏，Mika 会请你接管。

**能用自己电脑上跑的模型吗？** 可以，服务商选「自定义」，填局域网地址即可。

**更新从哪来？** 只从本仓库的 [Releases](https://github.com/wangzan101/Mika/releases) 发布；App 里「关于 › 检查更新」也能直接升级。

更多问答见[常见问题](../faq.md)。

</details>

## 社区与贡献

- **文档**：全部文档和阅读顺序见[文档目录](../README.md)
- **交流**：App 里「关于 › 联系作者」扫码加作者微信（请备注 Mika）；不用微信可以加入 [X 群聊](https://x.com/i/chat/group_join/g2116926829198246025/48B52j5svL)
- **关注作者**：X [@wangzan101](https://x.com/wangzan101)
- **反馈问题**：[提 Issue](https://github.com/wangzan101/Mika/issues/new/choose)，App 里「关于 › 反馈问题」可以附上诊断信息
- **参与贡献**：给某个 App、网站补一份使用知识（纯文本，不用写代码），或者贡献代码，见[贡献指南](../../.github/CONTRIBUTING.zh-CN.md)

## Star History

<a href="https://star-history.com/#wangzan101/Mika&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=wangzan101/Mika&type=Date&theme=dark&v=20261110-2017" />
    <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=wangzan101/Mika&type=Date&v=20261110-2017" width="600" />
  </picture>
</a>

## 贡献者

感谢每一位参与 Mika 的人：

<a href="https://github.com/wangzan101/Mika/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=wangzan101/Mika&max=100&columns=12" alt="Contributors" />
</a>

## 许可证

[Apache-2.0](../../LICENSE) · [NOTICE](../../NOTICE) · [第三方组件](../../licenses/THIRD_PARTY_NOTICES.md)

### 个人记忆

采集、云端授权、后台维护与验证范围见 [Mika Personal Memory 2.0](../personal-memory-2.md).
