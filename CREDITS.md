# 图片出处和许可

`android/app/src/main/res/drawable-nodpi/face_*.webp` 六张角色图片，以及 `docs/` 截图里出现的同一批图片，**不适用**本项目的 Apache-2.0 许可证。

| | 作者 | 许可 |
|---|---|---|
| 贴纸图片 | jiangnanquan，[agy-meme](https://github.com/jiangnanquan/agy-meme) | MIT，原文见 [LICENSES/agy-meme-MIT.txt](LICENSES/agy-meme-MIT.txt)。本项目缩小并转换了格式 |
| 角色设计 | ZipZipPipe，[《AI娘化》](https://www.pixiv.net/artworks/148186519) | 作者写明：方便取用，**需要标注作者，不可商用** |

贴纸的作者说明，角色设计是致敬 ZipZipPipe 的 Gemini 猫娘。两边的要求不一样，请按更严的来：**保留两位作者的署名，不要商用。** 想商用这个项目，请先换掉这六张图；App 图标用的是 `face_received.webp`，也会跟着换。

角色是同人形象，不代表 Google，也不是 Google 的官方形象。Gemini、Antigravity 是 Google 的商标，Tailscale、Herdr 归各自的权利人所有。

如果你是作者，希望修改署名或移除图片，请提一个 issue。

# 代码

`android/gradlew` 和 `android/gradle/wrapper/` 来自 Gradle，Apache-2.0。

打好的安装包里还带着这些库，都是 Apache-2.0：AndroidX 和 Jetpack Compose（The Android Open Source Project）、Kotlin 标准库、kotlinx.coroutines 和 kotlinx.serialization（JetBrains）、JSpecify、Guava 的 ListenableFuture。许可原文在安装包的 `assets/licenses/` 里。
