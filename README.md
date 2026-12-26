# 基米奈手机版

在安卓手机上，和自己电脑里的 [AGY（Antigravity CLI）](https://antigravity.google/docs/getting-started/?tab=cli) 聊天：看她做到哪一步、替你按“允许/拒绝”、传文件、收做好的文件、设提醒和定时任务。

> *An Android app and a small Mac service for chatting with your own Antigravity CLI over Tailscale. The app and docs are in Chinese.*

<img src="docs/home.png" width="240" alt="首页"> <img src="docs/options.png" width="240" alt="回答里的选项卡片">

个人爱好项目，和 Google、Antigravity、Gemini、Herdr、Tailscale 都没有关系。角色是同人形象，图片**不可商用**，见 [CREDITS.md](CREDITS.md)。

## 能做什么

- **聊天**：上滑进聊天，下拉回首页。能看到每一步在做什么，随时停下，切换和改名会话。
- **会变的回答**：要你决定时给选项，待办给能打勾的清单，数字画成小图表，几样东西对比时给左右滑的资料卡，其他时候还是文字。
- **确认**：她要离开沙盒或加定时任务时，手机弹出完整内容，点“允许这一次”或“拒绝”。
- **文件**：传图片和文件给她（每个 100 MB 以内）；她做好的文件直接收，MD、TXT、PDF 和简单的 Word 能在 App 里看。
- **提醒和定时任务**：提醒由手机自己的闹钟响，断网也响；定时任务到点让她去做，做完通知你。
- **长期记忆**：空闲 2 小时后自己整理，每天最多一次，手机上能看、改、撤销。
- **念出来**：点了才念，用 macOS 自带的声音。

## 需要什么

| | 说明 |
|---|---|
| 一台一直开着的 Mac | 只在 Apple 芯片的 Mac 上试过，Linux 和 Windows 没有试过 |
| [AGY](https://antigravity.google/docs/getting-started/?tab=cli) | 命令行版，用你自己的账号和额度。在 1.6.4 上试过 |
| [Herdr Core](https://github.com/herdrdev/herdr-core)（`hc`） | 让 AGY 在后台一直运行。在 0.1.22 上试过 |
| [Tailscale](https://tailscale.com/download) | 电脑和手机登录同一个账号。手机服务不对外网开放 |
| 安卓 8 以上的手机 | |
| JDK 21 和 Android SDK 36 | 想自己打安装包才需要，装 Android Studio 最省事 |

App 是靠读 AGY 的本机记录和终端画面工作的，不是官方接口，AGY 更新后可能要跟着改。

## 安装

1. 生成配置和她的工作文件夹（默认 `~/Kiminai`，要用一个新的空文件夹）：

   ```bash
   ./kiminai setup --user 你的称呼
   ```

2. 启动：

   ```bash
   ./kiminai start
   ```

   第一次用先看看 AGY 有没有要你登录。按 `ctrl+\` 离开，它会继续运行：

   ```bash
   hc attach kiminai
   ```

3. 下载打好的安装包，放到手机服务里：

   ```bash
   ./kiminai app
   ```

   想改 App 或自己打包，就换成 `scripts/apk.sh`。它第一次会联网下载依赖，并在 `~/.config/kiminai-phone` 生成你自己的签名密钥。**请备份那个文件夹**，丢了就只能卸载重装。两种安装包的签名不同，换用另一种要先卸载 App。

4. 生成配对码，按提示用手机浏览器打开网址，下载、安装、输入配对码：

   ```bash
   ./kiminai pair
   ```

有新版时，先 `git pull`，运行 `./kiminai stop`、`./kiminai start` 和 `./kiminai app`，再打开 App 点“检查更新”。

重启电脑后要再运行一次 `./kiminai start`，它会接着上次的对话。`./kiminai` 不带参数会列出全部用法。

小米手机要把 App 的省电策略改成“无限制”，不然熄屏后收不到通知。

## 改成你自己的

- **称呼、端口、声音、要不要自动整理记忆**：改 `config.json`，各项说明在 [server/conf.py](server/conf.py)。改完先 `stop` 再 `start`。
- **说话方式和规则**：改工作文件夹里的 `AGENTS.md`，下一条消息就生效。
- **权限和模型**：改工作文件夹里的 `agy-settings.json`，重新启动后生效。加新工具写在 `.agents/mcp_config.json`；会发送、删除、付款的工具一定放进 `ask`，手机才会弹出确认。
- **首页的三个按钮**：`Chat.kt` 里的 `ASKS`。
- **换别的语音合成**：改 [server/voice.py](server/voice.py) 的 `stream`。
- **自己打包时发新版**：把 `android/app/build.gradle.kts` 里的 `versionCode` 加 1，在 `CHANGELOG.md` 写一行以“App 版本号。”结尾，再运行 `scripts/apk.sh`，手机打开 App 时会提示更新。

## 卡片的写法

她按 `AGENTS.md` 的“卡片”一节写普通的代码块，App 认得 `选项`、`清单`、`图表`、`资料卡` 四种，写得不对就照原文显示。点选项只是替你说一句话，不会直接执行任何操作。

## 目录

| 位置 | 内容 |
|---|---|
| `kiminai` | 安装、启动、配对 |
| `server/` | 手机连的小服务：`server.py` 接口、通知和到点做事，`tasks.py` 提醒和定时，`memory.py` 整理记忆 |
| `agent/` | 她的规则、权限和启动脚本的模板 |
| `android/` | App，Kotlin + Compose |
| `tests/` | `python3 tests/phone.py`、`tasks.py`、`cards.py`，全用临时数据，不用装 AGY |

## 安全

先读 [SECURITY.md](SECURITY.md)。最重要的两条：不要把端口开到外网；不要把她的工作文件夹设成放着重要文件的地方。

## 许可

代码用 [Apache-2.0](LICENSE)。角色图片不在内，见 [CREDITS.md](CREDITS.md)。
