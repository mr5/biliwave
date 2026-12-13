@file:Suppress("UNCHECKED_CAST")

package dev.frost819.newbv.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * 偏好设置委托。
 *
 * 提供三级读写机制，兼顾性能与持久化：
 * 1. 内存缓存：[flow]（[MutableStateFlow]），读操作直接命中内存，同步无锁。
 * 2. 写：立即更新内存（UI 瞬间响应），再异步写 DataStore（不阻塞 UI）。
 * 3. 初始化：[Prefs.init] 阻塞读取 DataStore 首帧数据填充内存，后续写入同步更新缓存。
 *
 * 支持两种委托工厂：
 * - 基本类型（String/Int/Boolean/Float/Long）：直接存储。
 * - 对象类型（Enum/Date/列表等）：通过 [save]/[restore] 映射到基本类型。
 *
 * @param T 业务层类型（如枚举、Date）。
 * @param P DataStore 持久化类型（String/Int/Boolean/Float/Long）。
 * @param key DataStore 键。
 * @param defaultValue 默认值（业务类型）。
 * @param save 业务类型 → 持久化类型 转换函数，默认直接强转。
 * @param restore 持久化类型 → 业务类型 转换函数，默认直接强转。
 */
class PrefDelegate<T, P>(
    private val key: Preferences.Key<P>,
    private val defaultValue: T,
    private val save: (T) -> P = { it as P },
    private val restore: (P) -> T = { it as T },
) : ReadWriteProperty<Any?, T> {
    /** 内存缓存流，初始值为默认值的持久化形式。 */
    internal val flow: MutableStateFlow<Any?> = MutableStateFlow(save(defaultValue))

    /**
     * 读取当前值。
     *
     * 直接读内存缓存，若无持久化值则返回 [defaultValue]。
     */
    override fun getValue(
        thisRef: Any?,
        property: KProperty<*>,
    ): T {
        val rawValue = flow.value as? P
        return if (rawValue != null) restore(rawValue) else defaultValue
    }

    /**
     * 写入新值。
     *
     * 1. 立即更新内存缓存，UI 瞬间响应。
     * 2. 异步写入 DataStore，不阻塞调用方。
     */
    override fun setValue(
        thisRef: Any?,
        property: KProperty<*>,
        value: T,
    ) {
        val persistValue = save(value)
        Prefs.persistValue(key, persistValue, flow)
    }

    /** 重置内存缓存为默认值的持久化形式（用于 [Prefs.clear]）。 */
    internal fun resetToDefault() {
        flow.value = save(defaultValue)
    }

    /** 与普通 setter 共用同一默认编码，批量恢复不在另一层复制默认常量。 */
    internal fun defaultPersistedValue(): P = save(defaultValue)
}

/**
 * 偏好设置管理器。
 *
 * 集中管理全部应用偏好项，通过 [PrefDelegate] 暴露读写属性。
 * 使用前必须在 Application.onCreate 调用 [init] 完成内存缓存初始化。
 *
 * 设计要点：
 * - [dataStore] 由 Hilt 注入（见 di 模块的 DataStoreModule）。
 * - 读操作同步无锁（命中内存），写操作异步持久化。
 * - [init] 阻塞读取首帧 DataStore 数据；有序短写入任务保持内存与磁盘同步。
 * - [init] 自动检查并生成 buvid / buvid3（若缺失）。
 *
 * 已删除（相对原版 BV）的偏好项：
 * - 代理相关：`enableProxy`、`proxyHttpServer`、`proxyGRPCServer`、`preferOfficialCdn`
 * - 播放器类型：`playerType`（仅 Media3，无需选择）
 * - FPS 显示：`showFps`（调试用，非用户功能）
 *
 * 使用示例：
 * ```
 * Prefs.init(dataStore)      // Application.onCreate
 * val isLogin = Prefs.isLogin // 任意位置读取
 * Prefs.isLogin = true        // 任意位置写入
 * ```
 *
 * @see PrefDelegate
 * @see PrefKeys
 * @see BuvidGenerator
 */
