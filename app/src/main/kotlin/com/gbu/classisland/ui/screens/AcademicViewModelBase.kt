// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.gbu.classisland.data.AppDatabase
import com.gbu.classisland.data.security.SecureStore
import com.gbu.classisland.data.settings.SettingsRepository
import com.gbu.classisland.edu.ACADEMIC_ZONE
import com.gbu.classisland.edu.AcademicError
import com.gbu.classisland.edu.AcademicErrorKind
import com.gbu.classisland.edu.AcademicException
import com.gbu.classisland.edu.AcademicRepository
import com.gbu.classisland.edu.EduApi
import com.gbu.classisland.edu.accountCacheHash
import com.gbu.classisland.edu.toAcademicError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

/** 考试页 / 成绩页共用的取数上下文（从设置与 SecureStore 读取本人凭据，不写日志）。 */
data class AcademicAccount(
    val hash: String,
    val userName: String,
    val password: String,
    val baseUrl: String,
    val authBaseUrl: String
)

abstract class AcademicViewModelBase(app: Application) : AndroidViewModel(app) {

    protected val settingsRepo = SettingsRepository(app)
    protected val secureStore = SecureStore(app)
    protected val db = AppDatabase.get(app)
    protected val dao = db.academicDao()

    /** 读取当前账号配置与凭据；未配置地址 / 未登录时抛出带类别的 AcademicException。 */
    protected suspend fun currentAccount(): AcademicAccount {
        val s = settingsRepo.settings.first()
        if (s.eduAuthBaseUrl.isBlank() || s.eduBaseUrl.isBlank()) {
            throw AcademicException(AcademicErrorKind.NOT_CONFIGURED)
        }
        val user = withContext(Dispatchers.IO) {
            runCatching { secureStore.read(KEY_USER) }.getOrNull()
        }?.trim().orEmpty()
        val pass = withContext(Dispatchers.IO) {
            runCatching { secureStore.read(KEY_PASS) }.getOrNull()
        }.orEmpty()
        if (user.isBlank() || pass.isBlank()) {
            throw AcademicException(AcademicErrorKind.NEED_LOGIN)
        }
        return AcademicAccount(
            hash = accountCacheHash(s.eduBaseUrl, user),
            userName = user,
            password = pass,
            baseUrl = s.eduBaseUrl,
            authBaseUrl = s.eduAuthBaseUrl
        )
    }

    protected fun newRepository(account: AcademicAccount): AcademicRepository =
        AcademicRepository(
            api = EduApi(authBaseUrl = account.authBaseUrl, baseUrl = account.baseUrl),
            db = db,
            accountHash = account.hash,
            userName = account.userName,
            password = account.password
        )

    protected fun errorOf(e: Throwable): AcademicError = e.toAcademicError()

    /** 今天（按北京时间，而不是设备时区）。 */
    protected fun todayInAcademicZone(): LocalDate = LocalDate.now(ACADEMIC_ZONE)

    protected fun nowInstant(): Instant = Instant.now()

    companion object {
        const val KEY_USER = "edu_user"
        const val KEY_PASS = "edu_pass"

        /** 缓存新鲜期：10 分钟内反复进入 / 切回页面只读本地缓存，不重复登录和请求教务；手动刷新不受限。 */
        const val STALE_MS = 10 * 60 * 1000L
    }
}
