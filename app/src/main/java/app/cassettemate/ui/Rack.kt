package app.cassettemate.ui

/**
 * How many empty slots follow [n] tapes in a rack [cols] wide and [shelves] tall, so it's a rack with gaps in it
 * rather than one that stops: enough to fill it, or just to finish the last shelf once the tapes overflow it.
 */
internal fun emptySlots(n: Int, cols: Int, shelves: Int): Int = maxOf(cols * shelves - n, (cols - n % cols) % cols)