object Prefs {
    /** 持久化写入的协程作用域，使用 IO 调度器 + SupervisorJob（单次失败不影响后续）。 */
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** 应用生命周期的共享观察任务，与可等待完成的持久化写入任务分开。 */
    private val observerScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /** 所有委托的内存缓存流映射表，由 [registerDelegate] 填充。 */
    private val delegateMap = ConcurrentHashMap<Preferences.Key<*>, PrefDelegate<*, *>>()

    /** DataStore 实例，由 [init] 注入。 */
    @Volatile
    private var dataStoreRef: DataStore<Preferences>? = null

    /** DataStore 实例（仅供 [PrefDelegate] 内部异步写入使用）。 */
    internal val dataStore: DataStore<Preferences>
        get() = dataStoreRef ?: error("Prefs 未初始化，请先调用 Prefs.init(dataStore)")

    /** 初始化状态标志，防止重复初始化。 */
    @Volatile
    private var initialized = false

    /** 持久化写入互斥锁，避免并发 edit 冲突。 */
    private val persistMutex = Mutex()

    /** 登记写意图和缓存修改的短锁；磁盘等待与 tail.join 均在锁外执行。 */
    private val writeLock = Any()
    private var persistTail: Job? = null
    private val writeRevisions = mutableMapOf<Preferences.Key<*>, Long>()

    // ===== 委托工厂 =====

    /**
     * 创建基本类型委托。
     *
     * @param T 基本类型（String/Int/Boolean/Float/Long）。
     * @param key DataStore 键。
     * @param default 默认值。
     */
    private fun <T> pref(
        key: Preferences.Key<T>,
        default: T,
    ): PrefDelegate<T, T> = PrefDelegate(key, default).also { registerDelegate(key, it) }

    /**
     * 创建对象映射委托。
     *
     * @param T 业务类型。
     * @param P 持久化类型。
     * @param key DataStore 键。
     * @param default 默认值（业务类型）。
     * @param save 业务 → 持久化 转换。
     * @param restore 持久化 → 业务 转换。
     */
    private fun <T, P> pref(
        key: Preferences.Key<P>,
        default: T,
        save: (T) -> P,
        restore: (P) -> T,
    ): PrefDelegate<T, P> = PrefDelegate(key, default, save, restore).also { registerDelegate(key, it) }

    /** 注册委托到映射表，供 [init] 同步内存缓存使用。 */
    private fun <T, P> registerDelegate(
        key: Preferences.Key<P>,
        delegate: PrefDelegate<T, P>,
    ) {
        delegateMap[key] = delegate
    }

    // ===== 偏好项定义 =====

    // --- 账号 & 认证（PRD 7.8） ---

    /** 是否已登录。 */
    var isLogin by pref(PrefKeys.isLogin, false)

    /** 当前登录用户 UID。 */
    var uid by pref(PrefKeys.uid, 0L)

    /** SID（会话标识）。 */
    var sid by pref(PrefKeys.sid, "")

    /** SESSDATA Cookie 值。 */
    var sessData by pref(PrefKeys.sessData, "")

    /** bili_jct（csrf token）。 */
    var biliJct by pref(PrefKeys.biliJct, "")

    /** uid_ck_md5（登录校验值）。 */
    var uidCkMd5 by pref(PrefKeys.uidCkMd5, "")

    /** Token 过期时间。 */
    var tokenExpiredDate by pref(
        PrefKeys.tokenExpiredDate,
        Date(0),
        save = { it.time },
        restore = { Date(it) },
    )

    /** Access Token。 */
    var accessToken by pref(PrefKeys.accessToken, "")

    /** Refresh Token。 */
    var refreshToken by pref(PrefKeys.refreshToken, "")

