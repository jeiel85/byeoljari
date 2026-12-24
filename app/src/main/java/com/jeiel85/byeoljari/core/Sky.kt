package com.jeiel85.byeoljari.core

import kotlin.random.Random

/** A star at column [x] and row [y] that wants [need] lines. */
class Star(val x: Int, val y: Int, val need: Int)
/** Two stars, [a] before [b], that see each other along a row or a column with no star between; [between] are the cells a line from one to the other runs over. */
class Link(val a: Int, val b: Int, val between: List<Int>)

/**
 * Sky [number]: stars on a grid, each wanting a number of lines. Lines run straight between two stars that see each other, one or two between a pair, and never cross.
 * The sky is drawn when every star has as many lines as it wants and all stars hang together.
 * The number seeds everything, so a sky is the same for everyone. A sky is made by drawing it: stars are set out along lines one by one, a few more lines are added,
 * and the numbers are counted from that. It is made again until it can be drawn in that one way only.
 */
class Sky(val number: Int) {
    val wide = if (number <= 3) 5 else if (number <= 12) 6 else 7
    val tall = if (number <= 3) 5 else if (number <= 8) 7 else if (number <= 20) 8 else 9
    val stars: List<Star>
    val links: List<Link>
    /** For every link the links it crosses, and for every star its links. */
    val crossing: List<List<Int>>
    val of: List<List<Int>>
    /** The lines of every link in the way the sky was made. */
    val answer: IntArray
    /** Whether that is the only way to draw it, and how many makings it took. */
    val single: Boolean
    val makings: Int
    /** How many steps the counting of ways took over all makings: it is bounded, so that no number can hold the game up. */
    val counted: Int
    private var steps = 0

    init {
        val want = if (number <= 3) 4 + number else (6 + number * 2 / 3).coerceAtMost(wide * tall / 3)
        var made: Made? = null; var one = false; var turn = 0
        // Most skies come out with one way at the first or second making; after forty the last is kept whatever it is.
        while (!one && turn < 40) { made = make(Random(number * 7919L + 127 + turn * 31L), want); one = ways(made, 2) == 1; turn++ }
        stars = made!!.stars; links = made.links; crossing = made.crossing; of = made.of; answer = made.answer; single = one; makings = turn; counted = steps
    }

    private class Made(val stars: List<Star>, val links: List<Link>, val crossing: List<List<Int>>, val of: List<List<Int>>, val answer: IntArray)

