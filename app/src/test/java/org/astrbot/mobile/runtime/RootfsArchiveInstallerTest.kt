package org.astrbot.mobile.runtime

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertArrayEquals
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

    private fun tarArchive(): ByteArray = ByteArrayOutputStream().also { output ->
        writeEntry(output, tarHeader(".", 0, '5'), ByteArray(0))
        writeEntry(output, tarHeader("bin/sh", payload.size, '0'), payload)
        output.write(ByteArray(1024))
    }.toByteArray()

    private fun tarHeader(name: String, size: Int, type: Char): ByteArray = ByteArray(512).also { header ->
        name.toByteArray().copyInto(header)
        (java.lang.Long.toOctalString(size.toLong()).padStart(11, '0') + "\u0000")
            .toByteArray()
            .copyInto(header, destinationOffset = 124)
        header[156] = type.code.toByte()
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
