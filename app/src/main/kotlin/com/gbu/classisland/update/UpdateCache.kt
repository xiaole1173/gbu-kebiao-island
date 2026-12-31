package com.gbu.classisland.update

/** 判断本地缓存 APK 是否与最新版本完全对应（同一应用、同一 versionCode）。 */
internal fun matchesCachedApk(
    packageName: String,
    versionCode: Int,
    apkPackageName: String?,
    apkVersionCode: Long?
): Boolean = apkPackageName == packageName && apkVersionCode == versionCode.toLong()
