package org.astrbot.mobile.runtime

import android.content.Context
import android.content.res.AssetManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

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

    init {
        installBundledAssets()
    }

    fun start(): Boolean {
        if (supervisorJob?.isActive == true) return true
        val entrypoint = File(root, "bin/astrbot-entrypoint")
        if (!entrypoint.isFile || !entrypoint.canExecute()) return false
        supervisorJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val launched = runCatching {
                    ProcessBuilder(entrypoint.absolutePath)
                        .directory(root)
                        .redirectErrorStream(true)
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

    fun isInstalled(): Boolean = File(root, "bin/astrbot-entrypoint").isFile

    private fun installBundledAssets() {
        val bundledRoot = "astrbot"
        val entries = appContext.assets.list(bundledRoot).orEmpty()
        if (entries.isEmpty()) return
        copyAssetTree(appContext.assets, bundledRoot, root)
    }

    private fun copyAssetTree(assets: AssetManager, assetPath: String, destination: File) {
        destination.mkdirs()
        for (name in assets.list(assetPath).orEmpty()) {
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
        const val RESTART_DELAY_MS = 2_000L
    }
}