    private fun make(random: Random, want: Int): Made {
        // What stands on every cell: nothing, a star (its number from 0), or a line running across (ACROSS) or down (DOWN).
        val on = IntArray(wide * tall) { FREE }; val at = ArrayList<Int>(); val drawn = HashMap<Pair<Int, Int>, Int>()
        fun step(way: Int) = when (way) { 0 -> -wide; 1 -> 1; 2 -> wide; else -> -1 }
        /** The cells from [from] going [way], up to the edge. */
        fun ray(from: Int, way: Int) = generateSequence(from) { c -> if (way == 1 && c % wide == wide - 1 || way == 3 && c % wide == 0) null else (c + step(way)).takeIf { it in on.indices } }.drop(1)
        val first = random.nextInt(on.size); on[first] = 0; at += first
        var tries = 0
        while (at.size < want && tries++ < 600) {
            // A new star is set out from one that is there: two to four cells away over free cells, with no star right beside it.
            val from = random.nextInt(at.size); val way = random.nextInt(4); val far = 2 + random.nextInt(3)
            val path = ray(at[from], way).take(far).toList()
            if (path.size < far || path.any { on[it] != FREE }) continue
            val to = path.last()
            if ((0..3).any { w -> ray(to, w).firstOrNull()?.let { on[it] >= 0 } == true }) continue
            for (c in path.dropLast(1)) on[c] = if (way % 2 == 1) ACROSS else DOWN
            on[to] = at.size; at += to; drawn[from to at.size - 1] = if (random.nextFloat() < .4f) 2 else 1
        }
        // Then a few more lines between stars that see each other over free cells: these close rings.
        for (a in at.indices) for (way in 1..2) {
            val path = ray(at[a], way).takeWhile { on[it] < 0 }.toList(); val end = ray(at[a], way).drop(path.size).firstOrNull() ?: continue
            if (on[end] < 0 || path.any { on[it] != FREE } || random.nextFloat() >= .35f) continue
            for (c in path) on[c] = if (way == 1) ACROSS else DOWN
            drawn[a to on[end]] = if (random.nextFloat() < .3f) 2 else 1
        }
        // The stars are numbered row by row, and every pair that see each other is a link, whether a line was drawn there or not.
        val order = at.indices.sortedBy { at[it] }
        val cells = order.map { at[it] }; val star = IntArray(on.size) { -1 }; for ((k, c) in cells.withIndex()) star[c] = k
        val links = ArrayList<Link>()
        for ((k, c) in cells.withIndex()) for (way in 1..2) {
            val path = ray(c, way).takeWhile { star[it] < 0 }.toList(); val end = ray(c, way).drop(path.size).firstOrNull() ?: continue
            links += Link(k, star[end], path)
        }
        val answer = IntArray(links.size) { l -> drawn[order[links[l].a] to order[links[l].b]] ?: drawn[order[links[l].b] to order[links[l].a]] ?: 0 }
        val need = IntArray(cells.size); for ((l, link) in links.withIndex()) { need[link.a] += answer[l]; need[link.b] += answer[l] }
        val crossing = links.map { l -> links.indices.filter { m -> links[m] !== l && links[m].between.any { it in l.between } } }
        return Made(cells.mapIndexed { k, c -> Star(c % wide, c / wide, need[k]) }, links, crossing, cells.indices.map { k -> links.indices.filter { links[it].a == k || links[it].b == k } }, answer)
    }

    /** In how many ways the sky [made] can be drawn, counted no further than [most]. A sky that takes more than [BUDGET] steps to count is taken as having too many. */
    private fun ways(made: Made, most: Int): Int {
        val end = steps + BUDGET
        val n = made.stars.size; val lines = IntArray(made.links.size); val sum = IntArray(n); val open = IntArray(n) { made.of[it].size }
        fun hangs(): Boolean {
            val seen = BooleanArray(n); val todo = ArrayDeque(listOf(0)); seen[0] = true; var count = 1
            while (todo.isNotEmpty()) { val s = todo.removeFirst(); for (l in made.of[s]) if (lines[l] > 0) { val t = if (made.links[l].a == s) made.links[l].b else made.links[l].a; if (!seen[t]) { seen[t] = true; count++; todo += t } } }
            return count == n
        }
        fun go(l: Int): Int {
            if (++steps > end) return most
            if (l == lines.size) return if (hangs()) 1 else 0
            val link = made.links[l]; var found = 0
            open[link.a]--; open[link.b]--
            for (k in 0..2) {
                if (k > 0 && made.crossing[l].any { it < l && lines[it] > 0 }) break
                val a = sum[link.a] + k; val b = sum[link.b] + k
                // Neither star may have more lines than it wants, nor fewer than it can still get.
                if (a > made.stars[link.a].need || b > made.stars[link.b].need) break
                if (a + 2 * open[link.a] < made.stars[link.a].need || b + 2 * open[link.b] < made.stars[link.b].need) continue
                lines[l] = k; sum[link.a] = a; sum[link.b] = b
                found += go(l + 1)
                sum[link.a] -= k; sum[link.b] -= k; lines[l] = 0
                if (found >= most) break
            }
            open[link.a]++; open[link.b]++
            return found
        }
        return go(0)
    }

    private companion object { const val FREE = -1; const val ACROSS = -2; const val DOWN = -3; const val BUDGET = 40_000 }
}
