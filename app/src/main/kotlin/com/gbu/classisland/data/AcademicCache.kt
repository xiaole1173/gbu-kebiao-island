// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.withTransaction
import com.gbu.classisland.edu.ExamItem
import com.gbu.classisland.edu.GradeItem
import com.gbu.classisland.edu.GradeKind

/**
 * 考试 / 成绩本地缓存（仅存本人数据，按账号摘要隔离）。
 *
 * 每次刷新某学期成功时整学期替换；空列表也是有效结果（会覆盖该学期的旧缓存）。
 * 刷新失败 / 未登录不会动这里的旧数据，界面可继续展示并提示离线 / 失败。
 */
@Entity(tableName = "exam_records", primaryKeys = ["accountHash", "semesterId", "examKey"])
data class ExamRecordEntity(
    val accountHash: String,
    val semesterId: String,
    val examKey: String,
    val courseCode: String = "",
    val courseName: String = "",
    val courseNameEn: String = "",
    val examNumber: String = "",
    val examTypeCode: String = "",
    val examTypeName: String = "",
    val examDate: String = "",
    val dateText: String = "",
    val weekdayText: String = "",
    val timeText: String = "",
    val weekOfTerm: Int? = null,
    val startSection: Int? = null,
    val endSection: Int? = null,
    val building: String = "",
    val room: String = "",
    val seat: String = "",
    val remark: String = "",
    val college: String = ""
)

@Entity(
    tableName = "grade_records",
    primaryKeys = ["accountHash", "kind", "semesterId", "recordKey"]
)
data class GradeRecordEntity(
    val accountHash: String,
    val kind: String,
    val semesterId: String,
    val recordKey: String,
    val position: Int = 0,
    val courseCode: String = "",
    val courseName: String = "",
    val courseNameEn: String = "",
    val college: String = "",
    val hours: String = "",
    val credits: String = "",
    val nature: String = "",
    val category: String = "",
    val totalScore: String = "",
    val finalScore: String = "",
    val registeredScore: String = "",
    val convertedScore: String = "",
    val scoreRemark: String = "",
    val recordType: String = "",
    val retakeFlag: String = "",
    val examMethod: String = "",
    val minorFlag: String = "",
    val rawJson: String = ""
)

/** 某个 (账号, 数据类型, 学期) 最后一次成功刷新的时间。 */
@Entity(tableName = "academic_fetch_state", primaryKeys = ["accountHash", "kind", "semesterId"])
data class AcademicFetchStateEntity(
    val accountHash: String,
    val kind: String,
    val semesterId: String,
    val fetchedAt: Long = 0L
)

/** 小型元数据缓存：学期列表、考试类型字典等（payloadJson）。 */
@Entity(tableName = "academic_meta", primaryKeys = ["accountHash", "metaKey"])
data class AcademicMetaEntity(
    val accountHash: String,
    val metaKey: String,
    val payloadJson: String,
    val fetchedAt: Long = 0L
)

@Dao
interface AcademicDao {

    @Query("SELECT * FROM exam_records WHERE accountHash = :accountHash AND semesterId = :semesterId")
    suspend fun getExams(accountHash: String, semesterId: String): List<ExamRecordEntity>

