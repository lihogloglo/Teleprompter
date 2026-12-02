package dev.metzook.teleprompter.follow

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The follow scroll target must cross unspoken blocks (headings, rules,
 * stage directions) while the reader finishes the paragraph before them,
 * so the next words to read are always brought under the eyeline.
 */
class FollowTargetTest {

    /** Fixed-height lines over explicit [start, end) char ranges. */
    private class FakeLines(private val ranges: List<IntRange>, private val heights: List<Float>) :
        LineMetrics {
        private val tops = heights.runningFold(0f) { acc, h -> acc + h }
        override val lineCount get() = ranges.size
        override fun lineForOffset(offset: Int) =
            ranges.indexOfFirst { offset <= it.last }.let { if (it < 0) ranges.size - 1 else it }
        override fun lineTop(line: Int) = tops[line]
        override fun lineBottom(line: Int) = tops[line + 1]
        override fun lineStart(line: Int) = ranges[line].first
        override fun lineEnd(line: Int) = ranges[line].last + 1
    }

    // Line 0: last line of paragraph 1 (chars 0..19), lines 1-3: a heading
    // tall enough to fill the screen (chars 20..59), line 4: paragraph 2.
    private val layout = FakeLines(
        ranges = listOf(0..19, 20..33, 34..47, 48..59, 60..79),
        heights = listOf(50f, 400f, 400f, 400f, 50f),
    )

    @Test
    fun `finishing the line before a heading glides to the next spoken line`() {
        // Anchor = last word of paragraph 1, next spoken token starts line 4.
        val target = FollowTarget.targetPx(anchorCharEnd = 20, nextSpokenCharStart = 60, layout = layout)
        assertEquals(layout.lineTop(4) * 0.95f, target, 1f)
    }

    @Test
    fun `the heading is fully past once the paragraph's last word is read`() {
        val start = FollowTarget.targetPx(anchorCharEnd = 1, nextSpokenCharStart = 2, layout = layout)
        val end = FollowTarget.targetPx(anchorCharEnd = 20, nextSpokenCharStart = 60, layout = layout)
        assertEquals(0f, start, 0.01f)
        // Beyond the whole heading (lines 1-3 end at 1250 px).
        assert(end > layout.lineBottom(3) - 100f) { "target $end stopped inside the heading" }
    }

    @Test
    fun `ordinary reading still moves to the next layout line`() {
        val plain = FakeLines(listOf(0..19, 20..39), listOf(50f, 50f))
        val mid = FollowTarget.targetPx(anchorCharEnd = 11, nextSpokenCharStart = 12, layout = plain)
        assertEquals(25f, mid, 0.01f)
        val wrap = FollowTarget.targetPx(anchorCharEnd = 20, nextSpokenCharStart = 20, layout = plain)
        assertEquals(47.5f, wrap, 0.01f)
    }

    @Test
    fun `end of script settles on the last line`() {
        val t = FollowTarget.targetPx(anchorCharEnd = 80, nextSpokenCharStart = null, layout = layout)
        assertEquals(layout.lineTop(4) + 0.95f * 50f, t, 0.01f)
    }
}
