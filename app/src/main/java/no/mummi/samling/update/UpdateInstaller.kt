package no.mummi.samling.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/** Hands a downloaded apk to Android's installer. */
object UpdateInstaller {
    enum class Result { Started, NeedsPermission, WrongSignature, Unreadable }

    fun install(context: Context, apk: File): Result {
        if (!context.packageManager.canRequestPackageInstalls()) {
            // The user must allow this app to install apps once; they come back and press Install again.
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return Result.NeedsPermission
        }
        when (sameSigner(context, apk)) {
            false -> return Result.WrongSignature
            null -> return Result.Unreadable
            true -> Unit
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return Result.Started
    }

    /**
     * Android only installs an update signed with the same key as the installed app. Checking first
     * lets us explain why (e.g. a test build signed with another key) instead of a vague failure.
     */
    @Suppress("DEPRECATION")
    internal fun sameSigner(context: Context, apk: File): Boolean? = runCatching {
        val pm = context.packageManager
        fun signers(info: android.content.pm.PackageInfo?): Set<List<Byte>>? =
            if (Build.VERSION.SDK_INT >= 28) info?.signingInfo?.apkContentsSigners?.map { it.toByteArray().toList() }?.toSet()
            else info?.signatures?.map { it.toByteArray().toList() }?.toSet()
        val flag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val installed = signers(pm.getPackageInfo(context.packageName, flag))
        val candidate = signers(pm.getPackageArchiveInfo(apk.path, flag))
        if (installed == null || candidate == null) null else installed == candidate
    }.getOrNull()
}
