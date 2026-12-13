package dev.frost819.newbv.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.frost819.newbv.data.db.entity.UserEntity

/**
 * 账户数据访问对象。
 *
 * 提供多账户的增删改查，所有方法为 `suspend`，需在协程中调用。
 */
@Dao
interface UserDao {
    /** 在当前会话持久化失败时，回滚同一次操作的账号增删。 */
    @Transaction
    suspend fun changeAccount(change: suspend () -> Unit) {
        change()
    }

    /** 查询全部已登录账户。 */
    @Query("SELECT * FROM user")
    suspend fun getAll(): List<UserEntity>

    /**
     * 按 B 站 UID 查找账户。
     *
     * @param uid 用户 UID。
     * @return 命中的账户，无匹配返回 `null`。
     */
    @Query("SELECT * FROM user WHERE uid = :uid LIMIT 1")
    suspend fun findUserByUid(uid: Long): UserEntity?

    /** 插入一个或多个账户。 */
    @Insert
    suspend fun insert(vararg user: UserEntity)

    /** 删除一个或多个账户。 */
    @Delete
    suspend fun delete(vararg user: UserEntity)

    /** 资料请求可能晚于凭证或锁的变更，只写入服务端返回的展示字段。 */
    @Query("UPDATE user SET username = :username, avatar = :avatar WHERE uid = :uid")
    suspend fun updateProfile(
        uid: Long,
        username: String,
        avatar: String,
    ): Int

    /** 更新账户信息。 */
    @Update
    suspend fun update(user: UserEntity)
}

/** 在同一 Room 事务中查找和保存，重新登录只替换凭据。 */
suspend fun UserDao.saveAccount(user: UserEntity) {
    changeAccount {
        val current = findUserByUid(user.uid)
        if (current == null) {
            insert(user)
        } else {
            current.auth = user.auth
            update(current)
        }
    }
}
