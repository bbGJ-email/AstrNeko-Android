package org.astrbot.mobile.runtime

import android.content.res.AssetManager
import android.util.Log
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.GZIPInputStream

/** Installs the release-managed ARM64 Linux userspace into app-private storage. */
internal object RootfsArchiveInstaller {
    private const val TAG = "AstrBotRootfs"
    private const val BLOCK_SIZE = 512
    private const val END_OF_ARCHIVE_BLOCKS = 2
    private const val BASE_256_FLAG = 0x80
    private const val MAX_EXTENDED_HEADER_SIZE = 1_048_576L
    private const val ARCHIVE_GZIP_NAME = "rootfs-arm64.tar.gz"
    private const val ARCHIVE_TAR_NAME = "rootfs-arm64.tar"
    private val WINDOWS_ABSOLUTE_PATH = Regex("^[A-Za-z]:")

    fun installIfPresent(assets: AssetManager, destination: File): Boolean {
        if (File(destination, "rootfs/bin/sh").isFile) return true
        val archiveName = assets.list("astrbot").orEmpty().firstOrNull {
            it == ARCHIVE_GZIP_NAME || it == ARCHIVE_TAR_NAME
        } ?: return false

        val staging = File(destination, ".rootfs-install-${System.nanoTime()}")
        staging.mkdirs()
        return try {
            assets.open("astrbot/$archiveName").use { extractTarArchive(it, File(staging, "rootfs")) }
            val installed = File(staging, "rootfs")
            check(File(installed, "bin/sh").isFile) { "AstrBot rootfs is missing bin/sh" }
            val target = File(destination, "rootfs")
            if (target.exists()) target.deleteRecursively()
            check(installed.renameTo(target)) { "Unable to move extracted AstrBot rootfs into place" }
            true
        } catch (error: Exception) {
            Log.w(TAG, "Unable to install the bundled AstrBot rootfs", error)
            staging.deleteRecursively()
            false
        }
    }

    internal fun extractTarArchive(input: InputStream, destination: File) {
        destination.mkdirs()
        val buffered = BufferedInputStream(input)
        buffered.mark(2)
        val firstByte = buffered.read()
        val secondByte = buffered.read()
        buffered.reset()
        val archive = if (firstByte == 0x1f && secondByte == 0x8b) {
            GZIPInputStream(buffered)
        } else {
            buffered
        }
        archive.use { tar ->
            val header = ByteArray(BLOCK_SIZE)
            var trailingZeroBlocks = 0
            var pendingLongName: String? = null
            var pendingLongLink: String? = null
            val localPax = linkedMapOf<String, String>()
            val globalPax = linkedMapOf<String, String>()
            while (true) {
                if (!readHeader(tar, header)) {
                    Log.w(TAG, "tar archive ended without a complete end-of-archive marker")
                    return
                }
                if (header.all { it == 0.toByte() }) {
                    // The end-of-archive marker is two consecutive zero blocks.
                    trailingZeroBlocks++
                    if (trailingZeroBlocks == END_OF_ARCHIVE_BLOCKS) return
                    continue
                }
                trailingZeroBlocks = 0
                val size = tarOctal(header, 124, 12)
                require(size >= 0) { "tar entry has a negative size" }
                val type = header[156].toInt().toChar().let { if (it == '\u0000') '0' else it }
                // GNU tar 对超长路径/链接使用扩展头：'L'/'K' 为长名/长链接，'x'/'g' 为 pax 属性。
                if (type == 'L' || type == 'K') {
                    val value = readExtendedBytes(tar, size).toString(Charsets.UTF_8)
                        .trimEnd('\u0000', '\n')
                    if (type == 'L') pendingLongName = value else pendingLongLink = value
                    skipExactly(tar, (BLOCK_SIZE - (size % BLOCK_SIZE)) % BLOCK_SIZE)
                    continue
                }
                if (type == 'x' || type == 'g') {
                    val attributes = parsePaxHeaders(readExtendedBytes(tar, size))
                    if (type == 'g') globalPax.putAll(attributes) else localPax.putAll(attributes)
                    skipExactly(tar, (BLOCK_SIZE - (size % BLOCK_SIZE)) % BLOCK_SIZE)
                    continue
                }
                val name = localPax.remove("path") ?: pendingLongName ?: globalPax["path"] ?: tarName(header)
                require(name.isNotBlank()) { "tar entry has no name" }
                val link = localPax.remove("linkpath") ?: pendingLongLink ?: globalPax["linkpath"]
                    ?: tarString(header, 157, 100)
                pendingLongName = null
                pendingLongLink = null
                localPax.clear()
                val output = safeEntry(destination, name)
                when (type) {
                    '0' -> {
                        output.parentFile?.mkdirs()
                        FileOutputStream(output).use { copyExactly(tar, it, size) }
                        if (name.startsWith("bin/") || name.contains("/bin/")) output.setExecutable(true)
                    }
                    '5' -> output.mkdirs()
                    '2' -> createRelativeSymlink(destination, output, link)
                    '1' -> {
                        val source = safeEntry(destination, link)
                        output.parentFile?.mkdirs()
                        Files.createLink(output.toPath(), source.toPath())
                    }
                    else -> skipExactly(tar, size)
                }
                skipExactly(tar, (BLOCK_SIZE - (size % BLOCK_SIZE)) % BLOCK_SIZE)
            }
        }
    }