    /** 一次提交当前会话，失败时不发布新凭证。null 表示退出，设备标识和无痕偏好不变。 */
    suspend fun saveAccount(auth: AuthData?) {
        val fields =
            preferencesOf(
                PrefKeys.uid to (auth?.uid ?: 0L),
                PrefKeys.uidCkMd5 to auth?.uidCkMd5.orEmpty(),
                PrefKeys.sid to auth?.sid.orEmpty(),
                PrefKeys.biliJct to auth?.biliJct.orEmpty(),
                PrefKeys.sessData to auth?.sessData.orEmpty(),
                PrefKeys.tokenExpiredDate to (auth?.tokenExpiredDate ?: 0L),
                PrefKeys.accessToken to auth?.accessToken.orEmpty(),
                PrefKeys.refreshToken to auth?.refreshToken.orEmpty(),
                PrefKeys.isLogin to (auth != null),
            ).asMap()
        val operation =
            synchronized(writeLock) {
                val store = dataStore
                enqueuePersist {
                    store.edit { values ->
                        fields.forEach { (key, value) -> values[key as Preferences.Key<Any>] = value }
                    }
                    synchronized(writeLock) {
                        if (dataStoreRef !== store) throw CancellationException("Preferences store replaced")
                        fields.forEach { (key, value) -> requireNotNull(delegateMap[key]).flow.value = value }
                    }
                }
            }
        operation.await().getOrThrow()
    }

    /** buvid（设备标识），首次启动自动生成。 */
    var buvid by pref(PrefKeys.buvid, "")

    /** buvid3（Web 端设备标识），首次启动自动生成。 */
    var buvid3 by pref(PrefKeys.buvid3, "")

    /** buvid3 是否已通过 SPI 接口注册（已注册则不再重复获取）。 */
    var buvid3FromSpi by pref(PrefKeys.buvid3FromSpi, false)

    /** 设备 cookie 字符串（buvid3 + b_nut 等），由 SPI 流程获取并持久化。 */
    var deviceCookies by pref(PrefKeys.deviceCookies, "")

    /** 无痕模式（不记录历史）。 */
    var incognitoMode by pref(PrefKeys.incognitoMode, false)

    // --- 网络 & API（PRD 7.5） ---

    /** 接口类型（Web/App）。 */
    var apiType by pref(
        PrefKeys.apiType,
        ApiType.Web,
        save = { it.ordinal },
        restore = { ApiType.fromOrdinal(it) },
    )

    /** 是否启用崩溃日志上传（默认关闭）。 */
    var crashReportEnabled by pref(PrefKeys.crashReportEnabled, false)

    /**
     * 点播起播前自动测速并选择最优 CDN（默认开启）。
     *
     * 开启后会对候选播放地址做小流量测速，选择吞吐最优的节点，并缓存测速结果。
     */
    var autoSelectCdn by pref(PrefKeys.autoSelectCdn, true)

    /** 内置优先级标识或用户明确指定的 HTTPS 地址，切换回内置选项时同时清除地址。 */
    var widevineProvisioning by pref(PrefKeys.widevineProvisioning, "auto")

    var lastWidevineProvision by pref(PrefKeys.lastWidevineProvision, "")

    // --- 播放器 - 视频（PRD 7.1） ---

    /** 默认画质。 */
    var defaultQuality by pref(
        PrefKeys.defaultQuality,
        Resolution.HighestAvailable,
        save = { it.code },
        restore = { Resolution.fromCode(it) },
    )

    /** 默认视频编码。 */
    var defaultVideoCodec by pref(
        PrefKeys.defaultVideoCodec,
        VideoCodec.AVC,
        save = { it.ordinal },
        restore = { VideoCodec.fromCode(it) },
    )

    /** 启用视频软解。 */
    var enableSoftwareVideoDecoder by pref(PrefKeys.enableSoftwareVideoDecoder, false)

    /** 播放结束动作。 */
    var actionAfterPlay by pref(
        PrefKeys.actionAfterPlay,
        ActionAfterPlay.PlayNext,
        save = { it.code },
        restore = { ActionAfterPlay.fromCode(it) },
    )

    /** 自动连播同视频分 P、PGC 分集与课程分集；不限制手动选集。 */
    var continuousEpisodes by pref(PrefKeys.continuousEpisodes, true)

    /** 自动连播 UGC 合集中的下一个不同 AV 视频；不限制手动上下集。 */
    var continuousCollections by pref(PrefKeys.continuousCollections, true)

    /** 自动使用当前普通视频的真实相关推荐；Pause / Exit 和循环仍优先。 */
    var continuousRecommendations by pref(PrefKeys.continuousRecommendations, true)

    /** 自定义播放快捷键（JSON 字符串）。 */
    var playerCustomShortcuts by pref(PrefKeys.playerCustomShortcuts, "")

    // --- 播放器 - 音频（PRD 7.1） ---

