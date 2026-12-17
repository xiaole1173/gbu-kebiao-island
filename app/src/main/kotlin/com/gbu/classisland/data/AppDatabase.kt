// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Course::class, LibraryCourse::class,
        ExamRecordEntity::class, GradeRecordEntity::class,
        AcademicFetchStateEntity::class, AcademicMetaEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun courseDao(): CourseDao
    abstract fun libraryCourseDao(): LibraryCourseDao
    abstract fun academicDao(): AcademicDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /** v1 → v2：新增课程库表（kcdm 主键，保存课程代码→学分/性质/类别）。 */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `library_course` (" +
                        "`kcdm` TEXT NOT NULL, `kcmc` TEXT NOT NULL, `xf` REAL NOT NULL, " +
                        "`kcxzmc` TEXT, `kclbmc` TEXT, `pylx` TEXT, PRIMARY KEY(`kcdm`))"
                )
            }
        }

        /** v2 → v3：courses 表新增 taskName 列（任务名称，含班级/分组信息）。 */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `courses` ADD COLUMN `taskName` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v3 → v4：新增考试 / 成绩本地缓存表（仅本人数据，按账号摘要隔离）。 */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `exam_records` (" +
                        "`accountHash` TEXT NOT NULL, `semesterId` TEXT NOT NULL, `examKey` TEXT NOT NULL, " +
                        "`courseCode` TEXT NOT NULL, `courseName` TEXT NOT NULL, `courseNameEn` TEXT NOT NULL, " +
                        "`examNumber` TEXT NOT NULL, `examTypeCode` TEXT NOT NULL, `examTypeName` TEXT NOT NULL, " +
                        "`examDate` TEXT NOT NULL, `dateText` TEXT NOT NULL, `weekdayText` TEXT NOT NULL, " +
                        "`timeText` TEXT NOT NULL, `weekOfTerm` INTEGER, `startSection` INTEGER, `endSection` INTEGER, " +
                        "`building` TEXT NOT NULL, `room` TEXT NOT NULL, `seat` TEXT NOT NULL, " +
                        "`remark` TEXT NOT NULL, `college` TEXT NOT NULL, " +
                        "PRIMARY KEY(`accountHash`, `semesterId`, `examKey`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `grade_records` (" +
                        "`accountHash` TEXT NOT NULL, `kind` TEXT NOT NULL, `semesterId` TEXT NOT NULL, " +
                        "`recordKey` TEXT NOT NULL, `position` INTEGER NOT NULL, " +
                        "`courseCode` TEXT NOT NULL, `courseName` TEXT NOT NULL, `courseNameEn` TEXT NOT NULL, " +
                        "`college` TEXT NOT NULL, `hours` TEXT NOT NULL, `credits` TEXT NOT NULL, " +
                        "`nature` TEXT NOT NULL, `category` TEXT NOT NULL, " +
                        "`totalScore` TEXT NOT NULL, `finalScore` TEXT NOT NULL, " +
                        "`registeredScore` TEXT NOT NULL, `convertedScore` TEXT NOT NULL, " +
                        "`scoreRemark` TEXT NOT NULL, `recordType` TEXT NOT NULL, `retakeFlag` TEXT NOT NULL, " +
                        "`examMethod` TEXT NOT NULL, `minorFlag` TEXT NOT NULL, `rawJson` TEXT NOT NULL, " +
                        "PRIMARY KEY(`accountHash`, `kind`, `semesterId`, `recordKey`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `academic_fetch_state` (" +
                        "`accountHash` TEXT NOT NULL, `kind` TEXT NOT NULL, `semesterId` TEXT NOT NULL, " +
                        "`fetchedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`accountHash`, `kind`, `semesterId`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `academic_meta` (" +
                        "`accountHash` TEXT NOT NULL, `metaKey` TEXT NOT NULL, " +
                        "`payloadJson` TEXT NOT NULL, `fetchedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`accountHash`, `metaKey`))"
                )
            }
        }

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "classisland.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { INSTANCE = it }
            }
    }
}