    private fun createRelativeSymlink(root: File, output: File, link: String) {
        require(link.isNotBlank()) { "tar symlink has no target" }
        val parent = requireNotNull(output.parentFile) { "tar symlink has no parent" }
        // 绝对链接保留「根内」语义：/usr/bin 指向 <rootfs>/usr/bin，而不是宿主机路径。
        val target = if (link.startsWith('/')) {
            entryInsideRoot(root, link.trimStart('/'), link).toPath()
        } else {
            parent.toPath().resolve(link).normalize()
        }
        check(target.toFile().canonicalFile.pathWithin(root)) { "symlink escapes rootfs: $link" }
        output.parentFile?.mkdirs()
        if (Files.exists(output.toPath()) || Files.isSymbolicLink(output.toPath())) Files.delete(output.toPath())
        Files.createSymbolicLink(output.toPath(), parent.toPath().relativize(target))
    }

    /** 校验 tar 成员名：拒绝绝对路径、盘符与 .. 段，避免条目被写到 rootfs 之外。 */
    private fun safeEntry(root: File, rawName: String): File {
        val normalized = rawName.replace('\\', '/')
        require(normalized.isNotBlank()) { "empty tar path" }
        require(!normalized.startsWith('/')) { "tar entry uses an absolute path: $rawName" }
        require(!WINDOWS_ABSOLUTE_PATH.containsMatchIn(normalized)) {
            "tar entry uses an absolute path: $rawName"
        }
        require(normalized.split('/').none { it == ".." }) { "tar entry escapes rootfs: $rawName" }
        // `tar -C dir .` 会产出 "./" 这类指向归档根的目录条目，直接映射回 rootfs 根目录。
        val segments = normalized.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.isEmpty()) return root.canonicalFile
        return entryInsideRoot(root, segments.joinToString("/"), rawName)
    }

    private fun readExtendedBytes(input: InputStream, size: Long): ByteArray {
        require(size in 0..MAX_EXTENDED_HEADER_SIZE) { "tar extension header is too large: $size" }
        val bytes = ByteArray(size.toInt())
        var offset = 0
        while (offset < bytes.size) {
            val read = input.read(bytes, offset, bytes.size - offset)
            check(read > 0) { "truncated tar extension header" }
            offset += read
        }
        return bytes
    }

    /** 解析 pax 属性记录：每条为 "<长度> <key>=<value>\n"，长度包含自身。 */
    private fun parsePaxHeaders(bytes: ByteArray): Map<String, String> {
        val result = linkedMapOf<String, String>()
        var position = 0
        while (position < bytes.size) {
            var separator = position
            while (separator < bytes.size && bytes[separator] != ' '.code.toByte()) separator++
            check(separator < bytes.size) { "malformed pax record length" }
            val recordLength = bytes.copyOfRange(position, separator)
                .toString(Charsets.UTF_8)
                .toIntOrNull() ?: error("malformed pax record length")
            val end = position + recordLength
            check(recordLength > separator - position + 1 && end <= bytes.size) { "truncated pax record" }
            val recordEnd = if (bytes[end - 1] == '\n'.code.toByte()) end - 1 else end
            var equals = separator + 1
            while (equals < recordEnd && bytes[equals] != '='.code.toByte()) equals++
            if (equals < recordEnd) {
                val key = bytes.copyOfRange(separator + 1, equals).toString(Charsets.UTF_8)
                val value = bytes.copyOfRange(equals + 1, recordEnd).toString(Charsets.UTF_8)
                result[key] = value
            }
            position = end
        }
        return result
    }

    private fun entryInsideRoot(root: File, relativePath: String, rawName: String): File {
        val candidate = File(root, relativePath).canonicalFile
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

    private fun tarOctal(bytes: ByteArray, offset: Int, length: Int): Long {
        val first = bytes[offset].toInt() and 0xFF
        if (first and BASE_256_FLAG != 0) {
            // GNU base-256 encoding: high bit marks the encoding, the rest is big-endian.
            var value = (first and 0x7F).toLong()
            for (index in offset + 1 until offset + length) {
                value = (value shl 8) or (bytes[index].toLong() and 0xFFL)
            }
            return value
        }
        return tarString(bytes, offset, length).trim().ifBlank { "0" }.trimStart('0').ifBlank { "0" }.toLong(8)
    }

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

    private fun copyExactly(input: InputStream, output: OutputStream, size: Long) {
        var remaining = size
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            check(read > 0) { "truncated tar entry" }
            output.write(buffer, 0, read)
            remaining -= read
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