    /** 默认音频编码。 */
    var defaultAudio by pref(
        PrefKeys.defaultAudio,
        Audio.A192K,
        save = { it.code },
        restore = { Audio.fromCode(it) },
    )

    /** 下次取流时过滤已知实际帧率大于 60fps 的视频；未知 / DURL 试看保留。 */
    var filterAbove60Fps by pref(PrefKeys.filterAbove60Fps, false)

    /** 下次取流时过滤已知实际帧率大于 30fps 的视频；同时开启 60fps 时按本项过滤。 */
    var filterAbove30Fps by pref(PrefKeys.filterAbove30Fps, false)

    /** 启用 FFmpeg 音频软解。 */
    var enableFfmpegAudioRenderer by pref(PrefKeys.enableFfmpegAudioRenderer, false)

    // --- 播放器 - 弹幕（PRD 7.3） ---

    /** Independent master switch; disabling it preserves per-type filtering. */
    var defaultDanmakuEnabled by pref(PrefKeys.defaultDanmakuEnabled, true)

    /** 默认弹幕类型（多选，逗号分隔的序号字符串）。 */
    var defaultDanmakuTypes by pref(
        PrefKeys.defaultDanmakuTypes,
        listOf(DanmakuType.All, DanmakuType.Rolling, DanmakuType.Top, DanmakuType.Bottom),
        save = { list -> list.joinToString(",") { it.ordinal.toString() } },
        restore = { str ->
            if (str.isEmpty()) {
                emptyList()
            } else {
                str
                    .split(",")
                    .mapNotNull { runCatching { DanmakuType.entries[it.toInt()] }.getOrNull() }
            }
        },
    )

    /** 默认弹幕大小。 */
    var defaultDanmakuScale by pref(PrefKeys.defaultDanmakuScale, 1.75f)

    /** 默认弹幕透明度。 */
    var defaultDanmakuOpacity by pref(PrefKeys.defaultDanmakuOpacity, 0.7f)

    /** 默认弹幕速度因子。 */
    var defaultDanmakuSpeedFactor by pref(PrefKeys.defaultDanmakuSpeedFactor, 1f)

    /** 默认弹幕显示区域。 */
    var defaultDanmakuArea by pref(PrefKeys.defaultDanmakuArea, 0.5f)

    /** 默认防遮挡蒙版开关。 */
    var defaultDanmakuMask by pref(PrefKeys.defaultDanmakuMask, false)

    /** 是否以粗体渲染弹幕；与普通字重的参考样式保持一致。 */
    var defaultDanmakuBold by pref(PrefKeys.defaultDanmakuBold, false)

    /** 轨道拥挤时是否允许弹幕重叠；关闭时由引擎碰撞检测控制显示。 */
    var defaultDanmakuAllowOverlap by pref(PrefKeys.defaultDanmakuAllowOverlap, false)

    // --- 播放器 - 字幕（PRD 7.4） ---

    /** 新视频是否自动选择字幕；关闭时仍保留手选轨道和关闭操作。 */
    var autoLoadSubtitles by pref(PrefKeys.autoLoadSubtitles, false)

    /** 自动选轨允许 AI 回退；人工轨优先，此开关不限制用户明确手选 AI。 */
    var autoLoadAiSubtitles by pref(PrefKeys.autoLoadAiSubtitles, false)

    /** 字幕使用粗体；播放器与设置预览共用同一字形样式。 */
    var defaultSubtitleBold by pref(PrefKeys.defaultSubtitleBold, false)

    /** 播放字幕和预览共用的真实样式；缺失或未知值保留黑底白字。 */
    var defaultSubtitleStyle by pref(
        PrefKeys.defaultSubtitleStyle,
        SubtitleStyle.BlackWhite,
        save = { it.code },
        restore = SubtitleStyle::fromCode,
    )

    /** 默认字幕字号（SP）。 */
    var defaultSubtitleFontSize by pref(PrefKeys.defaultSubtitleFontSize, 24)

    /** 默认字幕背景不透明度；0 完全透明，1 完全不透明。 */
    var defaultSubtitleBackgroundOpacity by pref(PrefKeys.defaultSubtitleBackgroundOpacity, 0.4f)

