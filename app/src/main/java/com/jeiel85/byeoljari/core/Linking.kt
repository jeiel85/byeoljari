package com.jeiel85.byeoljari.core

/** One sky being drawn: the taps made on links so far. [log] is an earlier [Linking.log]. */
class Linking(val sky: Sky, log: String = "") {
    private val lines = IntArray(sky.links.size)
    private val taps = ArrayList<Int>()

    init {
        // A log is used only when every tap in it could have been made.
        val old = log.split(",").filter { it.isNotEmpty() }
        if (!old.all { tap -> tap.toIntOrNull()?.let { tap(it) } == true }) reset()
    }

    fun reset() { lines.fill(0); taps.clear() }

    /** How many lines are drawn along [link]. */
    fun at(link: Int) = lines[link]
    /** How many lines [star] has. */
    fun has(star: Int) = sky.of[star].sumOf { lines[it] }
    val log get() = taps.joinToString(",")
    /** How many taps have been made. */
    val count get() = taps.size
    /** How many stars do not yet have just the lines they want. */
    val wanting get() = sky.stars.indices.count { has(it) != sky.stars[it].need }
    /** Whether all stars hang together by the lines drawn. */
    val joined: Boolean get() {
        val seen = BooleanArray(sky.stars.size); val todo = ArrayDeque(listOf(0)); seen[0] = true; var count = 1
        while (todo.isNotEmpty()) { val s = todo.removeFirst(); for (l in sky.of[s]) if (lines[l] > 0) { val t = if (sky.links[l].a == s) sky.links[l].b else sky.links[l].a; if (!seen[t]) { seen[t] = true; count++; todo += t } } }
        return count == sky.stars.size
    }
    val done get() = wanting == 0 && joined

    /** Whether a first line along [link] is in the way of nothing: no link that crosses it has a line. */
    fun clear(link: Int) = link in lines.indices && sky.crossing[link].none { lines[it] > 0 }
    /** Whether a tap on [link] changes anything: it adds a line, or after two takes both away; a first line cannot be drawn across another. */
    fun can(link: Int) = !done && link in lines.indices && (lines[link] > 0 || clear(link))

    /** Taps [link]: no line becomes one, one becomes two, two become none. False when the tap changes nothing. */
    fun tap(link: Int): Boolean {
        if (!can(link)) return false
        lines[link] = (lines[link] + 1) % 3; taps += link
        return true
    }

    /** Takes the last tap back; false when there is none, or the sky is drawn. */
    fun undo(): Boolean {
        if (taps.isEmpty() || done) return false
        val keep = taps.dropLast(1); reset()
        for (link in keep) tap(link)
        return true
    }

    /**
     * A link to tap on the way to the sky as it was made: first one that has lines where none belong (they may be in the way of others),
     * then one that does not yet have the lines it had. Null when the sky is drawn.
     */
    fun hint(): Int? {
        if (done) return null
        return lines.indices.firstOrNull { lines[it] > 0 && sky.answer[it] == 0 } ?: lines.indices.firstOrNull { lines[it] != sky.answer[it] }
    }

    /** Taps the link [hint] names until it has the lines it had when the sky was made, and returns it; null when the sky is drawn. */
    fun help(): Int? {
        val link = hint() ?: return null
        while (lines[link] != sky.answer[link] && tap(link)) Unit
        return link
    }
}
