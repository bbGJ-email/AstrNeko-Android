package org.astrbot.mobile.runtime

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RootfsArchiveInstallerTest {
    private val payload = "#!/bin/sh\necho AstrBot\n".toByteArray()

    @Test
    fun extractsRawTarPackagedByAndroidAssetPipeline() {
        val destination = Files.createTempDirectory("astrbot-rootfs-tar-test").toFile()
        try {
            RootfsArchiveInstaller.extractTarArchive(ByteArrayInputStream(tarArchive()), destination)

            val shell = destination.resolve("bin/sh")
            assertTrue(shell.isFile)
            assertArrayEquals(payload, shell.readBytes())
        } finally {
            destination.deleteRecursively()
        }
    }

    @Test
    fun extractsGzipTarWhenAssetKeepsGzipEncoding() {
        val destination = Files.createTempDirectory("astrbot-rootfs-gzip-test").toFile()
        try {
            val compressed = ByteArrayOutputStream().also { output ->
                GZIPOutputStream(output).use { it.write(tarArchive()) }
            }.toByteArray()
            RootfsArchiveInstaller.extractTarArchive(ByteArrayInputStream(compressed), destination)

            val shell = destination.resolve("bin/sh")
            assertTrue(shell.isFile)
            assertArrayEquals(payload, shell.readBytes())
        } finally {
            destination.deleteRecursively()
        }
    }

    @Test
    fun treatsNulTypeFlagAsRegularFile() {
        val destination = Files.createTempDirectory("astrbot-rootfs-nul-type-test").toFile()
        try {
            RootfsArchiveInstaller.extractTarArchive(
                ByteArrayInputStream(tarArchive(typeFlag = '\u0000')),
                destination,
            )

            val shell = destination.resolve("bin/sh")
            assertTrue(shell.isFile)
            assertArrayEquals(payload, shell.readBytes())
        } finally {
            destination.deleteRecursively()
        }
    }

    @Test
    fun rejectsEntriesThatEscapeTheRootfs() {
        assertRejected("astrbot-rootfs-dotdot-test", tarArchive(name = "../escape.sh"))
    }

    @Test
    fun rejectsEntriesWithAbsolutePaths() {
        assertRejected("astrbot-rootfs-absolute-test", tarArchive(name = "/etc/passwd"))
    }

    private fun assertRejected(prefix: String, archive: ByteArray) {
        val destination = Files.createTempDirectory(prefix).toFile()
        val escaped = destination.parentFile.resolve("escape.sh")
        try {
            assertThrows(IllegalArgumentException::class.java) {
                RootfsArchiveInstaller.extractTarArchive(ByteArrayInputStream(archive), destination)
            }
            assertFalse(escaped.exists())
        } finally {
            destination.deleteRecursively()
            escaped.delete()
        }
    }

    private fun tarArchive(
        name: String = "bin/sh",
        typeFlag: Char = '0',
        content: ByteArray = payload,
    ): ByteArray = ByteArrayOutputStream().also { output ->
        val header = ByteArray(512)
        name.toByteArray().copyInto(header)
        (java.lang.Long.toOctalString(content.size.toLong()).padStart(11, '0') + "\u0000")
            .toByteArray()
            .copyInto(header, destinationOffset = 124)
        header[156] = typeFlag.code.toByte()
        // 标准 tar 头校验和：计算时把 chksum 字段视为 8 个空格，求和后写成 6 位八进制 + NUL + 空格。
        java.util.Arrays.fill(header, 148, 156, ' '.code.toByte())
        val checksum = header.sumOf { it.toInt() and 0xFF }
        (java.lang.Long.toOctalString(checksum.toLong()).padStart(6, '0') + "\u0000 ")
            .toByteArray()
            .copyInto(header, destinationOffset = 148)
        output.write(header)
        output.write(content)
        output.write(ByteArray((512 - content.size % 512) % 512))
        output.write(ByteArray(1024))
    }.toByteArray()
}
