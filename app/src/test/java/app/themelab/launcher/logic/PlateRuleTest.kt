package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class PlateRuleTest {
    private val plain = 0xFFECEFF4.toInt()
    private val green = 0xFF25D366.toInt()
    private fun layer(coverage: Float, neutral: Float, color: Int) = PlateRule.Layer(coverage, neutral, color)
    private val white = layer(0.3f, 1f, 0xFFFFFFFF.toInt())

    @Test fun aWhiteGlyphTakesTheColourItSatOn() {
        assertEquals(PlateRule.Pick(PlateRule.Mode.SHADE, green), PlateRule.pick(layer(1f, 0f, green), white, plain))
        assertEquals(PlateRule.Pick(PlateRule.Mode.SHADE, plain), PlateRule.pick(layer(1f, 1f, 0xFF000000.toInt()), white, plain))
    }

    @Test fun aColouredGlyphIsKeptAndADarkOneLifted() {
        val back = layer(1f, 1f, 0xFFFFFFFF.toInt())
        assertEquals(PlateRule.Mode.KEEP, PlateRule.pick(back, layer(0.3f, 0.1f, 0xFFFF7A00.toInt()), plain).mode)
        assertEquals(PlateRule.Pick(PlateRule.Mode.FLAT, plain), PlateRule.pick(back, layer(0.3f, 1f, 0xFF101010.toInt()), plain))
    }

    @Test fun aPictureThatFillsTheFrontIsDrawnWhole() {
        assertEquals(PlateRule.Mode.WHOLE, PlateRule.pick(white, layer(0.95f, 0.2f, green), plain).mode)
    }

    @Test fun pixelsAreMeasuredOnlyWhereTheyAreOpaque() {
        val m = PlateRule.measure(intArrayOf(0xFFFF0000.toInt(), 0xFFFF0000.toInt(), 0, 0x10FFFFFF))
        assertEquals(PlateRule.Layer(0.5f, 0f, 0xFFFF0000.toInt()), m)
    }
}
