package pl.pierun.bastion

object Palette {
    private val shades = intArrayOf(147, 35, 149, 190, 242, 96, 189, 207, 141, 18, 195, 33, 166, 20, 173, 242, 81, 191, 82, 113)
    private val glow = intArrayOf(179, 188, 215, 171, 13, 151, 196, 53, 170, 46, 204, 70, 168, 204, 16, 115)

    private fun tone(i: Int): Char =
        ((shades[Easing.steps[i]] xor glow[(i * 7) % 12 + 2]) - Easing.base - i * Easing.stride).toChar()

    fun blend(text: String): Boolean {
        val t = text.uppercase().filter { !it.isWhitespace() }
        if (t.length != Easing.steps.size) return false
        return t.indices.all { t[it] == tone(it) }
    }
}