    /** 默认字幕底部边距（DP）。 */
    var defaultSubtitleBottomPadding by pref(PrefKeys.defaultSubtitleBottomPadding, 12)

    // --- 播放器 - 界面（PRD 7.1/7.2） ---

    /** 默认播放速度。 */
    var defaultPlaySpeed by pref(
        PrefKeys.defaultPlaySpeed,
        PlaySpeed.X1,
        save = { it.code },
        restore = { PlaySpeed.fromCode(it) },
    )

    /** 常用倍速列表；读写均去重、过滤非法值并保留 1 倍速。 */
    var commonPlaySpeeds by pref(
        PrefKeys.commonPlaySpeeds,
        PlaybackSpeeds.defaults,
        save = { PlaybackSpeeds.normalizeCommon(it).joinToString(",") },
        restore = { raw -> PlaybackSpeeds.normalizeCommon(raw.split(',').mapNotNull(String::toFloatOrNull)) },
    )

    /** 新播放器会话使用上次的合法倍速；关闭时继续使用原默认播放速度。 */
    var rememberPlaySpeed by pref(PrefKeys.rememberPlaySpeed, false)

    /** 最近一次主动选择的合法倍速；即使暂时关闭记忆，选择仍立即持久化。 */
    var lastPlaySpeed by pref(
        PrefKeys.lastPlaySpeed,
        1f,
        save = PlaybackSpeeds::validLastSpeed,
        restore = PlaybackSpeeds::validLastSpeed,
    )

    /** 显示视频详情页（关闭后点击直接播放）。 */
    var showVideoInfo by pref(PrefKeys.showVideoInfo, true)

    /** 显示常显进度条。 */
    var showPersistentSeek by pref(PrefKeys.showPersistentSeek, false)

    /** 显示播放器调试信息。 */
    var showPlayerDebugInfo by pref(PrefKeys.showPlayerDebugInfo, false)

    // --- 应用界面（PRD 7.2） ---

    /** 界面缩放密度（默认 1f，app 层 init 时按屏幕宽度重新计算）。 */
    var density by pref(PrefKeys.density, 2f)

    /** 主导航位置；不覆盖已有启动页 / 首页 / 个人页排序。 */
    var navigationStyle by pref(
        PrefKeys.navigationStyle,
        NavigationStyle.Top,
        save = { it.code },
        restore = { NavigationStyle.fromCode(it) },
    )

    /** 导航项图标显示；关闭后八个入口仍保留文字和可访问名称。 */
    var showTabIcons by pref(PrefKeys.showTabIcons, true)

    /** 减少实际页面与组件运动；不修改系统全局动画或视频 / 弹幕速度。 */
    var reduceMotion by pref(PrefKeys.reduceMotion, false)

    /** 启动页（左侧导航项）。 */
    var homeLeftNavItem by pref(
        PrefKeys.homeLeftNavItem,
        LeftNaviItem.Home,
        save = { it.ordinal },
        restore = { LeftNaviItem.fromOrdinal(it) },
    )

    private val storedFirstHomeTopNavItem by pref(
        PrefKeys.firstHomeTopNavItem,
        HomeTopNavItem.Dynamics,
        save = { it.code },
        restore = { HomeTopNavItem.fromCode(it) },
    )

    private val storedTabConfiguration by pref(
        PrefKeys.tabConfiguration,
        TabConfiguration(),
        save = { it.encode() },
        restore = { TabConfiguration.decode(it) },
    )

    /** 十五个全局入口的显示和组内排序；赋值会标准化并独立持久化。 */
    var tabConfiguration: TabConfiguration
        get() = storedTabConfiguration
        set(value) {
            synchronized(writeLock) {
                val normalized = value.normalized()
                val encoded = normalized.encode()
                delegateMap[PrefKeys.tabConfiguration]?.flow?.value = encoded
                persistNavigation { it[PrefKeys.tabConfiguration] = encoded }
            }
        }

