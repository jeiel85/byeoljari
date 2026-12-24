package com.jeiel85.byeoljari.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.byeoljari.core.Linking
import com.jeiel85.byeoljari.core.Sky
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("sky", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val linking = remember(number) { Linking(Sky(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) NIGHTS[1] else linking.sky.night
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (linking.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(linking, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("sky", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("별은 이어질 때 이름을 얻어요.", "한 줄씩이면 충분해요.", "멀리 있는 별도 줄 하나면 닿아요.", "오늘 밤 하늘이 조금 더 가까워졌어요.", "천천히 이어도 별은 기다려 줘요.")
private val COUNT = listOf("줄 없음", "한 줄", "두 줄")

private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float)

@Composable
private fun Play(linking: Linking, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val sky = linking.sky; val night = sky.night
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(linking.done) }
    // What is drawn runs a little behind what has happened: how much of every link's lines is drawn yet, and how much a star still swells from a line that reached it.
    val shown = remember { FloatArray(sky.links.size) { linking.at(it).toFloat() } }
    val swell = remember { FloatArray(sky.stars.size) }
    val motes = remember { ArrayList<Mote>() }
    // The link that last could not be drawn, and what the game has to say about it.
    var refused by remember { mutableIntStateOf(-1) }
    var nudge by remember { mutableFloatStateOf(1f) }
    var telling by remember { mutableStateOf("") }
    var told by remember { mutableIntStateOf(0) }
    // How tall the panel of a drawn sky is, and how far the sky has moved up out of its way.
    var panel by remember { mutableIntStateOf(0) }
    var rise by remember { mutableFloatStateOf(if (linking.done) 1f else 0f) }
    LaunchedEffect(told) { if (told > 0) { delay(3500); telling = "" } }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // The bars stand beside the sky only where the window is wide enough for a column of them; a window a little wider than tall keeps them above and below.
        val wide = w > h && w >= 500 * px; val bar = 60 * px; val gap = 8 * px
        val side = if (wide) maxOf(.42f, 300 * px / w).coerceAtMost(.62f) else 1f
        val area = if (wide) Rect(gap, gap, w * (1f - side), h - gap) else Rect(gap, bar + 8 * px, w - gap, h - bar - 20 * px)
        val chart = remember(w, h) { Chart(sky, area, 84 * px) }
        // Where the drawn sky stands: above the panel, where the panel would lie over it and leaves room enough.
        val above = remember(w, h, panel) { if (!wide && panel > 0 && h - panel - bar - 16 * px >= area.height * .45f) Chart(sky, Rect(gap, bar + 8 * px, w - gap, h - panel - 8 * px), 84 * px) else null }

        /** Taps [link]: one line more, or none after two. A link barred by a line across it shows that it is, and says so. */
        fun tap(link: Int): Boolean {
            // The last line is still being drawn: a tap then is not a line that cannot be.
            if (linking.done) return false
            val before = linking.at(link)
            if (!linking.tap(link)) { refused = link; nudge = 0f; telling = "줄은 다른 줄을 가로지를 수 없어요"; told++; version++; sound.tok(.1f); return false }
            version++; telling = ""
            if (linking.at(link) > before) {
                swell[sky.links[link].a] = 1f; swell[sky.links[link].b] = 1f
                sound.place(sky.stars.size - linking.wanting)
                if (linking.has(sky.links[link].a) == sky.stars[sky.links[link].a].need || linking.has(sky.links[link].b) == sky.stars[sky.links[link].b].need) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            } else sound.tok(.14f)
            save(linking.log)
            return true
        }

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                var drawing = false; var busy = false
                for (l in shown.indices) {
                    val goal = linking.at(l).toFloat(); if (shown[l] == goal) continue
                    drawing = true; shown[l] = if (shown[l] < goal) minOf(goal, shown[l] + dt / .16f) else maxOf(goal, shown[l] - dt / .1f)
                }
                for (s in swell.indices) if (swell[s] > 0f) { busy = true; swell[s] = maxOf(0f, swell[s] - dt / .4f) }
                if (nudge < 1f) nudge = (nudge + dt / .7f).coerceAtMost(1f)
                // The sky is drawn anew only while something in it moves.
                if (drawing || busy || finished || motes.isNotEmpty() || nudge < 1f) time += dt
                if (!finished && linking.done && !drawing) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                if (finished && rise < 1f) rise = (rise + dt / .6f).coerceAtMost(1f)
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && motes.size < 22 && Random.nextFloat() < dt * 4) motes += Mote(Offset(Random.nextFloat() * w, h * (.05f + Random.nextFloat() * .75f)), Offset((Random.nextFloat() - .5f) * 14 * px, (4 + Random.nextFloat() * 10) * px), 1f, (1.4f + Random.nextFloat() * 1.8f) * px, Random.nextFloat() * 6f)
            }
        }

        val filled = if (version >= 0) sky.stars.size - linking.wanting else 0
        val saying = if (finished) "${sky.number}번째 밤하늘의 별자리를 다 이었어요" else "${sky.number}번째 밤하늘, 별 ${sky.stars.size}개 가운데 ${filled}개가 줄을 다 가졌어요"
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = saying }.pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown(); if (finished || linking.done) return@awaitEachGesture
                down.consume(); var taken = false; var up = down.position
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: nothing is drawn for that.
                    if (!change.pressed && change.isConsumed) taken = true
                    up = change.position; change.consume()
                    if (!change.pressed) break
                }
                if (taken) return@awaitEachGesture
                // A stroke that starts on a star draws towards the star it points at; a tap between two stars draws there.
                val moved = up - down.position
                val link = if (moved.getDistance() > maxOf(chart.cell * .4f, viewConfiguration.touchSlop)) chart.starAt(down.position)?.let { chart.from(it, moved) } else chart.linkAt(up) { linking.can(it) }
                if (link != null) tap(link)
            }
        }) {
            time; version
            val lit = if (finished) .75f + .25f * sin(time * 1.6f) else 0f
            heaven(night, sky.number, if (finished) time else -1f)
            val seen = if (above != null && rise > 0f) chart.towards(above, rise * rise * (3 - 2 * rise)) else chart
            for (l in sky.links.indices) thread(seen, l, shown[l], night, if (l == refused && nudge < 1f) (1f - nudge) * (.6f + .4f * abs(sin(nudge * 12f))) else 0f, lit)
            for (s in sky.stars.indices) body(seen, s, linking.has(s), night, swell[s], lit)
            for (f in motes) { val a = (f.life * 3).coerceAtMost(1f); drawCircle(night.star.copy(alpha = .8f * a), f.size * (.75f + .25f * sin(time * 3f + f.beat)), f.at + Offset(sin(time * 1.1f + f.beat) * 5 * px, 0f)) }
        }
        // The sky as a screen reader meets it: every star with the lines it wants and has, and every pair of stars that can be linked, with its lines.
        if (version >= 0 && !finished) {
            val spot = chart.cell * .4f
            for (s in sky.stars.indices) {
                val words = "${s + 1}번 별, ${sky.stars[s].y + 1}행 ${sky.stars[s].x + 1}열, 줄 ${sky.stars[s].need}개 필요, 지금 ${linking.has(s)}개"
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((chart.star(s).x - spot / 2).roundToInt(), (chart.star(s).y - spot / 2).roundToInt()) }.size((spot / px).dp).semantics { contentDescription = words })
            }
            for (l in sky.links.indices) {
                val barred = linking.at(l) == 0 && !linking.clear(l)
                val words = "${sky.links[l].a + 1}번 별과 ${sky.links[l].b + 1}번 별 사이, ${COUNT[linking.at(l)]}" + if (barred) ", 다른 줄에 막힘" else ""
                val long = chart.cell * .5f; val short = chart.cell * .36f; val bw = if (chart.across(l)) long else short; val bh = if (chart.across(l)) short else long
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((chart.handle(l).x - bw / 2).roundToInt(), (chart.handle(l).y - bh / 2).roundToInt()) }.size((bw / px).dp, (bh / px).dp).semantics {
                    contentDescription = words
                    if (!barred) onClick(if (linking.at(l) == 2) "줄 지우기" else "줄 긋기") { tap(l); true }
                })
            }
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(side).height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${sky.number}번째 밤하늘", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = night.ink, maxLines = 1, softWrap = false)
                Text("별 ${filled}/${sky.stars.size} · ${night.name}", color = night.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", night.ink, setSound)
            Tool(Icons.Outlined.GridView, "이은 별자리 보기", night.ink, album)
        }
        if (!finished) Row(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(side).heightIn(min = 60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            val over = version >= 0 && sky.stars.indices.any { linking.has(it) > sky.stars[it].need }
            val apart = version >= 0 && linking.wanting == 0 && !linking.joined
            Text(if (telling.isNotEmpty()) telling else if (over) "줄이 너무 많은 별이 있어요. 붉은 별의 줄을 줄여 보세요" else if (apart) "별들이 따로 떨어져 있어요. 모두 하나로 이어져야 해요"
                else if (sky.number == 1) "별 사이를 눌러 줄을 이어요. 별마다 숫자만큼, 한 쌍에 두 줄까지" else if (sky.number == 2) "줄은 서로 가로지를 수 없고, 모든 별이 하나로 이어져야 해요" else if (sky.number == 3) "별에서 옆 별 쪽으로 그어도 이어져요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = night.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", night.ink) { if (linking.undo()) { telling = ""; version++; save(linking.log); sound.tok(.18f) } }
            Tool(Icons.Outlined.Lightbulb, "한 줄 이어 주기", night.ink) {
                val before = sky.links.indices.map { linking.at(it) }
                linking.help()?.let { link ->
                    version++; telling = ""
                    if (linking.at(link) > before[link]) { swell[sky.links[link].a] = 1f; swell[sky.links[link].b] = 1f; sound.place(sky.stars.size - linking.wanting) } else sound.tok(.14f)
                    save(linking.log)
                }
            }
        }
        // On a wide screen the panel stays under the top bar, so the sound and album buttons can still be pressed; a window too low for both gives the panel all of its height.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (wide && h / px >= 320) 60.dp else 0.dp).fillMaxWidth(side), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.onSizeChanged { panel = it.height }.verticalScroll(rememberScrollState()).background(night.high.copy(alpha = .88f)).padding(24.dp)) {
                Text("별 ${sky.stars.size}개가\n하나로 이어졌어요", color = night.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text("줄 ${sky.answer.sum()}개로 별자리를 그렸어요. " + WORDS[sky.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = night.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(night.ink, night.high)) { Text("다음 밤하늘로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Night, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 이은 별자리가\n없어요" else "이은 별자리\n${done}개", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Sky, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Sky(i).let { it to portrait(it) } } }
            val light = card?.first?.night ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 별자리" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Night) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
