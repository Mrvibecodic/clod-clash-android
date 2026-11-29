package com.github.kr328.clash.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

class GeoDataTest {
    private val marker = byteArrayOf(0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte()) + "MaxMind.com".toByteArray()

    private fun buffer(bytes: ByteArray) = ByteBuffer.wrap(bytes)

    private fun varint(value: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var rest = value

        while (rest and 0x7F.inv().toLong() != 0L) {
            out.write(((rest and 0x7F) or 0x80).toInt())
            rest = rest ushr 7
        }

        out.write(rest.toInt())

        return out.toByteArray()
    }

    private fun bytes(field: Int, payload: ByteArray) = varint((field.toLong() shl 3) or 2) + varint(payload.size.toLong()) + payload

    private fun number(field: Int, value: Long) = varint(field.toLong() shl 3) + varint(value)

    private fun site(code: String, vararg domains: String): ByteArray =
        bytes(1, code.toByteArray()) + domains.fold(ByteArray(0)) { all, domain -> all + bytes(2, number(1, 2) + bytes(2, domain.toByteArray())) }

    private fun list(vararg sites: ByteArray) = sites.fold(ByteArray(0)) { all, site -> all + bytes(1, site) }

    @Test
    fun `mmdb metadata is found anywhere in the file, as the core reader looks for it`() {
        assertTrue(GeoData.hasMaxMindMetadata(buffer(marker + ByteArray(10))))
        assertTrue(GeoData.hasMaxMindMetadata(buffer(ByteArray(10_000) + marker + ByteArray(8_000))))
        assertTrue(GeoData.hasMaxMindMetadata(buffer(ByteArray(10) + marker)))
    }

    @Test
    fun `a file without mmdb metadata is not a database`() {
        assertFalse(GeoData.hasMaxMindMetadata(buffer("<html>not found</html>".toByteArray())))
        assertFalse(GeoData.hasMaxMindMetadata(buffer(marker.copyOf(marker.size - 1))))
        assertFalse(GeoData.hasMaxMindMetadata(buffer(ByteArray(0))))
    }

    @Test
    fun `geosite with the cn list is accepted in any case`() {
        assertEquals(true, GeoData.geoSiteHas(buffer(list(site("RU", "example.com"), site("CN", "example.org"))), "cn"))
        assertEquals(true, GeoData.geoSiteHas(buffer(list(site("cn"))), "cn"))
    }

    @Test
    fun `geosite without the cn list is rejected`() {
        assertEquals(false, GeoData.geoSiteHas(buffer(list(site("RU", "example.com"), site("CATEGORY-ADS"))), "cn"))
        assertEquals(false, GeoData.geoSiteHas(buffer(ByteArray(0)), "cn"))
    }

    @Test
    fun `a cn code anywhere in an entry counts, as one of the core loaders takes the first and the other the last`() {
        val domainFirst = bytes(2, number(1, 2) + bytes(2, "example.com".toByteArray())) + bytes(1, "CN".toByteArray())

        assertEquals(true, GeoData.geoSiteHas(buffer(bytes(1, domainFirst)), "cn"))
        assertEquals(true, GeoData.geoSiteHas(buffer(bytes(1, bytes(1, "CN".toByteArray()) + bytes(1, "RU".toByteArray()))), "cn"))
        assertEquals(true, GeoData.geoSiteHas(buffer(bytes(1, bytes(1, "RU".toByteArray()) + bytes(1, "CN".toByteArray()))), "cn"))
    }

    @Test
    fun `unknown fields and wire types are skipped like the core does`() {
        val extras = number(7, 300) + varint((8L shl 3) or 1) + ByteArray(8) + varint((9L shl 3) or 5) + ByteArray(4) + bytes(10, "x".toByteArray())

        assertEquals(true, GeoData.geoSiteHas(buffer(extras + list(site("CN")) + number(1, 5)), "cn"))
    }

    @Test
    fun `a found cn list counts whatever follows it, as the memory saving loader stops there`() {
        val whole = list(site("CN", "example.com"))

        assertEquals(true, GeoData.geoSiteHas(buffer(whole + byteArrayOf(0x00)), "cn"))
        assertEquals(true, GeoData.geoSiteHas(buffer(whole + byteArrayOf(0x0E)), "cn"))
        assertEquals(true, GeoData.geoSiteHas(buffer(whole + list(site("RU")).copyOf(5)), "cn"))
    }

    @Test
    fun `broken markup before any cn list is rejected`() {
        val whole = list(site("CN", "example.com"))

        assertEquals(false, GeoData.geoSiteHas(buffer(whole.copyOf(whole.size - 1)), "cn"))
        assertEquals(false, GeoData.geoSiteHas(buffer(byteArrayOf(0x00) + whole), "cn"))
        assertEquals(false, GeoData.geoSiteHas(buffer(byteArrayOf(0x0E) + whole), "cn"))
        assertEquals(false, GeoData.geoSiteHas(buffer("<html>not found</html>".toByteArray()), "cn"))
    }

    @Test
    fun `an entry broken inside is skipped, the next entries still count`() {
        assertEquals(true, GeoData.geoSiteHas(buffer(bytes(1, bytes(1, "X".toByteArray()) + byteArrayOf(0xFF.toByte(), 0xFF.toByte())) + list(site("cn"))), "cn"))
        assertEquals(false, GeoData.geoSiteHas(buffer(bytes(1, bytes(1, "X".toByteArray()) + byteArrayOf(0xFF.toByte(), 0xFF.toByte()))), "cn"))
    }

    @Test
    fun `a length the core may read as a step back is left to the core`() {
        val hidden = bytes(1, bytes(1, "ru".toByteArray()) + bytes(3, bytes(1, bytes(1, "cn".toByteArray()))))

        assertNull(GeoData.geoSiteHas(buffer(hidden + varint((1L shl 3) or 2) + varint(-17L) + bytes(1, "xx".toByteArray())), "cn"))
    }

    @Test
    fun `groups are left to the core`() {
        assertNull(GeoData.geoSiteHas(buffer(varint((3L shl 3) or 3) + varint((3L shl 3) or 4)), "cn"))
        assertEquals(true, GeoData.geoSiteHas(buffer(list(site("CN")) + varint((3L shl 3) or 3)), "cn"))
    }
}
