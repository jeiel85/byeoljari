package com.jeiel85.byeoljari

import com.jeiel85.byeoljari.core.Linking
import com.jeiel85.byeoljari.core.Sky
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CoreTest {
    /** Two stars that see each other, worked out here from where the stars stand: along a row ([across]) or a column, on line [line], from [from] to [to]. */
    private class Seen(val a: Int, val b: Int, val across: Boolean, val line: Int, val from: Int, val to: Int)

    private fun seen(sky: Sky): List<Seen> {
        val out = ArrayList<Seen>()
        for ((i, s) in sky.stars.withIndex()) {
            sky.stars.withIndex().filter { it.value.y == s.y && it.value.x > s.x }.minByOrNull { it.value.x }?.let { out += Seen(i, it.index, true, s.y, s.x, it.value.x) }
            sky.stars.withIndex().filter { it.value.x == s.x && it.value.y > s.y }.minByOrNull { it.value.y }?.let { out += Seen(i, it.index, false, s.x, s.y, it.value.y) }
        }
        return out
    }

    private fun cross(p: Seen, q: Seen) = p.across != q.across && p.line > q.from && p.line < q.to && q.line > p.from && q.line < p.to

    private fun together(count: Int, joined: List<Pair<Int, Int>>): Boolean {
        val group = IntArray(count) { it }
        fun top(s: Int): Int { var t = s; while (group[t] != t) t = group[t]; return t }
        for ((a, b) in joined) group[top(a)] = top(b)
        return (0 until count).all { top(it) == top(0) }
    }

    /** The ways to draw the sky, found here without the game's own counting, no more of them than [most]. */
    private fun ways(sky: Sky, most: Int): List<IntArray> {
        val pairs = seen(sky); val need = sky.stars.map { it.need }; val lines = IntArray(pairs.size); val found = ArrayList<IntArray>()
        fun go(l: Int) {
            if (found.size >= most) return
            // No star may have too many lines, and none may be left short once the pairs still to come cannot fill it.
            for (s in need.indices) {
                val has = pairs.indices.filter { it < l && (pairs[it].a == s || pairs[it].b == s) }.sumOf { lines[it] }
                val left = pairs.indices.count { it >= l && (pairs[it].a == s || pairs[it].b == s) }
                if (has > need[s] || has + 2 * left < need[s]) return
            }
            if (l == pairs.size) { if (together(need.size, pairs.indices.filter { lines[it] > 0 }.map { pairs[it].a to pairs[it].b })) found += lines.clone(); return }
            for (k in 0..2) {
                if (k > 0 && (0 until l).any { lines[it] > 0 && cross(pairs[it], pairs[l]) }) break
                lines[l] = k; go(l + 1)
            }
            lines[l] = 0
        }
        go(0)
        return found
    }

    @Test fun skiesAreLaidOutByTheirNumber() {
        for (n in 1..60) {
            val sky = Sky(n); val pairs = seen(sky)
            assertTrue("sky $n has ${sky.stars.size} stars", sky.stars.size >= 5)
            assertTrue(sky.stars.all { it.x in 0 until sky.wide && it.y in 0 until sky.tall && it.need in 1..8 })
            assertEquals(sky.stars.size, sky.stars.map { it.y * sky.wide + it.x }.distinct().size)
            assertEquals("stars are numbered row by row", sky.stars.indices.toList(), sky.stars.indices.sortedBy { sky.stars[it].y * sky.wide + sky.stars[it].x })
            // No two stars stand right beside each other, so every line has room to be seen and touched.
            for (s in sky.stars) for (t in sky.stars) assertTrue(s === t || kotlin.math.abs(s.x - t.x) + kotlin.math.abs(s.y - t.y) > 1)
            // The links are just the pairs that see each other, with the cells between them, and they cross where the lines would.
            assertEquals(pairs.map { it.a to it.b }, sky.links.map { it.a to it.b })
            for ((l, link) in sky.links.withIndex()) {
                assertEquals(pairs[l].to - pairs[l].from - 1, link.between.size)
                assertTrue(link.between.all { c -> if (pairs[l].across) c / sky.wide == pairs[l].line && c % sky.wide > pairs[l].from && c % sky.wide < pairs[l].to else c % sky.wide == pairs[l].line && c / sky.wide > pairs[l].from && c / sky.wide < pairs[l].to })
                assertEquals(pairs.indices.filter { cross(pairs[it], pairs[l]) }, sky.crossing[l])
            }
            for (s in sky.stars.indices) assertEquals(sky.links.indices.filter { sky.links[it].a == s || sky.links[it].b == s }, sky.of[s])
            assertEquals(sky.stars.map { it.need }, Sky(n).stars.map { it.need }); assertEquals(sky.answer.toList(), Sky(n).answer.toList())
        }
        assertEquals(listOf(5, 5), listOf(Sky(1).wide, Sky(3).tall)); assertEquals(listOf(6, 7), listOf(Sky(4).wide, Sky(8).tall))
        assertEquals(listOf(7, 9), listOf(Sky(21).wide, Sky(60).tall))
        assertEquals(listOf(5, 6, 7), (1..3).map { Sky(it).stars.size })
        assertTrue((21..60).map { Sky(it).stars.size }.average() > (4..12).map { Sky(it).stars.size }.average() + 4)
    }

    @Test fun everySkyCanBeDrawnInOneWayOnly() {
        for (n in 1..60) {
            val sky = Sky(n); val found = ways(sky, 2)
            assertTrue("sky $n", sky.single); assertEquals("sky $n", 1, found.size)
            assertEquals("sky $n: the one way is the way it was made", sky.answer.toList(), found[0].toList())
        }
        // Further on the skies still come out with one way, after a few makings at most, and the counting stays far below its bound.
        for (n in 61..600) { val sky = Sky(n); assertTrue("sky $n", sky.single && sky.makings <= 20 && sky.counted < 10_000) }
    }

    @Test fun aTapAddsALineUpToTwoAndThenTakesBothAway() {
        val sky = Sky(9); val linking = Linking(sky); val link = sky.links.indices.first { sky.crossing[it].isNotEmpty() }; val other = sky.crossing[link][0]
        assertEquals(0, linking.at(link)); assertTrue(linking.can(link))
        assertTrue(linking.tap(link)); assertEquals(1, linking.at(link)); assertEquals(1, linking.has(sky.links[link].a)); assertEquals(1, linking.has(sky.links[link].b))
        assertTrue(linking.tap(link)); assertEquals(2, linking.at(link)); assertEquals(2, linking.has(sky.links[link].a))
        // No line can be drawn across another.
        assertFalse(linking.clear(other)); assertFalse(linking.can(other)); assertFalse(linking.tap(other)); assertEquals(0, linking.at(other)); assertEquals(2, linking.count)
        assertTrue(linking.tap(link)); assertEquals(0, linking.at(link)); assertEquals(0, linking.has(sky.links[link].a)); assertEquals(3, linking.count)
        assertTrue(linking.clear(other)); assertTrue(linking.tap(other)); assertFalse(linking.tap(link)); assertEquals("$link,$link,$link,$other", linking.log)
        assertFalse(linking.tap(-1)); assertFalse(linking.tap(sky.links.size))
    }

    @Test fun theSkyIsDrawnWhenEveryStarHasItsLinesAndAllHangTogether() {
        for (n in listOf(1, 5, 12, 24, 40)) {
            val sky = Sky(n); val linking = Linking(sky)
            assertEquals(sky.stars.size, linking.wanting); assertFalse(linking.joined); assertFalse(linking.done)
            val drawn = sky.answer.indices.filter { sky.answer[it] > 0 }
            for ((i, link) in drawn.withIndex()) {
                repeat(sky.answer[link]) { assertFalse(linking.done); assertTrue(linking.tap(link)) }
                assertEquals(sky.stars.indices.count { s -> sky.of[s].sumOf { linking.at(it) } != sky.stars[s].need }, linking.wanting)
                assertEquals(i == drawn.lastIndex, linking.done)
            }
            assertEquals(0, linking.wanting); assertTrue(linking.joined)
            // A drawn sky takes no more taps.
            assertFalse(linking.can(drawn[0])); assertFalse(linking.tap(drawn[0])); assertNull(linking.hint()); assertNull(linking.help())
        }
        // Stars that all have their lines but stand in two groups are not a drawn sky: such a board is laid out here by hand.
        val sky = (1..200).map { Sky(it) }.first { sky -> ways2(sky) != null }; val split = ways2(sky)!!; val linking = Linking(sky)
        for ((link, k) in split.withIndex()) repeat(k) { assertTrue(linking.tap(link)) }
        assertEquals(0, linking.wanting); assertFalse(linking.joined); assertFalse(linking.done); assertNotNull(linking.hint())
    }

    /** A way to give every star its lines that leaves the stars in more than one group, if the sky has one. */
    private fun ways2(sky: Sky): IntArray? {
        val pairs = seen(sky); val need = sky.stars.map { it.need }; val lines = IntArray(pairs.size); var found: IntArray? = null
        fun go(l: Int) {
            if (found != null) return
            for (s in need.indices) {
                val has = pairs.indices.filter { it < l && (pairs[it].a == s || pairs[it].b == s) }.sumOf { lines[it] }
                val left = pairs.indices.count { it >= l && (pairs[it].a == s || pairs[it].b == s) }
                if (has > need[s] || has + 2 * left < need[s]) return
            }
            if (l == pairs.size) { if (!together(need.size, pairs.indices.filter { lines[it] > 0 }.map { pairs[it].a to pairs[it].b })) found = lines.clone(); return }
            for (k in 0..2) {
                if (k > 0 && (0 until l).any { lines[it] > 0 && cross(pairs[it], pairs[l]) }) break
                lines[l] = k; go(l + 1)
            }
            lines[l] = 0
        }
        go(0)
        return found
    }

    @Test fun helpLeadsToTheDrawnSkyFromAnywhere() {
        for (n in 1..40) {
            val sky = Sky(n); val linking = Linking(sky); val random = Random(n)
            // Some taps at random first: wrong lines, some of them in the way of the right ones.
            repeat(30) { linking.tap(random.nextInt(sky.links.size)) }
            var presses = 0
            while (!linking.done) {
                val link = linking.hint(); assertNotNull("sky $n", link); assertTrue(linking.at(link!!) != sky.answer[link])
                assertEquals(link, linking.help()); assertTrue("sky $n: help left link $link right", linking.done || linking.at(link) == sky.answer[link])
                assertTrue("sky $n", ++presses <= sky.links.size)
            }
            assertEquals(Linking(sky, linking.log).log, linking.log)
        }
    }

    @Test fun theLastTapCanBeTakenBack() {
        val sky = Sky(7); val linking = Linking(sky)
        assertFalse(linking.undo())
        val a = sky.links.indices.first { sky.crossing[it].isEmpty() }; val b = sky.links.indices.first { it != a && a !in sky.crossing[it] }
        linking.tap(a); linking.tap(b); linking.tap(a); linking.tap(a)
        assertEquals(0, linking.at(a)); assertEquals(4, linking.count)
        assertTrue(linking.undo()); assertEquals(2, linking.at(a)); assertEquals(1, linking.at(b)); assertEquals(3, linking.count)
        assertTrue(linking.undo()); assertEquals(1, linking.at(a)); assertTrue(linking.undo()); assertEquals(0, linking.at(b)); assertEquals("$a", linking.log)
        assertTrue(linking.undo()); assertEquals("", linking.log); assertFalse(linking.undo())
        // A drawn sky stays drawn.
        while (!linking.done) linking.help()
        val log = linking.log; assertFalse(linking.undo()); assertEquals(log, linking.log)
        linking.reset(); assertEquals("", linking.log); assertEquals(sky.stars.size, linking.wanting); assertFalse(linking.done)
    }

    @Test fun whatWasDrawnIsWrittenDownAndReadBack() {
        val sky = Sky(15); val linking = Linking(sky); val random = Random(4)
        repeat(25) { linking.tap(random.nextInt(sky.links.size)) }
        assertTrue(linking.count > 8)
        val again = Linking(sky, linking.log)
        assertEquals(linking.log, again.log); assertEquals(sky.links.indices.map { linking.at(it) }, sky.links.indices.map { again.at(it) }); assertEquals(linking.wanting, again.wanting)
        // A log with a tap that could not have been made, or that is not a log at all, is not used.
        val link = sky.links.indices.first { sky.crossing[it].isNotEmpty() }
        for (bad in listOf("$link,${sky.crossing[link][0]}", "${sky.links.size}", "-1", "0,x,1", "1.5", "0;1")) { val fresh = Linking(sky, bad); assertEquals(bad, "", fresh.log); assertEquals(0, sky.links.indices.sumOf { fresh.at(it) }) }
        assertEquals("", Linking(sky, "").log); assertEquals("0", Linking(sky, "0").log); assertEquals("0,0", Linking(sky, ",0,,0,").log)
        // The log of a drawn sky reads back as drawn, and a log that goes on after that is not used.
        while (!linking.done) linking.help()
        assertTrue(Linking(sky, linking.log).done); assertEquals("", Linking(sky, linking.log + ",0").log)
    }
}