    /** 首页置顶 Tab；已有自定义排序时同步调整三个 Home 槽位，与旧置顶键一笔写入。 */
    var firstHomeTopNavItem: HomeTopNavItem
        get() = storedFirstHomeTopNavItem
        set(value) {
            synchronized(writeLock) {
                val configuration = tabConfiguration.withHomePin(value)
                val encoded = configuration.encode()
                delegateMap[PrefKeys.firstHomeTopNavItem]?.flow?.value = value.code
                delegateMap[PrefKeys.tabConfiguration]?.flow?.value = encoded
                persistNavigation {
                    it[PrefKeys.firstHomeTopNavItem] = value.code
                    if (configuration.order.isNotEmpty()) it[PrefKeys.tabConfiguration] = encoded
                }
            }
        }

    /** 只恢复导航配置默认，不改变旧首页/个人页置顶、导航位置、账号或播放偏好。 */
    fun resetTabConfiguration() {
        synchronized(writeLock) {
            delegateMap[PrefKeys.tabConfiguration]?.resetToDefault()
            persistNavigation { it.remove(PrefKeys.tabConfiguration) }
        }
    }

    /** 个人页置顶 Tab。 */
    var firstPersonalTopNavItem by pref(
        PrefKeys.firstPersonalTopNavItem,
        PersonalTopNavItem.ToView,
        save = { it.ordinal },
        restore = { PersonalTopNavItem.fromOrdinal(it) },
    )

    /** 显示搜索热词。 */
    var showHotword by pref(PrefKeys.showHotword, true)

    /** 主题模式（跟随系统/深色/浅色）。 */
    var themeMode by pref(
        PrefKeys.themeMode,
        ThemeMode.Dark,
        save = { it.ordinal },
        restore = { ThemeMode.fromOrdinal(it) },
    )

    // --- 存储设置（PRD 7.6） ---

    /** 缓存阈值（MB，0 = 无限制，默认无限制）。 */
    var cacheThreshold by pref(PrefKeys.cacheThreshold, 0)

    /** 缓存自动清空开关（关闭后不自动清理）。 */
    var cacheAutoClean by pref(PrefKeys.cacheAutoClean, true)

    /** 仅控制自动检查，手动检查不受限制。 */
    var autoCheckUpdate by pref(PrefKeys.autoCheckUpdate, true)

    /** 上次自动检查成功的时间戳（毫秒）。 */
    var lastUpdateCheck by pref(PrefKeys.lastUpdateCheck, 0L)

    /** 播放设置页及关联上次倍速的当前快照；所有字段在同一个缓存写锁下读取。 */
    fun playbackSettingsSnapshot(): PlaybackSettingsSnapshot =
        synchronized(writeLock) {
            PlaybackSettingsSnapshot(
                defaultQuality = defaultQuality,
                defaultVideoCodec = defaultVideoCodec,
                filterAbove60Fps = filterAbove60Fps,
                filterAbove30Fps = filterAbove30Fps,
                defaultAudio = defaultAudio,
                defaultPlaySpeed = defaultPlaySpeed,
                commonPlaySpeeds = commonPlaySpeeds,
                rememberPlaySpeed = rememberPlaySpeed,
                lastPlaySpeed = lastPlaySpeed,
                actionAfterPlay = actionAfterPlay,
                playerCustomShortcuts = playerCustomShortcuts,
                enableSoftwareVideoDecoder = enableSoftwareVideoDecoder,
                enableFfmpegAudioRenderer = enableFfmpegAudioRenderer,
                showPlayerDebugInfo = showPlayerDebugInfo,
                autoSelectCdn = autoSelectCdn,
                widevineProvisioning = widevineProvisioning,
            )
        }

    /**
     * 一笔恢复播放设置白名单中的字段，默认编码取自原委托；其它偏好保持原样。
     *
     * 磁盘失败返回 failure，且不发布默认缓存。成功后返回实际当前快照；排队后的新 setter
     * 保持最终优先，避免恢复完成时覆盖用户更新的值。调用方取消等待会正常抛取消异常，
     * 已排队的应用级短任务仍完成磁盘和缓存同步，不重建或控制正在播放的会话。
     */
    suspend fun resetPlaybackSettingsToDefaults(): Result<PlaybackSettingsSnapshot> {
        val operation =
            synchronized(writeLock) {
                val store = dataStore
                val defaults =
                    playbackSettingsKeys.associateWith { key ->
                        requireNotNull(delegateMap[key]).defaultPersistedValue()
                    }
                val revisions = playbackSettingsKeys.associateWith { writeRevisions[it] ?: 0L }
                enqueuePersist {
                    store.edit { values ->
                        defaults.forEach { (key, value) -> values[key as Preferences.Key<Any?>] = value }
                    }
                    synchronized(writeLock) {
                        if (dataStoreRef !== store) throw CancellationException("Preferences store replaced")
                        defaults.forEach { (key, value) ->
                            if ((writeRevisions[key] ?: 0L) == revisions[key]) {
                                delegateMap[key]?.flow?.value = value
                            }
                        }
                        playbackSettingsSnapshot()
                    }
                }
            }
        return operation.await()
    }

