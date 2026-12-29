package com.usage.claudewidget.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Downloads a new version and hands it to Android to install over the app on this phone. Only a
 * newer version of that very app gets that far, and Android itself refuses one with another signature.
 */
object Installer {
    private const val DONE = "com.usage.claudewidget.INSTALL_RESULT"

    suspend fun download(context: Context, offer: Offer, onProgress: (Int) -> Unit): File {
        val file = File(context.cacheDir, "update.apk")
        val key = Storage.get(context).appsKey.takeIf { offer.isPrivate }
        Http.download(offer.url, file, key?.let(GitHubKey::forFile).orEmpty(), onProgress)
        withContext(Dispatchers.IO) { check(context, file, offer.packageName) }
        return file
    }

    private fun check(context: Context, file: File, packageName: String) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val new = pm.getPackageArchiveInfo(file.path, flags) ?: throw IOException("The download isn't an app")
        val own = pm.getPackageInfo(packageName, flags)
        if (new.packageName != own.packageName) throw IOException("The download is another app")
        if (code(new) <= code(own)) throw IOException("The download isn't newer")
        val signer = signers(own)
        // Some phones don't report the signer of a file; Android then checks it at the install.
        val theirs = signers(new)
        if (theirs.isNotEmpty() && theirs != signer) throw IOException("The download has another signature")
    }

    private fun code(p: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()

    private fun signers(p: PackageInfo): Set<String> {
        val all = if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners
        else @Suppress("DEPRECATION") p.signatures
        return all.orEmpty().map { it.toCharsString() }.toSet()
    }

    /**
     * Installs [file] over [packageName]. Null when it worked, otherwise the reason in words. Android
     * closes this app when it updates itself. [confirm] shows Android's own question where it wants one.
     */
    suspend fun install(context: Context, file: File, packageName: String, confirm: (Intent) -> Unit): String? {
        val installer = context.packageManager.packageInstaller
        val id = withContext(Dispatchers.IO) { fill(installer, file, packageName) }
        return suspendCancellableCoroutine { cont ->
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != id) return
                    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let(confirm)
                        return
                    }
                    runCatching { context.unregisterReceiver(this) }
                    if (cont.isActive) cont.resume(reason(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)))
                }
            }
            val filter = IntentFilter(DONE)
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else @Suppress("UnspecifiedRegisterReceiverFlag") context.registerReceiver(receiver, filter)
            cont.invokeOnCancellation {
                runCatching { context.unregisterReceiver(receiver) }
                runCatching { installer.abandonSession(id) }
            }
            // Mutable, because Android adds the result to it.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val answer = PendingIntent.getBroadcast(context, id, Intent(DONE).setPackage(context.packageName), flags)
            installer.openSession(id).use { it.commit(answer.intentSender) }
        }
    }

    private fun fill(installer: PackageInstaller, file: File, packageName: String): Int {
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(packageName)
        params.setSize(file.length())
        // Android skips its question for this app itself and for apps it installed before; else it asks.
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("app", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
        }
        return id
    }

    private fun reason(status: Int, detail: String?): String? = when (status) {
        PackageInstaller.STATUS_SUCCESS -> null
        PackageInstaller.STATUS_FAILURE_ABORTED -> "The update was cancelled."
        PackageInstaller.STATUS_FAILURE_STORAGE -> "There isn't enough space on the phone."
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Your phone blocked the update."
        PackageInstaller.STATUS_FAILURE_CONFLICT -> "This version has another signature, so Android refused it."
        else -> "Android couldn't install it. ${detail.orEmpty()}".trim()
    }
}
