package com.jeiel85.byeoljari.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.byeoljari.core.Sky
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** The night a sky is seen in: the dark it fades to at the top, its words, a star that has all its lines, and the lines themselves. */
class Night(val name: String, ground: Long, high: Long, ink: Long, star: Long, line: Long) {
    val ground = Color(ground); val high = Color(high); val ink = Color(ink); val star = Color(star); val line = Color(line)
}
val NIGHTS = listOf(
    Night("초저녁", 0xFF2B2A4C, 0xFF191A36, 0xFFF1ECFF, 0xFFFFD98A, 0xFFF7C8A0), Night("한밤", 0xFF14203D, 0xFF0A1226, 0xFFE6EEFF, 0xFFFFE9A8, 0xFFA9C7FF),
    Night("새벽녘", 0xFF1F3A4D, 0xFF10202F, 0xFFE9F7F5, 0xFFFFE3B0, 0xFF9FE3D6), Night("은하수", 0xFF2A1D47, 0xFF150F2B, 0xFFF4EAFF, 0xFFFFDCA0, 0xFFD9B3FF))
val Sky.night get() = NIGHTS[(number - 1) % NIGHTS.size]
private val OVER = Color(0xFFFF8A80)
private fun numerals() = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
private val shared = numerals()

/** Where the stars of [sky] stand: on a grid of cells [cell] wide whose top left corner is [origin]. */
class Chart private constructor(val sky: Sky, val cell: Float, private val origin: Offset) {
    /** The grid in the middle of [area], no cell of it wider than [most]. A split screen can leave no room at all; the cells are then small, never of no size. */
    constructor(sky: Sky, area: Rect, most: Float) : this(sky, minOf(area.width / sky.wide, area.height / sky.tall, most).coerceAtLeast(4f), area)
    private constructor(sky: Sky, cell: Float, area: Rect) : this(sky, cell, Offset(area.center.x - cell * sky.wide / 2, area.center.y - cell * sky.tall / 2))
    /** This chart on its way to [other], [t] of the way there. */
    fun towards(other: Chart, t: Float) = Chart(sky, cell + (other.cell - cell) * t, origin + (other.origin - origin) * t)
    /** How far from its middle a star reaches. */
    val reach = cell * .3f

    fun star(s: Int) = origin + Offset((sky.stars[s].x + .5f) * cell, (sky.stars[s].y + .5f) * cell)
    fun across(link: Int) = sky.stars[sky.links[link].a].y == sky.stars[sky.links[link].b].y
    /** The star under [at], if it lies within a star's own cell. */
    fun starAt(at: Offset) = sky.stars.indices.firstOrNull { abs(at.x - star(it).x) <= cell / 2 && abs(at.y - star(it).y) <= cell / 2 }
    /** The link that leaves [star] the way [way] mostly points. */
    fun from(star: Int, way: Offset): Int? {
        val across = abs(way.x) > abs(way.y); val onward = if (across) way.x > 0 else way.y > 0
        return sky.of[star].firstOrNull { across(it) == across && (if (onward) sky.links[it].a else sky.links[it].b) == star }
    }
    private fun far(link: Int, at: Offset): Float {
        val a = star(sky.links[link].a); val b = star(sky.links[link].b); val along = b - a; val t = (((at - a).x * along.x + (at - a).y * along.y) / (along.x * along.x + along.y * along.y)).coerceIn(0f, 1f)
        return (at - (a + along * t)).getDistance()
    }
    /**
     * The link whose line runs nearest to [at], no further off than four tenths of a cell, and not for a touch on a star itself (there its links meet).
     * Where two links cross, the one that [can] be tapped is meant: of a line that is drawn and a link it bars, only the line can be seen there.
     */
    fun linkAt(at: Offset, can: (Int) -> Boolean): Int? {
        if (sky.stars.indices.any { (at - star(it)).getDistance() < reach * 1.1f }) return null
        val near = sky.links.indices.filter { far(it, at) < cell * .42f }.sortedBy { far(it, at) }
        return near.firstOrNull(can) ?: near.firstOrNull()
    }
    /** A point that belongs to [link] alone: just outside its first star, on the way to the second. */
    fun handle(link: Int) = star(sky.links[link].a) + if (across(link)) Offset(cell * .45f, 0f) else Offset(0f, cell * .45f)
}

