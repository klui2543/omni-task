package app.omnitask.ui

/**
 * Where slim mode's ⋯ ball sits (owner's pick, 2026-12-02, mock way ข): dragged anywhere, kept inside the screen, and
 * remembered as a share of the free room (0 to 1 each way), so it keeps its place when the phone is unfolded or turned.
 * All sizes are in pixels; [area] is the room the ball may move in, [ball] its size, [margin] the gap kept to the edges.
 */
object TrayPlace {
    data class Spot(val x: Float, val y: Float)

    /** The bottom-right corner it starts at: [end] from the right edge and [bottom] above the bottom. */
    fun default(areaW: Float, areaH: Float, ball: Float, end: Float, bottom: Float) =
        clamp(Spot(areaW - ball - end, areaH - ball - bottom), areaW, areaH, ball, 0f)

    fun clamp(s: Spot, areaW: Float, areaH: Float, ball: Float, margin: Float): Spot {
        val maxX = (areaW - ball - margin).coerceAtLeast(margin)
        val maxY = (areaH - ball - margin).coerceAtLeast(margin)
        return Spot(s.x.coerceIn(margin, maxX), s.y.coerceIn(margin, maxY))
    }

    /** The spot as shares of the free room, to save. */
    fun toShare(s: Spot, areaW: Float, areaH: Float, ball: Float): Spot {
        val w = (areaW - ball).coerceAtLeast(1f)
        val h = (areaH - ball).coerceAtLeast(1f)
        return Spot((s.x / w).coerceIn(0f, 1f), (s.y / h).coerceIn(0f, 1f))
    }

    /** A saved share back on this screen. */
    fun fromShare(share: Spot, areaW: Float, areaH: Float, ball: Float, margin: Float) =
        clamp(Spot(share.x * (areaW - ball), share.y * (areaH - ball)), areaW, areaH, ball, margin)

    /** The tray opens toward the side with more room: to the ball's left when the ball is on the right half. */
    fun trayToLeft(s: Spot, areaW: Float, ball: Float) = s.x + ball / 2 > areaW / 2
}
