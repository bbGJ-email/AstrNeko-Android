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
    fun extractsGnuLongNameExtension() {
        val destination = Files.createTempDirectory("astrbot-rootfs-gnu-long-name-test").toFile()
        try {
            val longPath = "usr/lib/python3.12/site-packages/${"astrbot".repeat(18)}/module.py"
            val archive = ByteArrayOutputStream().also { output ->
                writeEntry(output, tarHeader(".", 0, '5'), ByteArray(0))
                val longName = (longPath + '\u0000').toByteArray()
                writeEntry(output, tarHeader("././@LongLink", longName.size, 'L'), longName)
                writeEntry(output, tarHeader("././@LongLink", payload.size, '0'), payload)
                output.write(ByteArray(1024))
            }.toByteArray()

            RootfsArchiveInstaller.extractTarArchive(ByteArrayInputStream(archive), destination)

            assertArrayEquals(payload, destination.resolve(longPath).readBytes())
        } finally {
            destination.deleteRecursively()
        }
    }

    @Test
    fun extractsPaxLongPathExtension() {
        val destination = Files.createTempDirectory("astrbot-rootfs-pax-long-name-test").toFile()
        try {
            val longPath = "usr/lib/python3.12/site-packages/${"astrbot".repeat(18)}/module.py"
            val paxHeader = paxRecord("path", longPath)
            val archive = ByteArrayOutputStream().also { output ->
                writeEntry(output, tarHeader(".", 0, '5'), ByteArray(0))
                writeEntry(output, tarHeader("PaxHeaders/module.py", paxHeader.size, 'x'), paxHeader)
                writeEntry(output, tarHeader("module.py", payload.size, '0'), payload)
                output.write(ByteArray(1024))
            }.toByteArray()

            RootfsArchiveInstaller.extractTarArchive(ByteArrayInputStream(archive), destination)

            assertArrayEquals(payload, destination.resolve(longPath).readBytes())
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

    @Test
    fun rejectsPaxEntriesThatEscapeTheRootfs() {
        val paxHeader = paxRecord("path", "../escape.sh")
        val archive = ByteArrayOutputStream().also { output ->
            writeEntry(output, tarHeader(".", 0, '5'), ByteArray(0))
            writeEntry(output, tarHeader("PaxHeaders/escape.sh", paxHeader.size, 'x'), paxHeader)
            writeEntry(output, tarHeader("escape.sh", payload.size, '0'), payload)
            output.write(ByteArray(1024))
        }.toByteArray()
        assertRejected("astrbot-rootfs-pax-dotdot-test", archive)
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
        writeEntry(output, tarHeader(".", 0, '5'), ByteArray(0))
        writeEntry(output, tarHeader(name, content.size, typeFlag), content)
        output.write(ByteArray(1024))
    }.toByteArray()

    private fun tarHeader(name: String, size: Int, type: Char): ByteArray = ByteArray(512).also { header ->
        name.toByteArray().copyInto(header)
        (java.lang.Long.toOctalString(size.toLong()).padStart(11, '0') + "\u0000")
            .toByteArray()
            .copyInto(header, destinationOffset = 124)
        header[156] = type.code.toByte()
        // 标准 tar 头校验和：计算时把 chksum 字段视为 8 个空格，求和后写成 6 位八进制 + NUL + 空格。
        java.util.Arrays.fill(header, 148, 156, ' '.code.toByte())
        val checksum = header.sumOf { it.toInt() and 0xFF }
        (java.lang.Long.toOctalString(checksum.toLong()).padStart(6, '0') + "\u0000 ")
            .toByteArray()
            .copyInto(header, destinationOffset = 148)
    }

    private fun writeEntry(output: ByteArrayOutputStream, header: ByteArray, data: ByteArray) {
        output.write(header)
        output.write(data)
        output.write(ByteArray((512 - data.size % 512) % 512))
    }

    private fun paxRecord(key: String, value: String): ByteArray {
        val body = "$key=$value\n"
        var recordLength = body.toByteArray().size + 3
        while (true) {
            val record = "$recordLength $body"
            val actualLength = record.toByteArray().size
            if (actualLength == recordLength) return record.toByteArray()
            recordLength = actualLength
        }
    }
}