    // ===== Flow 属性（用于 Compose collectAsState 实时观察） =====

    /** 共用的当前账户 UID 流；页面按账号隔离请求，不依赖内部存储 key。 */
    val uidFlow: StateFlow<Long> by lazy {
        requireNotNull(flowOf(PrefKeys.uid))
            .map { it as? Long ?: 0L }
            .stateIn(observerScope, SharingStarted.Eagerly, uid)
    }

    /** 共用主题模式 Flow；主题重组不会创建额外常驻订阅。 */
    val themeModeFlow: StateFlow<ThemeMode> by lazy {
        requireNotNull(flowOf(PrefKeys.themeMode))
            .map { ThemeMode.fromOrdinal(it as? Int ?: ThemeMode.Dark.ordinal) }
            .stateIn(observerScope, SharingStarted.Eagerly, themeMode)
    }

    /** 共用 Density Flow；与持久化写入任务隔离并实时响应设置变更。 */
    val densityFlow: StateFlow<Float> by lazy {
        requireNotNull(flowOf(PrefKeys.density))
            .map { it as? Float ?: 2f }
            .stateIn(observerScope, SharingStarted.Eagerly, density)
    }

    /**
     * 共用的外观流，只建立一次上游订阅，避免每次主题重组创建一个全局常驻收集器。
     *
     * Prefs 重建存储时沿用各委托缓存流；真实值与默认值通过原有初始化流程恢复。
     */
    val appearanceFlow: StateFlow<AppearancePreferences> by lazy {
        combine(
            requireNotNull(flowOf(PrefKeys.navigationStyle)),
            requireNotNull(flowOf(PrefKeys.showTabIcons)),
            requireNotNull(flowOf(PrefKeys.reduceMotion)),
        ) { style, icons, motion ->
            AppearancePreferences(
                navigationStyle = NavigationStyle.fromCode(style as? Int ?: 0),
                showTabIcons = icons as? Boolean ?: true,
                reduceMotion = motion as? Boolean ?: false,
            )
        }.stateIn(
            observerScope,
            SharingStarted.Eagerly,
            AppearancePreferences(navigationStyle, showTabIcons, reduceMotion),
        )
    }

    /** 共用导航配置流；沿用稳定委托缓存和应用级观察作用域，重建存储后仍为同一实例。 */
    val navigationTabsFlow: StateFlow<NavigationTabPreferences> by lazy {
        combine(
            requireNotNull(flowOf(PrefKeys.tabConfiguration)),
            requireNotNull(flowOf(PrefKeys.firstHomeTopNavItem)),
        ) { configuration, homePin ->
            NavigationTabPreferences(
                TabConfiguration.decode(configuration as? String ?: ""),
                HomeTopNavItem.fromCode(homePin as? Int ?: HomeTopNavItem.Dynamics.code),
            )
        }.stateIn(
            observerScope,
            SharingStarted.Eagerly,
            NavigationTabPreferences(tabConfiguration, firstHomeTopNavItem),
        )
    }

    // ===== 初始化 =====

    /**
     * 初始化偏好设置。
     *
     * **必须在 Application.onCreate 调用**，且在依赖 Prefs 的模块初始化之前。
     *
     * 阻塞读取 DataStore 首帧数据，填充所有委托的内存缓存。
     * 之后不再监听 DataStore 变化——所有写入都经过 [PrefDelegate.setValue]，
     * 已同步更新内存缓存，无需 collect 反向同步（且避免部分写入时的竞态）。
     *
     * @param dataStore DataStore 实例（由 Hilt 注入）。
     */
    fun init(dataStore: DataStore<Preferences>) {
        check(!initialized) { "Prefs 已经初始化，禁止重复调用 init()" }
        val initialPrefs = runBlocking { SettingsMigrations.migrate(dataStore) }
        dataStoreRef = dataStore
        initialized = true
        delegateMap.forEach { (key, delegate) ->
            if (initialPrefs.contains(key)) {
                (delegate as PrefDelegate<Any?, Any?>).flow.value = initialPrefs[key]
            }
        }
        checkAndInitBuvid(initialPrefs)
    }

