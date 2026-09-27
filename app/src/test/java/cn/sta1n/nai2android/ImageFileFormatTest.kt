package cn.sta1n.nai2android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class ImageFileFormatTest {
    private fun tempFile(bytes: ByteArray): File =
        File.createTempFile("image-format", ".png").apply { writeBytes(bytes) }

    @Test
    fun format_is_detected_from_content_not_extension() {
        // 历史文件一律以 .png 命名，这里刻意用 .png 文件名承载 jpeg / webp 内容
        val png = tempFile(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val jpeg = tempFile(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10))
        val webp = tempFile("RIFF".toByteArray() + byteArrayOf(0x20, 0x00, 0x00, 0x00) + "WEBP".toByteArray())

        try {
            assertEquals(ImageFileFormat.PNG, detectImageFormat(png.absolutePath))
            assertEquals(ImageFileFormat.JPEG, detectImageFormat(jpeg.absolutePath))
            assertEquals(ImageFileFormat.WEBP, detectImageFormat(webp.absolutePath))
        } finally {
            listOf(png, jpeg, webp).forEach { it.delete() }
        }
    }

    @Test
    fun unknown_content_or_missing_file_falls_back_to_png() {
        val unknown = tempFile(byteArrayOf(1, 2, 3, 4))
        try {
            assertEquals(ImageFileFormat.PNG, detectImageFormat(unknown.absolutePath))
            assertEquals(ImageFileFormat.PNG, detectImageFormat(File("no-such-file.png").absolutePath))
        } finally {
            unknown.delete()
        }
    }

    @Test
    fun webp_requires_the_full_riff_header() {
        val truncated = tempFile("RIFF".toByteArray() + byteArrayOf(0x20, 0x00))
        try {
            assertEquals(ImageFileFormat.PNG, detectImageFormat(truncated.absolutePath))
        } finally {
            truncated.delete()
        }
    }

    @Test
    fun export_metadata_matches_the_detected_format() {
        assertEquals("png", ImageFileFormat.PNG.extension)
        assertEquals("image/png", ImageFileFormat.PNG.mimeType)
        assertEquals("jpg", ImageFileFormat.JPEG.extension)
        assertEquals("image/jpeg", ImageFileFormat.JPEG.mimeType)
        assertEquals("webp", ImageFileFormat.WEBP.extension)
        assertEquals("image/webp", ImageFileFormat.WEBP.mimeType)
    }
}
