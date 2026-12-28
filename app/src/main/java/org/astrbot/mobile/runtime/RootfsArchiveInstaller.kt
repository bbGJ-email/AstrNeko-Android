package org.astrbot.mobile.runtime

import android.content.res.AssetManager
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.GZIPInputStream

/** Installs the release-managed ARM64 Linux userspace into app-private storage. */
internal object RootfsArchiveInstaller {
    private const val BLOCK_SIZE = 512
    private const val ARCHIVE_NAME = "astrbot/rootfs-arm64.tar.gz"

    fun installIfPresent(assets: AssetManager, destination: File): Boolean {
        if (File(destination, "rootfs/bin/sh").isFile) return true
        if (!assets.list("astrbot").orEmpty().contains("rootfs-arm64.tar.gz")) return false

        val staging = File(destination, ".rootfs-install-${System.nanoTime()}")
        staging.mkdirs()
        return try {
            assets.open(ARCHIVE_NAME).use { extractTarGz(it, File(staging, "rootfs")) }
            val installed = File(staging, "rootfs")
            check(File(installed, "bin/sh").isFile) { "AstrBot rootfs is missing bin/sh" }
            val target = File(destination, "rootfs")
            if (target.exists()) target.deleteRecursively()
            check(installed.renameTo(target)) { "Unable to move extracted AstrBot rootfs into place" }
            true
        } catch (_: Throwable) {
            staging.deleteRecursively()
            false
        }
    }

    private fun extractTarGz(input: InputStream, destination: File) {
        destination.mkdirs()
        GZIPInputStream(BufferedInputStream(input)).use { gzip ->
            val header = ByteArray(BLOCK_SIZE)
            while (true) {
                if (!readHeader(gzip, header)) return
                if (header.all { it == 0.toByte() }) return
                val name = tarName(header)
                require(name.isNotBlank()) { "tar entry has no name" }
                val output = safeEntry(destination, name)
                val size = tarOctal(header, 124, 12)
                val type = header[156].toInt().toChar().let { if (it == '\u0000') '0' else it }
                when (type) {
                    '0', '\u0007' -> {
                        output.parentFile?.mkdirs()
                        copyExactly(gzip, FileOutputStream(output), size)
                        if (name.startsWith("bin/") || name.contains("/bin/")) output.setExecutable(true)
                    }
                    '5' -> output.mkdirs()
                    '2' -> createRelativeSymlink(destination, output, tarString(header, 157, 100))
                    '1' -> {
                        val source = safeEntry(destination, tarString(header, 157, 100))
                        output.parentFile?.mkdirs()
                        Files.createLink(output.toPath(), source.toPath())
                    }
                    else -> skipExactly(gzip, size)
                }
                skipExactly(gzip, (BLOCK_SIZE - (size % BLOCK_SIZE)) % BLOCK_SIZE)
            }
        }
    }

    private fun createRelativeSymlink(root: File, output: File, link: String) {
        val parent = requireNotNull(output.parentFile) { "tar symlink has no parent" }
        val target = if (link.startsWith('/')) safeEntry(root, link).toPath()
        else parent.toPath().resolve(link).normalize()
        check(target.toFile().canonicalFile.pathWithin(root)) { "symlink escapes rootfs: $link" }
        output.parentFile?.mkdirs()
        if (Files.exists(output.toPath()) || Files.isSymbolicLink(output.toPath())) Files.delete(output.toPath())
        Files.createSymbolicLink(output.toPath(), parent.toPath().relativize(target))
    }

    private fun safeEntry(root: File, rawName: String): File {
        val normalized = rawName.replace('\\', '/').removePrefix("/")
        require(normalized.isNotBlank() && normalized != ".") { "empty tar path" }
        val candidate = File(root, normalized).canonicalFile
        check(candidate.pathWithin(root)) { "tar entry escapes rootfs: $rawName" }
        return candidate
    }

    private fun File.pathWithin(parent: File): Boolean {
        val root = parent.canonicalFile.path.trimEnd(File.separatorChar) + File.separator
        return canonicalFile.path.startsWith(root) || canonicalFile.path == parent.canonicalFile.path
    }

    private fun tarName(header: ByteArray): String {
        val name = tarString(header, 0, 100)
        val prefix = tarString(header, 345, 155)
        return if (prefix.isBlank()) name else "$prefix/$name"
    }

    private fun tarString(bytes: ByteArray, offset: Int, length: Int): String {
        var end = offset
        while (end < offset + length && bytes[end].toInt() != 0) end++
        return bytes.copyOfRange(offset, end).toString(Charsets.UTF_8)
    }

    private fun tarOctal(bytes: ByteArray, offset: Int, length: Int): Long =
        tarString(bytes, offset, length).trim().ifBlank { "0" }.trimStart('0').ifBlank { "0" }.toLong(8)

    private fun readHeader(input: InputStream, buffer: ByteArray): Boolean {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read < 0) {
                if (offset == 0) return false
                error("truncated tar header")
            }
            offset += read
        }
        return true
    }

    private fun copyExactly(input: InputStream, output: FileOutputStream, size: Long) {
        output.use {
            var remaining = size
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (remaining > 0) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                check(read > 0) { "truncated tar entry" }
                output.write(buffer, 0, read)
                remaining -= read
            }
        }
    }

    private fun skipExactly(input: InputStream, size: Long) {
        var remaining = size
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) remaining -= skipped
            else check(input.read() >= 0) { "truncated tar entry" }.also { remaining-- }
        }
    }
}
