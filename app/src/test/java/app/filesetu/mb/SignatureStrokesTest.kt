package app.filesetu.mb

import org.junit.Assert.assertEquals
import org.junit.Test

class SignatureStrokesTest {
    @Test
    fun strokesSurviveEncodeDecode() {
        val strokes = listOf(listOf(0.1f, 0.2f, 0.3f, 0.4f), listOf(0.5f, 0.5f))
        val back = SignaturePadView.decodeStrokes(SignaturePadView.encodeStrokes(strokes))
        assertEquals(2, back.size)
        assertEquals(0.3f, back[0][2], 1e-4f)
        assertEquals(0.5f, back[1][1], 1e-4f)
        assertEquals(0, SignaturePadView.decodeStrokes("").size)
    }
}