    @Query("DELETE FROM exam_records WHERE accountHash = :accountHash AND semesterId = :semesterId")
    suspend fun deleteExams(accountHash: String, semesterId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExams(rows: List<ExamRecordEntity>)

    @Query("SELECT * FROM grade_records WHERE accountHash = :accountHash AND kind = :kind AND semesterId = :semesterId ORDER BY position ASC")
    suspend fun getGrades(accountHash: String, kind: String, semesterId: String): List<GradeRecordEntity>

    @Query("DELETE FROM grade_records WHERE accountHash = :accountHash AND kind = :kind AND semesterId = :semesterId")
    suspend fun deleteGrades(accountHash: String, kind: String, semesterId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGrades(rows: List<GradeRecordEntity>)

    @Query("SELECT * FROM academic_fetch_state WHERE accountHash = :accountHash AND kind = :kind AND semesterId = :semesterId")
    suspend fun getFetchState(accountHash: String, kind: String, semesterId: String): AcademicFetchStateEntity?

    @Query("SELECT * FROM academic_fetch_state WHERE accountHash = :accountHash AND kind = :kind")
    suspend fun getFetchStates(accountHash: String, kind: String): List<AcademicFetchStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFetchState(state: AcademicFetchStateEntity)

    @Query("SELECT * FROM academic_meta WHERE accountHash = :accountHash AND metaKey = :metaKey")
    suspend fun getMeta(accountHash: String, metaKey: String): AcademicMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeta(meta: AcademicMetaEntity)

    @Query("DELETE FROM exam_records")
    suspend fun clearExams()

    @Query("DELETE FROM grade_records")
    suspend fun clearGrades()

    @Query("DELETE FROM academic_fetch_state")
    suspend fun clearFetchStates()

    @Query("DELETE FROM academic_meta")
    suspend fun clearMeta()
}

/** 清空全部考试成绩缓存（退出登录 / 切换账号时调用，避免上一个账号的数据残留在本机）。 */
suspend fun clearAcademicCache(db: AppDatabase) {
    db.withTransaction {
        val dao = db.academicDao()
        dao.clearExams()
        dao.clearGrades()
        dao.clearFetchStates()
        dao.clearMeta()
    }
}

fun ExamItem.toEntity(accountHash: String): ExamRecordEntity = ExamRecordEntity(
    accountHash = accountHash,
    semesterId = semesterId,
    examKey = examKey,
    courseCode = courseCode,
    courseName = courseName,
    courseNameEn = courseNameEn,
    examNumber = examNumber,
    examTypeCode = examTypeCode,
    examTypeName = examTypeName,
    examDate = examDate,
    dateText = dateText,
    weekdayText = weekdayText,
    timeText = timeText,
    weekOfTerm = weekOfTerm,
    startSection = startSection,
    endSection = endSection,
    building = building,
    room = room,
    seat = seat,
    remark = remark,
    college = college
)

fun ExamRecordEntity.toItem(): ExamItem = ExamItem(
    semesterId = semesterId,
    examKey = examKey,
    courseCode = courseCode,
    courseName = courseName,
    courseNameEn = courseNameEn,
    examNumber = examNumber,
    examTypeCode = examTypeCode,
    examTypeName = examTypeName,
    examDate = examDate,
    dateText = dateText,
    weekdayText = weekdayText,
    timeText = timeText,
    weekOfTerm = weekOfTerm,
    startSection = startSection,
    endSection = endSection,
    building = building,
    room = room,
    seat = seat,
    remark = remark,
    college = college
)

fun GradeItem.toEntity(accountHash: String): GradeRecordEntity = GradeRecordEntity(
    accountHash = accountHash,
    kind = kind.storageKey,
    semesterId = semesterId,
    recordKey = recordKey,
    position = position,
    courseCode = courseCode,
    courseName = courseName,
    courseNameEn = courseNameEn,
    college = college,
    hours = hours,
    credits = credits,
    nature = nature,
    category = category,
    totalScore = totalScore,
    finalScore = finalScore,
    registeredScore = registeredScore,
    convertedScore = convertedScore,
    scoreRemark = scoreRemark,
    recordType = recordType,
    retakeFlag = retakeFlag,
    examMethod = examMethod,
    minorFlag = minorFlag,
    rawJson = rawJson
)

fun GradeRecordEntity.toItem(kind: GradeKind): GradeItem = GradeItem(
    kind = kind,
    semesterId = semesterId,
    recordKey = recordKey,
    position = position,
    courseCode = courseCode,
    courseName = courseName,
    courseNameEn = courseNameEn,
    college = college,
    hours = hours,
    credits = credits,
    nature = nature,
    category = category,
    totalScore = totalScore,
    finalScore = finalScore,
    registeredScore = registeredScore,
    convertedScore = convertedScore,
    scoreRemark = scoreRemark,
    recordType = recordType,
    retakeFlag = retakeFlag,
    examMethod = examMethod,
    minorFlag = minorFlag,
    rawJson = rawJson
)
