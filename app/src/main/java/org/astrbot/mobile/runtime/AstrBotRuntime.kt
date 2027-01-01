package org.astrbot.mobile.runtime

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Supervises the app-private AstrBot userspace entrypoint.
 *
 * The Debian/PRoot payload is installed by the release bundle under `files/astrbot`.
 * Keeping process creation here makes the Android service independent from the UI
 * and lets CI/device packaging replace the payload without changing protocol code.
 */
class AstrBotRuntime(context: Context, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val root = File(appContext.filesDir, "astrbot")
    private var supervisorJob: Job? = null
    @Volatile
    private var process: Process? = null

    /**
     * Copying the bundled assets and unpacking the rootfs archive can be hundreds of megabytes
     * of I/O, so the installation runs on a background dispatcher instead of the caller's thread
     * (the service constructs this class on the main thread).
     */
    private val installJob: Deferred<Boolean> = scope.async(Dispatchers.IO) {
        installBundledAssets()
        val installed = RootfsArchiveInstaller.installIfPresent(appContext.assets, root)
        ensureAstrBotConfig()
        installed
    }

    suspend fun start(): Boolean {
        if (supervisorJob?.isActive == true) return true
        if (!installJob.await()) return false
        val entrypoint = File(root, "bin/astrbot-entrypoint")
        val proot = File(appContext.applicationInfo.nativeLibraryDir, "libproot.so")
        val prootLoader = File(appContext.applicationInfo.nativeLibraryDir, "libproot-loader.so")
        val rootfs = File(root, "rootfs")
        if (!entrypoint.isFile || !proot.isFile || !prootLoader.isFile || !File(rootfs, "bin/sh").isFile) {
            return false
        }
        supervisorJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val launched = runCatching {
                    val tempDir = File(root, "tmp").apply { mkdirs() }
                    val command = listOf(
                        proot.absolutePath,
                        "--link2symlink",
                        "-0",
                        "-r",
                        rootfs.absolutePath,
                        "-b",
                        "/dev",
                        "-b",
                        "/proc",
                        "-b",
                        "/sys",
                        "-b",
                        "${root.absolutePath}:/astrneko",
                        "-w",
                        "/astrneko",
                        "/bin/sh",
                        "/astrneko/bin/astrbot-entrypoint",
                    )
                    ProcessBuilder(command)
                        .directory(root)
                        .redirectErrorStream(true)
                        .apply {
                            environment()["ASTRBOT_ROOT"] = "/astrneko"
                            environment()["HOME"] = "/astrneko"
                            environment()["TMPDIR"] = "/astrneko/tmp"
                            environment()["PROOT_LOADER"] = prootLoader.absolutePath
                            environment()["PROOT_TMP_DIR"] = tempDir.absolutePath
                            val loader32 = File(appContext.applicationInfo.nativeLibraryDir, "libproot-loader32.so")
                            if (loader32.isFile) environment()["PROOT_LOADER_32"] = loader32.absolutePath
                        }
                        .start()
                }.getOrNull() ?: break
                process = launched
                launched.inputStream.bufferedReader().useLines { lines -> lines.forEach { } }
                process = null
                if (!isActive) break
                delay(RESTART_DELAY_MS)
            }
        }
        return true
    }

    fun stop() {
        supervisorJob?.cancel()
        supervisorJob = null
        process?.destroy()
        process = null
    }

    fun isInstalled(): Boolean {
        val nativeDir = appContext.applicationInfo.nativeLibraryDir
        return File(root, "bin/astrbot-entrypoint").isFile &&
            File(root, "rootfs/bin/sh").isFile &&
            File(nativeDir, "libproot.so").isFile &&
            File(nativeDir, "libproot-loader.so").isFile
    }

    private fun installBundledAssets() {
        // Older builds copied this large archive into app-private storage before the
        // installer streamed it directly from AssetManager. The cleanup runs before the
        // asset listing check so stale duplicates are removed even when the bundled tree
        // is missing or the listing fails.
        ROOTFS_ARCHIVE_ASSET_NAMES.forEach { name ->
            val stale = File(root, name)
            if (stale.isFile && !stale.delete()) {
                Log.w(TAG, "Unable to delete stale rootfs archive ${stale.absolutePath}")
            }
        }
        val entries = appContext.assets.list(BUNDLED_ASSET_ROOT).orEmpty()
        if (entries.isEmpty()) return
        copyAssetTree(appContext.assets, BUNDLED_ASSET_ROOT, root)
    }

    /** Seed the local AstrBot profile with its private reverse-WS QQ adapter. */
    private fun ensureAstrBotConfig() {
        val configFile = File(root, "data/cmd_config.json")
        val isFirstConfig = !configFile.isFile
        configFile.parentFile?.mkdirs()
        val config = if (configFile.isFile) {
            runCatching { JSONObject(configFile.readText()) }.getOrElse { JSONObject() }
        } else {
            JSONObject()
        }

        val platforms = config.optJSONArray("platform") ?: JSONArray()
        val hasLocalAdapter = (0 until platforms.length()).any { index ->
            platforms.optJSONObject(index)?.optString("id") == LOCAL_PLATFORM_ID
        }
        if (!hasLocalAdapter) {
            platforms.put(
                JSONObject()
                    .put("id", LOCAL_PLATFORM_ID)
                    .put("type", "aiocqhttp")
                    .put("enable", true)
                    .put("ws_reverse_host", "127.0.0.1")
                    .put("ws_reverse_port", ASTRBOT_ONEBOT_PORT)
                    .put("ws_reverse_token", ""),
            )
        }
        config.put("platform", platforms)

        if (isFirstConfig) {
            config.put("config_version", 6)
            config.put(
                "dashboard",
                JSONObject()
                    .put("enable", true)
                    .put("host", "127.0.0.1")
                    .put("port", 6185)
                    // Empty password fields make the bundled AstrBot generate a
                    // random per-install credential and publish it through
                    // DashboardBootstrapCredential for the first sign-in.
                    .put("password", "")
                    .put("pbkdf2_password", ""),
            )
        }
        configFile.writeText(config.toString(2))
    }

    private fun copyAssetTree(assets: AssetManager, assetPath: String, destination: File) {
        destination.mkdirs()
        for (name in assets.list(assetPath).orEmpty()) {
            if (assetPath == BUNDLED_ASSET_ROOT && name in ROOTFS_ARCHIVE_ASSET_NAMES) continue
            val childAsset = "$assetPath/$name"
            val childFile = File(destination, name)
            val children = assets.list(childAsset).orEmpty()
            if (children.isNotEmpty()) {
                copyAssetTree(assets, childAsset, childFile)
            } else if (!childFile.exists()) {
                assets.open(childAsset).use { input ->
                    childFile.outputStream().use { output -> input.copyTo(output) }
                }
                if (name.endsWith("entrypoint") || name.endsWith(".sh")) childFile.setExecutable(true)
            }
        }
    }

    private companion object {
        const val TAG = "AstrBotRuntime"
        const val BUNDLED_ASSET_ROOT = "astrbot"
        const val RESTART_DELAY_MS = 2_000L
        const val LOCAL_PLATFORM_ID = "astrneko-local-qq"
        const val ASTRBOT_ONEBOT_PORT = 6198
        val ROOTFS_ARCHIVE_ASSET_NAMES = setOf("rootfs-arm64.tar", "rootfs-arm64.tar.gz")
    }
}
