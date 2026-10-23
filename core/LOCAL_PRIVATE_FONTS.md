# 本机私用调试字体

## 2026-10-23 私有发布补充

用户现已明确授权上传两个字体版本至其私有仓库 `mr5/biliwave`。当前构建约定见根目录 `RELEASING.md`：CI 显式 `-PprivateFonts=false`，本机显式 `-PprivateFonts=true` 可构建包含已有字体的 release，运行时由 `PRIVATE_UI_FONTS` 控制。字体原文件及签名不进入 Git；苹果字体 APK 仅上传该私有 Release。下文 debug-only / release 禁用的描述保留为早期实现与验证记录，当前规则以本段和发布文档为准。既有字体许可调研仍保留，不把自用说明视为权利方授权。

用户于 2026-10-23 明确要求使用本机 Apple 字体进行私用比较，不向第三方分发。本实现遵循该工作范围；**用户的私用说明不是字体权利方授予 Android 嵌入许可的证明**。既有授权研究见工作区 `references/TYPOGRAPHY.md`，其中关于 Apple / DynaComware 字体分发、软件嵌入和系统字体许可的限制仍需保留。

字体不下载、不上传、不进入 Git，也不进入 release 资产。生成文件只在已忽略的 `core/src/debug/assets/private_fonts/`。缺少目录、缺少任一 SC 字重或加载失败时，应用回退 Android 系统无衬线字体；干净克隆不要求安装 Apple 字体即可构建。源码与元数据说明可以提交，私有字体二进制与包含它们的 debug APK 不得对外分发。

在本机从仓库根目录准备：

```sh
python3 scripts/prepare_private_fonts.py
```

脚本只读取本机 `/System/Library/AssetsV2/**/AssetData/PingFang.ttc` 与 `/System/Library/Fonts/SFNS.ttf`；也允许用 `--pingfang` / `--sfns` 指定已授权使用的本地来源。没有字体下载地址或上传逻辑。它从 TTC 提取 SC 的真实 Regular 400、Medium 500、Semibold 600，保留原名称与轮廓、重建独立 SFNT 目录及校验和，不改名以掩盖来源。它不声称已取得额外字体许可。

本机提取结果：

| 文件 | 来源 / 字重 | 大小 | SHA-256 |
| --- | --- | --- | --- |
| `pingfang_sc_400.otf` | TTC face 3，SC Regular 400 | 13,227,080 bytes | `81de0f90870d81e5ea8f20e1e2f74275dcf1a6b1706774c520e09c88155e5475` |
| `pingfang_sc_500.otf` | TTC face 7，SC Medium 500 | 13,093,224 bytes | `2f9c81f494fea0941036c284c80340bfc29f26dba31ba8559aed6ee657be94f8` |
| `pingfang_sc_600.otf` | TTC face 11，SC Semibold 600 | 13,046,444 bytes | `74d7f9c70139508776c5434a6037329353c5f4b7e5db6fc9fff24699abb14253` |
| `sfns.ttf` | 本机原文件，`wght` 1–1000，默认 400；`opsz` 默认 28 | 7,872,432 bytes | `44890958f3e0b997028121ed7c7a789f3f5cce227c7a93ce8f86ec0db26da571` |

SC 三个文件是 CFF OpenType 静态字重，字体表中的 `fsType=0x0004`；SFNS 表中 `fsType=0` 仍不等于开放或可分发许可。三份 SC 共约 39 MB，加 SFNS 后约 47 MB 的未压缩私有资产；APK 体积需以实际构建测量，不预报压缩后大小。

## Android 与 Compose 接入

- release 中 `BuildConfig.DEBUG=false`，不会选择私有资产；debug source set 的字体不会打入 release。即使资产名称意外出现在 release，运行时仍选系统字体；发布前还应检查最终 APK 的资产列表。
- API 29+ 用 Android `Typeface.CustomFallbackBuilder` 构建 SFNS 主族、PingFang SC 中文 fallback、系统补充 fallback。SFNS 的 `wght` 分别设为 400 / 500 / 600，SC 也使用对应真实字重。通过三个 `AndroidFont` 交给 Compose 按字重选择，避免单个 `FontFamily(Typeface)` 包装忽略不同字重。
- API 21–28 不依赖可变字体或 API 29 fallback：整段混排使用 SC 静态 400 / 500 / 600；SFNS 若不被当前 Android 字体加载器接受，API 29+ 也回退这一方案。缺少完整 SC 集则整体回退系统字体。
- TV Material 与普通 Material 的全部文字角色使用同一字体族，保留已有字号 / 行高；四个 `BVTypography` 专用角色不再强制 `SansSerif`，从当前主题继承。私有族禁止合成粗体 / 斜体，未提供字重由真实相邻字重匹配；系统 fallback 保留原默认合成行为。页面上另行显式指定 `FontFamily.SansSerif` 仍会覆盖主题，应逐处检查。
- 嵌套 `BVTheme` 继承已选字体；同一应用 `AssetManager` 的字体族按资源所有者缓存，兄弟主题与主题重建复用同一 `FontFamily` / `Typeface`，并发首次加载只构建一次。release / 缺文件的系统回退也缓存。字体本地加载完成后才建立族，不引入网络或异步下载回流。

