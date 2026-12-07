package uk.georgehall.whenthefis.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import uk.georgehall.whenthefis.BuildConfig
import uk.georgehall.whenthefis.core.SessionStore
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What `dist/latest.json` in the repository says the newest APK is. Written by `scripts/release.sh`.
 * `min_version_code`: installs older than this are told the update is required.
 */
@Serializable
data class UpdateManifest(
    @SerialName("version_code") val versionCode: Int,
    @SerialName("version_name") val versionName: String,
    @SerialName("apk_url") val apkUrl: String,
    val sha256: String? = null,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    val notes: String? = null,
    @SerialName("min_version_code") val minVersionCode: Int = 0,
    @SerialName("released_at") val releasedAt: String? = null,
) {
    fun isNewerThan(code: Int) = versionCode > code
    fun isRequiredFor(code: Int) = minVersionCode > code
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val manifest: UpdateManifest, val required: Boolean) : UpdateState
    data class Downloading(val manifest: UpdateManifest, val progress: Float?) : UpdateState
    /** Android needs "Install unknown apps" allowed for this app before it can update itself. */
    data class NeedsPermission(val manifest: UpdateManifest) : UpdateState
    data class Installing(val manifest: UpdateManifest) : UpdateState
    data class Failed(val message: String, val manifest: UpdateManifest?) : UpdateState
}

/**
 * Self-updater for the sideloaded APK: checks a small JSON manifest, downloads the new APK,
 * verifies its SHA-256, package name, version and signing key, then hands it to PackageInstaller.
 * Android always asks the person to confirm the first time; later updates may install with one tap.
 */
