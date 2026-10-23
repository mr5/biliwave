package dev.frost819.newbv.app.data

import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.entity.user.MyInfoData
import dev.frost819.newbv.biliapi.repositories.AuthRepository
import dev.frost819.newbv.biliapi.repositories.ChannelRepository
import dev.frost819.newbv.biliapi.repositories.UserRepository
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.db.dao.UserDao
import dev.frost819.newbv.data.db.entity.UserEntity
import dev.frost819.newbv.data.repository.AccountRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [AccountRepository] 的实现。
 *
 * 聚合三层数据源：
 * - [UserDao]（Room）：多账户持久化
 * - [Prefs]（DataStore）：当前登录用户凭证
 * - [AuthRepository]（内存）：bili-api 层鉴权状态
 *
 * 通过 [uiState] 暴露当前登录状态给 UI 层观察。
 *
 * @property userDao Room DAO。
 * @property authRepository bili-api 鉴权状态。
 * @property userRepository 当前账户的空间头图资料来源。
 */
@Singleton
class AccountRepositoryImpl
    @Inject
    constructor(
        private val userDao: UserDao,
        private val authRepository: AuthRepository,
        private val channelRepository: ChannelRepository,
        private val userRepository: UserRepository,
    ) : AccountRepository {
        /** UI 状态：当前登录用户信息。 */
        private val _uiState = MutableStateFlow(AccountUiState())
        val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

        init {
            initFromPrefs()
        }

        /**
         * 从 Prefs 初始化登录态。
         *
         * 在 Application 启动后首次构造时调用，
         * 将 Prefs 中已有的凭证同步到 [AuthRepository] 和 [uiState]。
         */
        private fun initFromPrefs() {
            if (Prefs.isLogin) {
                syncToAuthRepository(
                    uid = Prefs.uid,
                    sessData = Prefs.sessData,
                    biliJct = Prefs.biliJct,
                    accessToken = Prefs.accessToken,
                )
                _uiState.update {
                    it.copy(
                        isLogin = true,
                        uid = Prefs.uid,
                        username = "",
                        avatar = "",
                    )
                }
            }
        }

        /**
         * 将凭证同步到 [AuthRepository]。
         *
         * bili-api 层的 Repository 通过 [AuthRepository] 读取当前凭证，
         * 此方法在用户切换或登录后调用。
         *
         * @param uid 用户 UID。
         * @param sessData SESSDATA Cookie。
         * @param biliJct bili_jct CSRF token。
         * @param accessToken App 接口 token。
         */
        private fun syncToAuthRepository(
            uid: Long,
            sessData: String,
            biliJct: String,
            accessToken: String,
        ) {
            authRepository.mid = uid
            authRepository.sessionData = sessData
            authRepository.biliJct = biliJct
            authRepository.accessToken = accessToken
            authRepository.buvid3 = Prefs.buvid3
            authRepository.buvid = Prefs.buvid

            BiliHttpApi.sessData = sessData
            BiliHttpApi.biliJct = biliJct
            BiliHttpApi.mid = uid
            BiliHttpApi.accessToken = accessToken
            if (accessToken.isNotBlank() && Prefs.buvid.isNotBlank()) {
                channelRepository.initDefaultChannel(accessToken, Prefs.buvid)
            } else {
                channelRepository.close()
            }
        }

        override suspend fun getAllUsers(): List<UserEntity> = userDao.getAll()

        override suspend fun findUserByUid(uid: Long): UserEntity? = userDao.findUserByUid(uid)

        override suspend fun upsertUser(user: UserEntity) {
            val existing = userDao.findUserByUid(user.uid)
            if (existing != null) {
                existing.auth = user.auth
                userDao.update(existing)
            } else {
                userDao.insert(user)
            }
        }

        override suspend fun deleteUser(user: UserEntity) {
            userDao.delete(user)
        }

        override fun isLogin(): Boolean = Prefs.isLogin

        override fun currentUid(): Long = Prefs.uid

        /**
         * 设置当前登录用户。
         *
         * 执行步骤：
         * 1. 从 [UserEntity.auth] 反序列化 [AuthData]。
         * 2. 写入 Prefs（使 bili-api 层可读取）。
         * 3. 同步到 [AuthRepository]。
         * 4. 更新 [uiState]。
         *
         * @param user 登录成功的用户。
         */
        override suspend fun setCurrentUser(user: UserEntity) {
            val authData = AuthData.fromJson(user.auth)
            authData.saveToPrefs()
            syncToAuthRepository(
                uid = authData.uid,
                sessData = authData.sessData,
                biliJct = authData.biliJct,
                accessToken = authData.accessToken,
            )
            _uiState.update {
                it.copy(
                    isLogin = true,
                    uid = user.uid,
                    username = user.username,
                    avatar = user.avatar,
                    level = 0,
                    currentMin = 0,
                    exp = 0,
                    nextExp = 0,
                    coins = null,
                    following = null,
                    follower = null,
                    topPhoto = null,
                    vipLabel = null,
                )
            }
            refreshUserInfo()
        }

        /**
         * 添加新登录用户。
         *
         * 若 UID 已存在则更新凭证，否则插入新记录。设置为当前用户。
         *
         * @param authData 登录返回的凭证。
         */
        suspend fun addUser(authData: AuthData) {
            val user =
                UserEntity(
                    uid = authData.uid,
                    username = "",
                    avatar = "",
                    auth = authData.toJson(),
                )
            upsertUser(user)
            authData.saveToPrefs()
            syncToAuthRepository(
                uid = authData.uid,
                sessData = authData.sessData,
                biliJct = authData.biliJct,
                accessToken = authData.accessToken,
            )
            _uiState.update {
                it.copy(
                    isLogin = true,
                    uid = authData.uid,
                    coins = null,
                    following = null,
                    follower = null,
                    topPhoto = null,
                    vipLabel = null,
                )
            }
            refreshUserInfo()
        }

        /**
         * 从网络刷新当前用户信息、真实账户统计及空间头图。
         *
         * 统计复用已请求的自身信息响应；头图复用 [UserRepository.getUserInfo]，不额外请求关注列表。
         */
        suspend fun refreshUserInfo() {
            if (!Prefs.isLogin) return
            val uid = Prefs.uid
            runCatching {
                val response: MyInfoData = BiliHttpApi.getUserSelfInfo().getResponseData()
                if (!Prefs.isLogin || Prefs.uid != uid) return
                val user = userDao.findUserByUid(uid) ?: return
                user.username = response.name
                user.avatar = response.face
                userDao.update(user)
                _uiState.update {
                    it.copy(
                        username = response.name,
                        avatar = response.face,
                        level = response.levelExp.currentLevel,
                        currentMin = response.levelExp.currentMin,
                        exp = response.levelExp.currentExp,
                        nextExp = response.levelExp.nextExp,
                        coins = response.coins.takeIf { amount -> amount.isFinite() && amount >= 0f },
                        following = response.following.takeIf { count -> count >= 0 },
                        follower = response.follower.takeIf { count -> count >= 0 },
                        vipLabel =
                            response.vip.label.text
                                .takeIf { response.vip.status == 1 && it.isNotBlank() },
                    )
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                if (Prefs.isLogin && Prefs.uid == uid) {
                    _uiState.update { it.copy(coins = null, following = null, follower = null, vipLabel = null) }
                }
            }
            refreshPersonalBanner(uid)
        }

        /** 获取同一账户已有空间 API 的头图；资料失败不会清空账户或影响登录态。 */
        private suspend fun refreshPersonalBanner(uid: Long) {
            if (!Prefs.isLogin || Prefs.uid != uid) return
            val topPhoto =
                runCatching {
                    withTimeout(10_000L) { userRepository.getUserInfo(mid = uid).topPhoto.ifBlank { null } }
                }.getOrElse { error ->
                    if (error is CancellationException && error !is TimeoutCancellationException) throw error
                    null
                }
            if (Prefs.isLogin && Prefs.uid == uid) {
                _uiState.update { it.copy(topPhoto = topPhoto) }
            }
        }

        /**
         * 从 Room 加载当前用户的用户名和头像（不请求网络）。
         */
        suspend fun reloadAvatar() {
            if (!Prefs.isLogin) return
            val user = userDao.findUserByUid(Prefs.uid) ?: return
            _uiState.update {
                it.copy(
                    username = user.username,
                    avatar = user.avatar,
                )
            }
        }

        override suspend fun logout() {
            val user = userDao.findUserByUid(Prefs.uid)
            if (user != null) {
                userDao.delete(user)
            }
            Prefs.apply {
                isLogin = false
                uid = 0L
                sid = ""
                sessData = ""
                biliJct = ""
                uidCkMd5 = ""
                accessToken = ""
                refreshToken = ""
                tokenExpiredDate = java.util.Date(0)
            }
            authRepository.apply {
                mid = null
                sessionData = null
                biliJct = null
                accessToken = null
            }
            channelRepository.close()
            _uiState.value = AccountUiState()
        }

        /**
         * 更新用户锁密码。
         *
         * @param uid 用户 UID。
         * @param lock 锁密码字符串（空字符串表示取消锁）。
         */
        suspend fun updateUserLock(
            uid: Long,
            lock: String,
        ) {
            val user = userDao.findUserByUid(uid) ?: return
            user.lock = lock
            userDao.update(user)
        }

        /**
         * 切换无痕模式。
         */
        fun toggleIncognitoMode() {
            Prefs.incognitoMode = !Prefs.incognitoMode
            _uiState.update { it.copy(incognitoMode = Prefs.incognitoMode) }
        }
    }

/**
 * 账户 UI 状态。
 *
 * @property isLogin 是否已登录。
 * @property uid 当前用户 UID。
 * @property username 用户名。
 * @property avatar 头像 URL。
 * @property level 用户等级。
 * @property currentMin 当前等级经验最低值。
 * @property exp 当前经验值（总经验）。
 * @property nextExp 下一等级所需经验值（门槛，非剩余）。Lv6 满级时为 0。
 * @property incognitoMode 无痕模式。
 * @property coins 当前账户真实硬币余额，未加载或失败时为 null。
 * @property following 当前账户真实关注数，未加载或失败时为 null。
 * @property follower 当前账户真实粉丝数，未加载或失败时为 null。
 * @property topPhoto 当前账户空间头图 URL，未提供或失败时为 null。
 * @property vipLabel 有效大会员标签，未开通、未加载或失败时为 null。
 */
data class AccountUiState(
    val isLogin: Boolean = false,
    val uid: Long = 0L,
    val username: String = "",
    val avatar: String = "",
    val level: Int = 0,
    val currentMin: Int = 0,
    val exp: Int = 0,
    val nextExp: Int = 0,
    val incognitoMode: Boolean = false,
    val coins: Float? = null,
    val following: Int? = null,
    val follower: Int? = null,
    val topPhoto: String? = null,
    val vipLabel: String? = null,
)
