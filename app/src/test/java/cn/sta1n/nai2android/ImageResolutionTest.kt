package cn.sta1n.nai2android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImageResolutionTest {
    @Test
    fun requested_size_parses_supported_formats() {
        assertEquals(2048 to 2048, parseRequestedSize("2048x2048"))
        assertEquals(1440 to 2560, parseRequestedSize(" 1440X2560 "))
        assertEquals(1024 to 1024, parseRequestedSize("1024×1024"))
        assertNull(parseRequestedSize("auto"))
        assertNull(parseRequestedSize(""))
        assertNull(parseRequestedSize("2048x"))
        assertNull(parseRequestedSize("0x512"))
    }

    @Test
    fun mismatch_only_reported_when_both_sides_are_known() {
        assertTrue(resolutionMatchesRequest("2048x2048", ImageResolution(2048, 2048)))
        assertFalse(resolutionMatchesRequest("2048x2048", ImageResolution(1024, 1024)))
        assertTrue(resolutionMatchesRequest("auto", ImageResolution(1024, 1024)))
        assertTrue(resolutionMatchesRequest("2048x2048", null))
    }

    @Test
    fun resolution_text_uses_multiplication_sign() {
        assertEquals("1024×1024", ImageResolution(1024, 1024).text)
        assertEquals("1440×2560", ImageResolution(1440, 2560).text)
    }

    @Test
    fun requested_size_text_is_normalized() {
        assertEquals("2048×2048", formatRequestedSize("2048x2048"))
        assertEquals("1024×1024", formatRequestedSize("1024×1024"))
        assertEquals("auto", formatRequestedSize("auto"))
    }
}