## 验证边界

已在 Mac 侧检查真实名称 / 字重、独立 SFNT 全文件校验和，并用本机 FreeType/fontconfig 识别三份提取字体；这不代替 Android 真机加载与截图。

`LocalUiFontsTest` 覆盖 release 禁用、缺文件回退、真实三字重及 30 个主题角色。主线 build18 已通过 core debug / release、app debug、字体单测和静态检查；release AAR 与 app release 合并资产均未包含 `private_fonts`。

core21 缓存修复后，core 共 42 项单测通过，包含同资源复用、系统回退缓存及并发首次加载回归；编译与静态检查通过，日志为本机 `/private/tmp/bv-atv-core-font-cache21.log`。

`LocalUiFontsDeviceTest` 最新四项均在 Android 模拟器通过，无跳过：两套 MaterialTheme 共享所选字体；400 / 600 中文实际位图不同；API29+ 混排族的中文与原 PingFang 400 位图一致、西文与 SFNS 400 位图一致；42 次兄弟主题 / 重建主题观测均复用同一 `FontFamily` 和两种原生 `Typeface` 实例。最新日志为本机 `/private/tmp/bv-atv-core-font-cache-device21.log`，前三项首次验证见 `/private/tmp/bv-atv-private-font-device18.log`。本次主题复用用例观察到 Java heap 从 88,803,984 到 95,029,904 bytes，native heap 从 17,306,096 到 17,674,720 bytes；这是单次测试进程中的观察，不是稳定性能基准或内存硬上限。缓存修复对 App 广泛回归中 OOM 的效果仍待新 APK 验证，不能据此宣称已彻底根治。

上述设备结果证明 Android 加载、fallback 选择与资源复用，不证明与 tvOS 输出逐像素一致。私有资产缺失时，两个仅私有字体专用用例会跳过。API28 源码审查确认 API29 字体类与构建调用隔离在受版本判断保护的私有实现中；API28 使用静态 SC 回退，这不代替 API28 真机加载与渲染验证。

相同字体文件也不保证与 tvOS 输出逐像素一致。Cheers 实际内部用字库仍未从运行时确认；应继续比较角色字号、字重、字距、基线、行高、抗锯齿与最终输出缩放。

弹幕 Canvas 增量复用 `rememberUiNativeTypefaces()` 从主题同一解析器获得的 400 / 600 原生 Typeface；release / 无私有字体时保留系统 DEFAULT / DEFAULT_BOLD。`DanmakuPlayerCompose` 在绑定前注入既有 `SimpleRenderer`，测量与描边 / 填充使用同一个字形。渲染器高度缓存按实际 Typeface 实例与字号区分，限制在单个渲染器内最多 64 项；绘制和测量互斥，避免后台缓存线程交叉改写 Paint。

字形实例改变时，播放器用新配置快照升级测量、布局、排布、bitmap 与渲染版本，旧队列继续持有旧版本；重复传入相同实例不会失效。后续外部配置先复制再保留这些版本，防止字体切换前保存的配置恢复旧 bitmap，或重提同一个旧对象时把队列对象错误升版。未调整字号、3px 描边、透明度、mask 或重叠逻辑。

主线已在 Android 设备测试通过 `DanmakuFontRenderingTest` 三项：主题 / Canvas 复用相同原生字形实例，混排文字的 measure 与 draw 对照原生 Paint 位图一致，同字号不同字体 / 字重及切换后高度缓存不串。日志为本机 `/private/tmp/bv-atv-danmaku-font-device19.log`。引擎另有五项 generation / 同实例重提回归，单测结果以统一构建报告为准。上述不等于五档字号、描边、材质或与 tvOS 的视觉校准已完成。
