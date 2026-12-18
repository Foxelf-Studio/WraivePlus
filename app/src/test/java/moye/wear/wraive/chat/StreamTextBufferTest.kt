package moye.wear.wraive.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamTextBufferTest {
    @Test
    fun batchesBurstsWithoutDroppingTheFinalPartialInterval() {
        val buffer = StreamTextBuffer(150)
        assertFalse(buffer.append("", 0))
        assertTrue(buffer.append("首", 1))
        repeat(149) { assertFalse(buffer.append("中", it + 2L)) }
        assertTrue(buffer.append("尾", 151))
        assertEquals("首" + "中".repeat(149) + "尾", buffer.snapshot())
        assertFalse(buffer.append("🙂", 152))
        assertTrue(buffer.snapshot().endsWith("尾🙂"))
    }
}