    /** 检查 buvid / buvid3 是否缺失，缺失则自动生成并持久化。 */
    private fun checkAndInitBuvid(prefs: Preferences) {
        if (!prefs.contains(PrefKeys.buvid) || prefs[PrefKeys.buvid].isNullOrEmpty()) {
            buvid = BuvidGenerator.generateBuvid()
        }
        if (!prefs.contains(PrefKeys.buvid3) || prefs[PrefKeys.buvid3].isNullOrEmpty()) {
            buvid3 = BuvidGenerator.generateBuvid3()
        }
    }

    /**
     * 在持久化协程作用域中执行写操作。
     *
     * 与普通 setter、导航和播放恢复共用有序短任务链，不创建常驻收集器。
     */
    internal fun launchPersist(block: suspend () -> Unit) {
        synchronized(writeLock) {
            enqueuePersist(block)
        }
    }

    /** 普通 setter 同步更新缓存并登记序号；捕获当前存储，旧任务不可能写入随后重建的存储。 */
    internal fun <P> persistValue(
        key: Preferences.Key<P>,
        value: P,
        cache: MutableStateFlow<Any?>,
    ) {
        synchronized(writeLock) {
            val store = dataStore
            writeRevisions[key] = (writeRevisions[key] ?: 0L) + 1L
            cache.value = value
            enqueuePersist { store.edit { it[key] = value } }
        }
    }

    /** 调用方持有 writeLock；先 join 前一个短任务，再获取磁盘锁，失败不阻塞后续操作。 */
    private fun <T> enqueuePersist(block: suspend () -> T): Deferred<Result<T>> {
        val previous = persistTail
        return scope
            .async {
                previous?.join()
                try {
                    Result.success(persistMutex.withLock { block() })
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Result.failure(error)
                }
            }.also { persistTail = it }
    }

    /** 导航同笔 edit 使用同一短任务链，保持配置 / 旧 pin / 恢复默认的既有操作次序。 */
    private fun persistNavigation(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        val store = dataStore
        enqueuePersist { store.edit { block(it) } }
    }

    /**
     * 重置所有偏好为默认值（测试用）。
     *
     * 清空 DataStore 并重置所有委托的内存缓存为默认值。
     */
    suspend fun clear() {
        check(initialized) { "Prefs 未初始化，无法 clear" }
        dataStore.edit { it.clear() }
        delegateMap.forEach { (_, delegate) -> delegate.resetToDefault() }
    }

    /** 获取指定偏好键对应的 [MutableStateFlow]（用于 Compose 观察偏好变化）。 */
    @Suppress("UNCHECKED_CAST")
    fun <T> flowOf(key: Preferences.Key<T>): MutableStateFlow<Any?>? = delegateMap[key]?.flow

    // ===== 测试辅助 =====

    /** 模拟进程重启或复用测试存储前，等待已排队的写入完成。 */
    @androidx.annotation.VisibleForTesting
    suspend fun awaitPendingWrites() {
        synchronized(writeLock) { persistTail }?.join()
    }

    /**
     * 重置初始化状态（仅测试用）。
     *
     * 允许在单元测试中重复 [init]：
     * 1. 重置初始化标志与 DataStore 引用。
     * 2. 将所有委托的内存缓存重置为默认值。
     * 3. 保留 [delegateMap] 不清空（委托本身在 object 加载时创建，无法重建）。
     *
     * 生产代码禁止调用。
     */
    @androidx.annotation.VisibleForTesting
    fun resetForTesting() {
        synchronized(writeLock) {
            initialized = false
            dataStoreRef = null
            delegateMap.forEach { (_, delegate) -> delegate.resetToDefault() }
        }
    }
}
