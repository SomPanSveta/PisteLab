package app.pistelab.android.domain.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BleHeartRateParserTest {

    @Test
    fun `parses 8-bit heart rate measurement with sensor contact detected`() {
        // Flags: 0x06 -> bit0=0 (UINT8), bits1..2=11 (contact supported & detected)
        val payload = byteArrayOf(0x06.toByte(), 148.toByte())
        val parsed = BleHeartRateParser.parseMeasurement(payload)

        assertNotNull(parsed)
        assertEquals(148, parsed!!.bpm)
        assertTrue(parsed.sensorContactSupported)
        assertTrue(parsed.sensorContactDetected)
    }

    @Test
    fun `parses 16-bit little-endian heart rate measurement`() {
        // Flags: 0x01 -> bit0=1 (UINT16 LE); 185 = 0x00B9
        val payload = byteArrayOf(0x01.toByte(), 0xB9.toByte(), 0x00.toByte())
        val parsed = BleHeartRateParser.parseMeasurement(payload)

        assertNotNull(parsed)
        assertEquals(185, parsed!!.bpm)
        assertFalse(parsed.sensorContactSupported)
    }

    @Test
    fun `rejects truncated payloads and physiologically implausible BPM values`() {
        assertNull(BleHeartRateParser.parseBpmOrNull(byteArrayOf()))
        assertNull(BleHeartRateParser.parseBpmOrNull(byteArrayOf(0x00)))
        // 16-bit flag set but only 2 bytes supplied
        assertNull(BleHeartRateParser.parseBpmOrNull(byteArrayOf(0x01, 0x64)))
        // Too low (0 bpm and 18 bpm)
        assertNull(BleHeartRateParser.parseBpmOrNull(byteArrayOf(0x00, 0x00)))
        assertNull(BleHeartRateParser.parseBpmOrNull(byteArrayOf(0x00, 18)))
        // Too high (255 bpm)
        assertNull(BleHeartRateParser.parseBpmOrNull(byteArrayOf(0x00, 0xFF.toByte())))
    }
}
