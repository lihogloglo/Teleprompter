package dev.metzook.teleprompter.follow

/** The few text-layout queries the follow scroll target needs (pure, fakeable in tests). */
interface LineMetrics {
    val lineCount: Int
    fun lineForOffset(offset: Int): Int
    fun lineTop(line: Int): Float
    fun lineBottom(line: Int): Float
    fun lineStart(line: Int): Int
    fun lineEnd(line: Int): Int
}

/**
 * Where follow mode wants the eyeline, in text pixels (SPEC §3.2, §5.1).
 *
 * The target moves word by word inside the anchor's line, from that line's
 * top toward the top of the line holding the **next spoken token**, not
 * merely the next layout line. Between the two may sit text that is never
 * spoken: a heading, a rule, a long stage direction. Aiming at the next
 * layout line parked the eyeline on such a block; a big heading then filled
 * the screen below it, the next words were off screen, and the screen-bounded
 * matcher could never reach them (device report, v0.9.5: stuck on headings).
 * Gliding to the next spoken line scrolls the gap past while the reader
 * finishes the paragraph, so the words to read always come into view.
 */
object FollowTarget {

    /**
     * @param anchorCharEnd end offset (exclusive) of the anchor token.
     * @param nextSpokenCharStart start offset of the token after the anchor,
     *   or null at the end of the script.
     */
    fun targetPx(anchorCharEnd: Int, nextSpokenCharStart: Int?, layout: LineMetrics): Float {
        val offset = (anchorCharEnd - 1).coerceAtLeast(0)
        val line = layout.lineForOffset(offset)
        val lineTop = layout.lineTop(line)
        val nextLine = nextSpokenCharStart?.let { layout.lineForOffset(it) }
        val nextTop = when {
            nextLine != null && nextLine > line -> layout.lineTop(nextLine)
            line + 1 < layout.lineCount -> layout.lineTop(line + 1)
            else -> layout.lineBottom(line)
        }
        val start = layout.lineStart(line)
        val end = layout.lineEnd(line)
        val frac = if (end > start) ((offset - start).toFloat() / (end - start)).coerceIn(0f, 1f) else 0f
        return lineTop + frac * (nextTop - lineTop)
    }
}
