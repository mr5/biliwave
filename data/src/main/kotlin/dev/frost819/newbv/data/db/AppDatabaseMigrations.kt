package dev.frost819.newbv.data.db

import androidx.room.migration.Migration

/**
 * 应用主数据库已验证的迁移注册表。
 *
 * 当前 BiliWave 的 schema 基线为版本 4，仅负责同一应用包内的数据升级。
 * schema 未改变时直接保留现有数据库；以后修改 schema 时，先保存历史 schema、编写保留数据
 * 回归测试，再在此注册迁移。遇到没有已验证路径的格式时拒绝打开并保留原文件，
 * 不使用 destructive fallback。
 */
object AppDatabaseMigrations {
    /** 已有完整历史 schema 和保留数据回归验证的迁移；版本 4 基线目前无需迁移。 */
    val migrations: List<Migration> = emptyList()
}
