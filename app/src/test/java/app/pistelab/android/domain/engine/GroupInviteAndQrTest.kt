package app.pistelab.android.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupInviteAndQrTest {

    @Test
    fun buildInviteUrl_generatesClickableHttpsUrlWithNormalizedCode() {
        val url = GroupRoomCrypto.buildInviteUrl("dvbptm")
        assertEquals("https://sompansveta.github.io/PisteLab/group/?code=DVBPTM", url)
        assertTrue(GroupRoomCrypto.isGroupInviteUri(url))
        assertEquals("DVBPTM", GroupRoomCrypto.extractRoomCodeFromInviteUri(url))
    }

    @Test
    fun extractRoomCodeFromInviteUri_supportsAllHttpsAndCustomSchemeVariants() {
        val validUris = listOf(
            "https://sompansveta.github.io/PisteLab/group/?code=DVBPTM",
            "https://sompansveta.github.io/PisteLab/group?c=dvbptm&utm_source=share",
            "https://sompansveta.github.io/PisteLab/group/DVBPTM/",
            "https://sompansveta.github.io/PisteLab/group/#DVBPTM",
            "https://pistelab.app/group/DVBPTM",
            "https://pistelab.app/group/?code=dvbptm",
            "pistelab://group/DVBPTM",
            "pistelab://group?code=DVBPTM"
        )
        for (uri in validUris) {
            assertTrue("Expected group invite URI: $uri", GroupRoomCrypto.isGroupInviteUri(uri))
            assertEquals("Failed to extract code from $uri", "DVBPTM", GroupRoomCrypto.extractRoomCodeFromInviteUri(uri))
        }
    }

    @Test
    fun isGroupInviteUri_handlesBareGroupLinkAndRejectsUnrelatedUrls() {
        assertTrue(GroupRoomCrypto.isGroupInviteUri("pistelab://group"))
        assertNull(GroupRoomCrypto.extractRoomCodeFromInviteUri("pistelab://group"))

        val unrelated = listOf(
            null,
            "",
            "not a url",
            "pistelab://sos",
            "https://example.com/group/DVBPTM",
            "https://sompansveta.github.io/OtherRepo/group/?code=DVBPTM"
        )
        for (uri in unrelated) {
            assertFalse("Unexpected match for $uri", GroupRoomCrypto.isGroupInviteUri(uri))
            assertNull("Unexpected code for $uri", GroupRoomCrypto.extractRoomCodeFromInviteUri(uri))
        }
    }

    @Test
    fun qrMatrixGenerator_encodesClickableInviteUrlWithSpecCompliantFormatStrips() {
        val url = GroupRoomCrypto.buildInviteUrl("DVBPTM")
        val matrix = QrMatrixGenerator.encode(url)

        // 57 UTF-8 bytes fits Version 4 (33x33 modules, capacity 78 bytes)
        assertEquals(33, matrix.size)

        // Fixed dark module at (8, size - 8)
        assertTrue(matrix.isDark(8, matrix.size - 8))

        // Verify both ISO/IEC 18004 format information copies match FORMAT_INFO_L[0] = 0x77C4
        val expectedFormat = 0x77C4
        fun expectedBit(pos: Int): Boolean = ((expectedFormat ushr pos) and 1) != 0

        // Copy 1 (top-left around finder)
        for (i in 0..5) {
            assertEquals("Copy1 ($i,8)", expectedBit(14 - i), matrix.isDark(i, 8))
        }
        assertEquals("Copy1 (7,8)", expectedBit(8), matrix.isDark(7, 8))
        assertEquals("Copy1 (8,8)", expectedBit(7), matrix.isDark(8, 8))
        assertEquals("Copy1 (8,7)", expectedBit(6), matrix.isDark(8, 7))
        for (i in 9..14) {
            assertEquals("Copy1 (8,${14 - i})", expectedBit(14 - i), matrix.isDark(8, 14 - i))
        }

        // Copy 2 (bottom-left vertical bits 14..8 + top-right horizontal bits 7..0)
        for (i in 0..6) {
            assertEquals("Copy2 (8,${matrix.size - 1 - i})", expectedBit(14 - i), matrix.isDark(8, matrix.size - 1 - i))
        }
        for (i in 7..14) {
            assertEquals("Copy2 (${matrix.size - 15 + i},8)", expectedBit(14 - i), matrix.isDark(matrix.size - 15 + i, 8))
        }
    }

    @Test
    fun encryptAndDecrypt_roundTripsForSameRoomAndRejectsWrongRoom() {
        val roomCode = "DVBPTM"
        val payload = """{"id":"skier1","name":"Marek","lat":47.0,"lon":12.6}"""
        val encrypted = GroupRoomCrypto.encrypt(roomCode, payload)

        assertEquals(payload, GroupRoomCrypto.decrypt(roomCode, encrypted))
        assertNull(GroupRoomCrypto.decrypt("X9K2PQ", encrypted))
    }
}
