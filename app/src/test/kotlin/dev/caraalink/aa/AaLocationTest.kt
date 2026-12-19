package dev.caraalink.aa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AaLocationTest {

    private fun locationOf(batch: ByteArray): List<AaProtobuf.Field> {
        val data = AaProtobuf.parse(batch).single { it.number == 1 } // SensorBatch.location_data
        return AaProtobuf.parse(data.bytes!!)
    }

    private fun List<AaProtobuf.Field>.value(number: Int) = firstOrNull { it.number == number }?.varint

    @Test
    fun aFixIsSentInAndroidAutosUnits() {
        val fields = locationOf(AaLocation.batch(1_700_000_000_000L, -7.7956, 110.3695, 5f, 120.5, 13.9f, 90f))
        assertEquals(1_700_000_000_000_000_000L, fields.value(1)) // nanoseconds
        assertEquals(-77_956_000, fields.value(2)!!.toInt())      // latitude, degrees x 1e7
        assertEquals(1_103_695_000, fields.value(3)!!.toInt())    // longitude, degrees x 1e7
        assertEquals(5_000L, fields.value(4))                     // accuracy, metres x 1e3
        assertEquals(12_050, fields.value(5)!!.toInt())           // altitude, metres x 1e2
        assertEquals(13_900, fields.value(6)!!.toInt())           // speed, m/s x 1e3
        assertEquals(90_000_000, fields.value(7)!!.toInt())       // bearing, degrees x 1e6
    }

    @Test
    fun whatTheFixLacksIsLeftOut() {
        val fields = locationOf(AaLocation.batch(1L, 1.0, 2.0, null, null, null, null))
        assertEquals(10_000_000, fields.value(2)!!.toInt())
        assertNull(fields.value(4))
        assertNull(fields.value(5))
        assertNull(fields.value(6))
        assertNull(fields.value(7))
    }
}
