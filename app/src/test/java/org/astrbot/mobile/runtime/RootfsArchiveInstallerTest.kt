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

    private fun tarArchive(): ByteArray = ByteArrayOutputStream().also { output ->
        val header = ByteArray(512)
        "bin/sh".toByteArray().copyInto(header)
        (java.lang.Long.toOctalString(payload.size.toLong()).padStart(11, '0') + "\u0000")
            .toByteArray()
            .copyInto(header, destinationOffset = 124)
        header[156] = '0'.code.toByte()
        output.write(header)
        output.write(payload)
        output.write(ByteArray((512 - payload.size % 512) % 512))
        output.write(ByteArray(1024))
    }.toByteArray()
}
