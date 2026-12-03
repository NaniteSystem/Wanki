package app.wanki.input

import kotlin.test.Test
import kotlin.test.assertEquals

class EraserCodecTest {
    @Test fun roundTripsEveryCombination() {
        for (m in EraserMode.entries) for (s in EraserSize.entries) for (t in EraserTarget.entries) for (back in listOf(false, true)) {
            val e = EraserSettings(m, s, t, back)
            assertEquals(e, EraserSettings.decode(e.encode()))
        }
    }

    @Test fun defaultIsPartialMedium() {
        assertEquals("PARTIAL:M", EraserSettings().encode())
    }

    @Test fun unknownTextGivesTheDefault() {
        val d = EraserSettings()
        for (bad in listOf(null, "", "WHOLE", "BOGUS:M", "WHOLE:XL", "WHOLE:M:1", "partial:m", "WHOLE:M:NOTHING:0", "WHOLE:M:INK:0:1")) assertEquals(d, EraserSettings.decode(bad), "for $bad")
    }

    @Test fun sizesAreEightSixteenThirtyTwoDp() {
        assertEquals(listOf(8f, 16f, 32f), EraserSize.entries.map { it.radiusDp })
    }
}
