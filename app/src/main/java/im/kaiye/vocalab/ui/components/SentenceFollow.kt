package im.kaiye.vocalab.ui.components

/** Pixel delta to reveal a sentence above the floating bar. Oversized rows start at the top. */
internal fun sentenceScrollDelta(
    top: Int,
    height: Int,
    viewport: Int,
    bottomInset: Int,
    margin: Int,
    scrolling: Boolean
): Int {
    val end = viewport - bottomInset - margin
    if (scrolling || height <= 0 || end <= margin) return 0
    return when {
        top < margin || height > end - margin -> top - margin
        top + height > end -> top + height - end
        else -> 0
    }
}

/** Partly visible rows (especially very long ones) don't need a floating shortcut. */
internal fun sentenceOutsideViewport(
    top: Int,
    height: Int,
    viewport: Int,
    bottomInset: Int,
    margin: Int
): Boolean {
    val end = viewport - bottomInset - margin
    return height > 0 && end > margin && (top + height <= margin || top >= end)
}
