package dev.frost819.newbv.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.frost819.newbv.data.datastore.AuthData
import dev.frost819.newbv.data.db.entity.UserEntity

object AppDatabaseMigrations {
    private val uniqueBusinessKeys =
        object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                mergeDuplicateUsers(db)
                db.execSQL("CREATE UNIQUE INDEX index_user_uid ON user(uid)")
                // 临时索引避免长历史上逐行扫描全表，兼容尚无窗口函数的旧版 SQLite。
                db.execSQL("CREATE INDEX history_order ON search_history(keyword, search_date, id)")
                db.execSQL(
                    """
                    DELETE FROM search_history WHERE id != (
                        SELECT h.id FROM search_history AS h WHERE h.keyword = search_history.keyword
                        ORDER BY h.search_date DESC, h.id DESC LIMIT 1
                    )
                    """.trimIndent(),
                )
                db.execSQL("DROP INDEX history_order")
                db.execSQL("CREATE UNIQUE INDEX index_search_history_keyword ON search_history(keyword)")
            }
        }

    val migrations: List<Migration> = listOf(uniqueBusinessKeys)

    private fun mergeDuplicateUsers(db: SupportSQLiteDatabase) {
        val rows = mutableListOf<UserEntity>()
        val query =
            """
            SELECT id, uid, username, avatar, auth, lock FROM user
            WHERE uid IN (SELECT uid FROM user GROUP BY uid HAVING COUNT(*) > 1)
            ORDER BY id DESC
            """.trimIndent()
        db.query(query).use { cursor ->
            while (cursor.moveToNext()) {
                rows +=
                    UserEntity(
                        id = cursor.getInt(0),
                        uid = cursor.getLong(1),
                        username = cursor.getString(2),
                        avatar = cursor.getString(3),
                        auth = cursor.getString(4),
                        lock = cursor.getString(5),
                    )
            }
        }
        val now = System.currentTimeMillis()
        for ((uid, users) in rows.groupBy { it.uid }) {
            // 凭据整份选取，避免将不同登录会话的令牌拼接到一起。
            val keep = users.maxBy { it.authQuality(now) }
            val username = users.firstOrNull { it.username.isNotBlank() }?.username.orEmpty()
            val avatar = users.firstOrNull { it.avatar.isNotBlank() }?.avatar.orEmpty()
            val lock = users.firstOrNull { it.lock.isNotBlank() }?.lock.orEmpty()
            db.execSQL(
                "UPDATE user SET username = ?, avatar = ?, lock = ? WHERE id = ?",
                arrayOf<Any?>(username, avatar, lock, keep.id),
            )
            db.execSQL("DELETE FROM user WHERE uid = ? AND id != ?", arrayOf<Any?>(uid, keep.id))
        }
    }

    private fun UserEntity.authQuality(now: Long): Int {
        val parsed = runCatching { AuthData.fromJson(auth) }.getOrNull()
        if (parsed == null) return if (auth.isNotBlank() && auth != "{}") 1 else 0
        if (parsed.uid != uid) return 0
        if (parsed.sessData.isBlank() && parsed.accessToken.isBlank()) return 2
        return when {
            parsed.tokenExpiredDate > now -> 5
            parsed.tokenExpiredDate <= 0L -> 4
            else -> 3
        }
    }
}
