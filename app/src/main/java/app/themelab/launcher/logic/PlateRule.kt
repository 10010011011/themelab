package app.themelab.launcher.logic

/** Decides how an app's icon is drawn on a dark disc, from what its two layers look like. Pure. */
object PlateRule {
    /** [coverage] and [neutral] are fractions; [color] is the average of the opaque pixels. */
    data class Layer(val coverage: Float, val neutral: Float, val color: Int) {
        private val r get() = color shr 16 and 0xFF
        private val g get() = color shr 8 and 0xFF
        private val b get() = color and 0xFF
        val light get() = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        val chroma get() = maxOf(r, g, b) - minOf(r, g, b)
    }

    enum class Mode {
        /** Both layers as they are: the front layer is the whole picture, or draws nothing. */
        WHOLE,
        /** Only the front layer, in its own colours. */
        KEEP,
        /** The front layer in one colour, keeping its darker details darker. */
        SHADE,
        /** The front layer filled flat with one colour. */
        FLAT,
    }

    data class Pick(val mode: Mode, val color: Int = 0)

    fun measure(pixels: IntArray): Layer {
        var seen = 0
        var grey = 0
        var r = 0L
        var g = 0L
        var b = 0L
        for (p in pixels) {
            if (p ushr 24 < 128) continue
            seen++
            val x = p shr 16 and 0xFF
            val y = p shr 8 and 0xFF
            val z = p and 0xFF
            r += x
            g += y
            b += z
            if (maxOf(x, y, z) - minOf(x, y, z) < 40) grey++
        }
        if (seen == 0) return Layer(0f, 1f, 0xFF000000.toInt())
        val color = 0xFF000000.toInt() or ((r / seen).toInt() shl 16) or ((g / seen).toInt() shl 8) or (b / seen).toInt()
        return Layer(seen / pixels.size.toFloat(), grey / seen.toFloat(), color)
    }

    /** A colour too dark to read on the disc is mixed towards white. */
    private fun readable(layer: Layer): Int {
        if (layer.light >= 0.45f) return layer.color
        val f = (0.45f - layer.light) / (1f - layer.light)
        fun channel(shift: Int): Int {
            val x = layer.color shr shift and 0xFF
            return (x + (255 - x) * f).toInt() shl shift
        }
        return 0xFF000000.toInt() or channel(16) or channel(8) or channel(0)
    }

    fun pick(back: Layer, front: Layer, plain: Int): Pick = when {
        front.coverage > 0.78f || front.coverage < 0.01f -> Pick(Mode.WHOLE)
        front.neutral >= 0.85f -> Pick(
            if (front.light < 0.4f) Mode.FLAT else Mode.SHADE,
            if (back.coverage > 0.5f && back.chroma >= 60) readable(back) else plain,
        )
        front.light < 0.18f -> Pick(Mode.FLAT, plain)
        else -> Pick(Mode.KEEP)
    }
}