/** The night itself: darker towards the top, with far stars that twinkle only while [twinkle] runs (below 0 they stand still). */
fun DrawScope.heaven(night: Night, seed: Int, twinkle: Float = -1f) {
    drawRect(Brush.verticalGradient(listOf(night.high, night.ground)))
    val random = Random(seed * 31L + 5); val unit = minOf(size.width, size.height) / 360f
    repeat(70) { k ->
        val at = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height); val r = (.5f + random.nextFloat() * 1.1f) * unit; val a = .12f + random.nextFloat() * .3f
        drawCircle(night.ink.copy(alpha = if (twinkle < 0) a else a * (.55f + .45f * sin(twinkle * (1.1f + k % 5 * .23f) + k))), r, at)
    }
}

/**
 * The lines of [link], [lines] of them (a line still being drawn counts as a part of one): a faint trace where none is drawn, a second line beside the first.
 * [refuse] above 0 shows the link as one that cannot be drawn just now; [lit] above 0 is the glow of a finished sky.
 */
fun DrawScope.thread(chart: Chart, link: Int, lines: Float, night: Night, refuse: Float = 0f, lit: Float = 0f) {
    val a = chart.star(chart.sky.links[link].a); val b = chart.star(chart.sky.links[link].b); val way = (b - a) / (b - a).getDistance()
    val from = a + way * chart.reach; val to = b - way * chart.reach; val side = Offset(-way.y, way.x); val thick = chart.cell * .07f
    val first = lines.coerceIn(0f, 1f); val second = (lines - 1f).coerceIn(0f, 1f)
    if (first < 1f) drawLine(night.ink.copy(alpha = .1f * (1f - first)), from, to, thick * .35f, StrokeCap.Round)
    if (refuse > 0f) drawLine(OVER.copy(alpha = .75f * refuse), from, to, thick * .6f, StrokeCap.Round)
    val off = side * (chart.cell * .075f * second)
    fun line(shift: Offset, part: Float) {
        if (part <= 0f) return
        val end = from + (to - from) * part
        if (lit > 0f) drawLine(night.line.copy(alpha = .22f * lit), from + shift, end + shift, thick * 2.6f, StrokeCap.Round)
        drawLine(night.line, from + shift, end + shift, thick, StrokeCap.Round)
    }
    line(Offset.Zero - off, first); line(off, second)
}

/**
 * Star [star] with the number of lines it wants, having [has] of them: dim while it wants more, with as much of a ring as it has; bright with all of them; red with too many.
 * [swell] is the start a line gives it on arriving, [lit] the glow of a finished sky. Without [numbered] it is a point of light only.
 */
fun DrawScope.body(chart: Chart, star: Int, has: Int, night: Night, swell: Float = 0f, lit: Float = 0f, numbered: Boolean = true, paint: Paint = shared) {
    val need = chart.sky.stars[star].need; val at = chart.star(star); val r = chart.reach * (1f + .16f * swell + .03f * lit)
    val full = has == need; val over = has > need
    if (full) drawCircle(Brush.radialGradient(listOf(night.star.copy(alpha = .34f + .16f * lit), Color.Transparent), at, r * 2.1f), r * 2.1f, at)
    if (!numbered) { drawCircle(night.star, r * .5f, at); drawCircle(Color.White.copy(alpha = .8f), r * .22f, at); return }
    drawCircle(if (full) night.star else if (over) lerp(night.ground, OVER, .45f) else lerp(night.ground, night.ink, .14f), r, at)
    val rim = chart.cell * .035f
    if (!full) {
        drawCircle(if (over) OVER else night.ink.copy(alpha = .45f), r - rim / 2, at, style = Stroke(rim))
        if (!over && has > 0) drawArc(night.star, -90f, 360f * has / need, false, at - Offset(r - rim / 2, r - rim / 2), Size(2 * r - rim, 2 * r - rim), style = Stroke(rim * 1.5f, cap = StrokeCap.Round))
    }
    paint.textSize = r * 1.12f; paint.color = (if (full) night.high else night.ink).toArgb()
    drawIntoCanvas { it.nativeCanvas.drawText(need.toString(), at.x, at.y - (paint.ascent() + paint.descent()) / 2, paint) }
}

/** A sky as it stands once it is drawn, for the album: its lines and its stars as points of light. */
fun portrait(sky: Sky, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val chart = Chart(sky, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .07f), side.toFloat())
        heaven(sky.night, sky.number)
        for (l in sky.links.indices) if (sky.answer[l] > 0) thread(chart, l, sky.answer[l].toFloat(), sky.night, lit = 1f)
        for (s in sky.stars.indices) body(chart, s, sky.stars[s].need, sky.night, lit = 1f, numbered = false)
    }
}
