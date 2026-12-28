package com.canonly.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

object AboutConstants {
    const val PRIVACY_POLICY_URL = "https://canonly.web.app/privacy"
    const val ACCOUNT_DELETION_URL = "https://canonly.web.app/delete-account"
    const val SUPPORT_EMAIL = "support@canonly.app"
}

data class OpenSourceLibraryNotice(
    val name: String,
    val author: String,
    val license: String,
    val url: String
)

object OpenSourceCatalog {
    val libraries: List<OpenSourceLibraryNotice> = listOf(
        OpenSourceLibraryNotice(
            name = "Dela Gothic One font (display letters, changed: Latin only)",
            author = "The Dela Gothic Project Authors",
            license = "SIL Open Font License 1.1",
            url = "https://github.com/syakuzen/DelaGothic"
        ),
        OpenSourceLibraryNotice(
            name = "IBM Plex Sans font (text, changed: Latin only)",
            author = "IBM Corp.",
            license = "SIL Open Font License 1.1",
            url = "https://github.com/IBM/plex"
        ),
        OpenSourceLibraryNotice(
            name = "Jetpack Compose & Material 3",
            author = "The Android Open Source Project",
            license = "Apache License 2.0",
            url = "https://developer.android.com/jetpack/compose"
        ),
        OpenSourceLibraryNotice(
            name = "AndroidX Core, SplashScreen, Room, WorkManager, DataStore, Glance, Credentials & Navigation",
            author = "The Android Open Source Project",
            license = "Apache License 2.0",
            url = "https://developer.android.com/jetpack/androidx"
        ),
        OpenSourceLibraryNotice(
            name = "Kotlin Standard Library, Coroutines & kotlinx.serialization",
            author = "JetBrains s.r.o.",
            license = "Apache License 2.0",
            url = "https://github.com/Kotlin/kotlinx.serialization"
        ),
        OpenSourceLibraryNotice(
            name = "Firebase Android SDKs (Auth, Firestore, AI Logic, Remote Config, App Check, Crashlytics, Analytics)",
            author = "Google LLC",
            license = "Apache License 2.0",
            url = "https://github.com/firebase/firebase-android-sdk"
        ),
        OpenSourceLibraryNotice(
            name = "Retrofit & OkHttp",
            author = "Square, Inc.",
            license = "Apache License 2.0",
            url = "https://square.github.io/retrofit/"
        ),
        OpenSourceLibraryNotice(
            name = "Coil (Coroutine Image Loader)",
            author = "Coil Contributors",
            license = "Apache License 2.0",
            url = "https://coil-kt.github.io/coil/"
        )
    )
}

object AboutSupportHelpers {
    fun buildProblemReportSubject(versionName: String): String =
        "Canonly Problem Report (v$versionName)"

    fun buildProblemReportBody(
        versionName: String,
        versionCode: Int,
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        androidRelease: String = Build.VERSION.RELEASE.orEmpty(),
        sdkInt: Int = Build.VERSION.SDK_INT
    ): String {
        val deviceLine = listOf(manufacturer.trim(), model.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .ifEmpty { "Unknown device" }
        val osLine = if (androidRelease.isNotBlank()) {
            "Android $androidRelease (API $sdkInt)"
        } else {
            "Android API $sdkInt"
        }
        return buildString {
            appendLine("Please describe the problem you encountered:")
            appendLine()
            appendLine("---")
            appendLine("App version: $versionName ($versionCode)")
            appendLine("Device model: $deviceLine")
            append("OS version: $osLine")
        }
    }

    fun buildProblemReportMailtoUri(
        versionName: String,
        versionCode: Int,
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        androidRelease: String = Build.VERSION.RELEASE.orEmpty(),
        sdkInt: Int = Build.VERSION.SDK_INT
    ): String {
        val subject = Uri.encode(buildProblemReportSubject(versionName))
        val body = Uri.encode(
            buildProblemReportBody(
                versionName = versionName,
                versionCode = versionCode,
                manufacturer = manufacturer,
                model = model,
                androidRelease = androidRelease,
                sdkInt = sdkInt
            )
        )
        return "mailto:${AboutConstants.SUPPORT_EMAIL}?subject=$subject&body=$body"
    }

    fun buildDirectEmailMailtoUri(email: String = AboutConstants.SUPPORT_EMAIL): String =
        "mailto:$email"

    fun openExternalUrl(context: Context, url: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
    }

    fun openEmailIntent(context: Context, mailtoUri: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse(mailtoUri)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
    }
}