@Singleton
class AppUpdater @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val store: SessionStore,
) {
    companion object {
        const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val ACTION_INSTALL_STATUS = "uk.georgehall.whenthefis.UPDATE_INSTALL_STATUS"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // Separate client: no auth headers or API host rewriting, and never send the session token to GitHub.
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val lock = Mutex()
    private val updatesDir get() = File(ctx.cacheDir, "updates").apply { mkdirs() }

    val currentVersionCode: Int get() = BuildConfig.VERSION_CODE
    val currentVersionName: String get() = BuildConfig.VERSION_NAME

    /** Checks at most every few hours (on app open and from the daily worker), unless [force]. */
    suspend fun checkIfDue(force: Boolean = false): UpdateManifest? {
        if (!force && System.currentTimeMillis() - store.lastUpdateCheck < CHECK_INTERVAL_MS) {
            return (state.value as? UpdateState.Available)?.manifest
        }
        return check()
    }

    suspend fun check(): UpdateManifest? = lock.withLock {
        val busy = state.value
        if (busy is UpdateState.Downloading || busy is UpdateState.Installing) return (busy as? UpdateState.Downloading)?.manifest
        _state.value = UpdateState.Checking
        val result = runCatching { fetchManifest() }
        store.lastUpdateCheck = System.currentTimeMillis()
        result.fold(
            onSuccess = { m ->
                if (m.isNewerThan(currentVersionCode)) {
                    _state.value = UpdateState.Available(m, m.isRequiredFor(currentVersionCode))
                    m
                } else {
                    _state.value = UpdateState.UpToDate
                    cleanUp()
                    null
                }
            },
            onFailure = {
                _state.value = UpdateState.Failed("Couldn't check for updates. ${it.message ?: ""}".trim(), null)
                null
            },
        )
    }

    private suspend fun fetchManifest(): UpdateManifest = withContext(Dispatchers.IO) {
        // Cache-buster: raw GitHub files are CDN-cached for a few minutes.
        val url = Uri.parse(BuildConfig.UPDATE_MANIFEST_URL).buildUpon().appendQueryParameter("t", (System.currentTimeMillis() / 60_000).toString()).build().toString()
        http.newCall(Request.Builder().url(url).header("Cache-Control", "no-cache").build()).execute().use { r ->
            if (!r.isSuccessful) error("Server said ${r.code}")
            json.decodeFromString(UpdateManifest.serializer(), r.body!!.string())
        }
    }

    /** Downloads (or reuses an already-downloaded) APK, verifies it, then starts the install. */
    suspend fun downloadAndInstall(manifest: UpdateManifest) {
        if (!canInstall()) { _state.value = UpdateState.NeedsPermission(manifest); return }
        val apk = runCatching { download(manifest) }.getOrElse {
            _state.value = UpdateState.Failed("Download failed. ${it.message ?: ""}".trim(), manifest)
            return
        }
        val problem = verify(apk, manifest)
        if (problem != null) {
            apk.delete()
            _state.value = UpdateState.Failed(problem, manifest)
            return
        }
        _state.value = UpdateState.Installing(manifest)
        runCatching { install(apk) }.onFailure {
            _state.value = UpdateState.Failed("Couldn't start the install. ${it.message ?: ""}".trim(), manifest)
        }
    }

    /** Download only (used by the background worker when auto-download is on). */
    suspend fun predownload(manifest: UpdateManifest): Boolean = runCatching {
        val f = download(manifest, quiet = true)
        verify(f, manifest)?.let { f.delete(); false } ?: true
    }.getOrDefault(false)

    private fun apkFile(m: UpdateManifest) = File(updatesDir, "WhenTheFIs-${m.versionCode}.apk")

    private suspend fun download(m: UpdateManifest, quiet: Boolean = false): File = withContext(Dispatchers.IO) {
        val target = apkFile(m)
        if (target.exists() && m.sha256 != null && sha256(target).equals(m.sha256, ignoreCase = true)) return@withContext target
        val part = File(updatesDir, target.name + ".part")
        if (!quiet) _state.value = UpdateState.Downloading(m, 0f)
        http.newCall(Request.Builder().url(m.apkUrl).build()).execute().use { r ->
            if (!r.isSuccessful) error("Server said ${r.code}")
            val body = r.body ?: error("Empty download")
            val total = body.contentLength().takeIf { it > 0 } ?: m.sizeBytes
            var read = 0L
            var lastEmit = 0L
            body.byteStream().use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (!quiet && read - lastEmit > 128 * 1024) {
                            lastEmit = read
                            _state.value = UpdateState.Downloading(m, total?.let { (read.toFloat() / it).coerceIn(0f, 1f) })
                        }
                    }
                }
            }
        }
        target.delete()
        if (!part.renameTo(target)) error("Couldn't save the download")
        target
    }

    /** Returns a reason to refuse the file, or null if it's safe to install. */
    private suspend fun verify(apk: File, m: UpdateManifest): String? = withContext(Dispatchers.IO) {
        if (m.sha256 != null && !sha256(apk).equals(m.sha256, ignoreCase = true)) return@withContext "The download was damaged (checksum mismatch). Try again."
        val pm = ctx.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive: PackageInfo = (if (Build.VERSION.SDK_INT >= 33) pm.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        else @Suppress("DEPRECATION") pm.getPackageArchiveInfo(apk.path, flags)) ?: return@withContext "The download isn't a valid app."
        if (archive.packageName != ctx.packageName) return@withContext "The download is a different app."
        val code = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else @Suppress("DEPRECATION") archive.versionCode.toLong()
        if (code <= currentVersionCode) return@withContext "The download isn't newer than this version."
        val installed = if (Build.VERSION.SDK_INT >= 33) pm.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        else @Suppress("DEPRECATION") pm.getPackageInfo(ctx.packageName, flags)
        if (signers(archive) != signers(installed)) return@withContext "The download is signed with a different key, so Android won't install it over this app."
        null
    }

    private fun signers(p: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val info = p.signingInfo ?: return emptySet()
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else @Suppress("DEPRECATION") p.signatures
        return sigs.orEmpty().map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
    }

    private fun install(apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= 26) setInstallReason(android.content.pm.PackageManager.INSTALL_REASON_USER)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(ctx, UpdateInstallReceiver::class.java).setAction(ACTION_INSTALL_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
        }
    }

    /** Called by [UpdateInstallReceiver] when the installer reports back. */
    internal fun onInstallResult(success: Boolean, message: String?) {
        val m = when (val s = state.value) {
            is UpdateState.Installing -> s.manifest
            is UpdateState.Available -> s.manifest
            else -> null
        }
        _state.value = if (success) UpdateState.UpToDate
        else UpdateState.Failed(message?.let { "Install didn't finish: $it" } ?: "Install was cancelled.", m)
    }

    fun canInstall(): Boolean = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Opens Android's "Install unknown apps" page for this app. */
    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** After the person comes back from the permission page, carry on where they left off. */
    suspend fun resumeAfterPermission() {
        val s = state.value
        if (s is UpdateState.NeedsPermission && canInstall()) downloadAndInstall(s.manifest)
    }

    fun dismiss(m: UpdateManifest) {
        store.dismissedUpdateCode = m.versionCode
        _state.value = UpdateState.Idle
    }

    /** True when the in-app prompt should show (not dismissed for this version, or required). */
    fun shouldPrompt(s: UpdateState): Boolean = when (s) {
        is UpdateState.Available -> s.required || store.dismissedUpdateCode < s.manifest.versionCode
        is UpdateState.Downloading, is UpdateState.NeedsPermission, is UpdateState.Installing -> true
        is UpdateState.Failed -> s.manifest != null
        else -> false
    }

    /** Re-show the prompt (e.g. from the update notification) even if it was dismissed. */
    fun undismiss() { store.dismissedUpdateCode = 0 }

    private fun cleanUp() { updatesDir.listFiles()?.forEach { it.delete() } }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val buf = ByteArray(64 * 1024); while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
