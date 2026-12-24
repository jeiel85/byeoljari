"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The moves made are read back from the app's own save, so a touch that only looks right does not pass.
Which star stands where, and which pairs can be linked, is read from what the game tells a screen reader; which pairs see each other, which lines would cross and the one way to draw the sky are worked out here again.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.byeoljari.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="sky" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "한 줄 이어 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="sky" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.byeoljari.ui.MainActivity"); began = time.time()
    while "번째 밤하늘" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
def find(words, xml=None):
    """The middle of the thing on the screen that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
_start = start
def start(n=None):
    """Starts the game and finds its two buttons where the screen says they are."""
    global bulb, again
    _start(n); xml = screen(); bulb = find(BULB, xml) or bulb; again = find("하나 되돌리기", xml) or again
COUNT = ["줄 없음", "한 줄", "두 줄"]
def sky(xml=None):
    """The sky as the screen tells it: every star with its row, its column, the lines it wants and has, and its middle; and every pair the game lets be linked,
    with its lines, whether it is told as barred, and the place to touch it. None once the sky is drawn, or while the screen is not all there."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 밤하늘, 별 (\d+)개 가운데 (\d+)개가 줄을 다 가졌어요"', xml)
    if not m: return None
    def mid(k, i): return ((int(k[i]) + int(k[i + 2])) / 2, (int(k[i + 1]) + int(k[i + 3])) / 2)
    stars = {}
    for k in re.finditer(r'content-desc="(\d+)번 별, (\d+)행 (\d+)열, 줄 (\d+)개 필요, 지금 (\d+)개"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        stars[int(k[1]) - 1] = {"y": int(k[2]) - 1, "x": int(k[3]) - 1, "need": int(k[4]), "has": int(k[5]), "at": mid(k, 6)}
    links = {}
    for k in re.finditer(r'content-desc="(\d+)번 별과 (\d+)번 별 사이, (줄 없음|한 줄|두 줄)(, 다른 줄에 막힘)?"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        links[(int(k[1]) - 1, int(k[2]) - 1)] = {"lines": COUNT.index(k[3]), "barred": bool(k[4]), "at": mid(k, 5)}
    if len(stars) != int(m[1]) or sorted(stars) != list(range(len(stars))) or sum(1 for s in stars.values() if s["has"] == s["need"]) != int(m[2]): return None
    return [stars[i] for i in range(len(stars))], links
def seen(stars):
    """The pairs of stars that see each other along a row or a column with no star between, in the order the game numbers its links:
    star by star, the one to the right before the one below. Each is (first star, second star, along a row?, the row or column, from, to)."""
    out = []
    for i, s in enumerate(stars):
        right = min(((t["x"], j) for j, t in enumerate(stars) if t["y"] == s["y"] and t["x"] > s["x"]), default=None)
        below = min(((t["y"], j) for j, t in enumerate(stars) if t["x"] == s["x"] and t["y"] > s["y"]), default=None)
        if right: out.append((i, right[1], True, s["y"], s["x"], right[0]))
        if below: out.append((i, below[1], False, s["x"], s["y"], below[0]))
    return out
def cross(p, q): return p[2] != q[2] and q[4] < p[3] < q[5] and p[4] < q[3] < p[5]
def drawings(stars, pairs, most=2, together=True):
    """The ways to give every star its lines without two lines crossing, no more of them than `most`: with all stars hanging together, or (together=False) with the stars in more than one group."""
    need = [s["need"] for s in stars]; lines = [0] * len(pairs); found = []
    of = [[l for l, p in enumerate(pairs) if s in p[:2]] for s in range(len(stars))]
    def joined():
        group = list(range(len(stars)))
        def top(s):
            while group[s] != s: s = group[s]
            return s
        for l, p in enumerate(pairs):
            if lines[l]: group[top(p[0])] = top(p[1])
        return len({top(s) for s in range(len(stars))}) == 1
    def go(l):
        if len(found) >= most: return
        for s in range(len(stars)):
            has = sum(lines[k] for k in of[s] if k < l); left = sum(1 for k in of[s] if k >= l)
            if has > need[s] or has + 2 * left < need[s]: return
        if l == len(pairs):
            if joined() == together: found.append(list(lines))
            return
        for k in range(3):
            if k and any(lines[j] and cross(pairs[j], pairs[l]) for j in range(l)): break
            lines[l] = k; go(l + 1)
        lines[l] = 0
    go(0)
    return found
def read(what, wide=None, tall=None):
    """Reads the sky, checks that the game offers just the pairs that see each other, and gives the stars, the pairs, the places to touch them and the one way to draw the sky."""
    v = wait(sky, 10); check(v is not None, f"{what}: the sky tells a screen reader its stars and the pairs that can be linked")
    stars, links = v; pairs = seen(stars)
    check(set(links) == {p[:2] for p in pairs} and len(links) == len(pairs), f"{what}: the {len(links)} pairs the game lets be linked are the pairs of its {len(stars)} stars that see each other, as worked out here")
    if wide: check(max(s["x"] for s in stars) < wide and max(s["y"] for s in stars) < tall and all(abs(s["x"] - t["x"]) + abs(s["y"] - t["y"]) > 1 for s in stars for t in stars if s is not t), f"{what}: the stars stand on a grid no larger than {wide} by {tall}, none right beside another")
    ways = drawings(stars, pairs)
    check(len(ways) == 1, f"{what}: the numbers of the stars leave exactly one way to draw the sky, as counted here")
    return stars, pairs, [links[p[:2]]["at"] for p in pairs], ways[0]
def lines(): v = sky(); return None if v is None else [v[1][p[:2]]["lines"] for p in seen(v[0])]
def has(): v = sky(); return None if v is None else [s["has"] for s in v[0]]
def log(*taps): return [str(t) for t in taps]

settle(); start()
shot("1-start")
stars, pairs, at, sol = read("sky 1", 5, 5)
check(len(stars) == 5 and all(s["has"] == 0 for s in stars) and lines() == [0] * len(pairs), "the first sky has five stars, and no line is drawn yet")
a = next(l for l in range(len(pairs)) if sol[l]); p, q = pairs[a][:2]
tap(at[a]); check(lambda: steps() == log(a), f"a tap between stars {p + 1} and {q + 1} was written down as link {a}", 10)
check(lambda: (lambda v: v and v[a] == 1 and sum(v) == 1)(lines()) and (lambda h: h and h[p] == 1 and h[q] == 1 and sum(h) == 2)(has()), "one line is told there, and both stars are told as having one line", 8)
tap(at[a]); check(lambda: steps() == log(a, a) and (lambda v: v and v[a] == 2)(lines()) and (lambda h: h and h[p] == 2 and h[q] == 2)(has()), "a second tap drew a second line beside it", 10)
shot("2-lines")
tap(at[a]); check(lambda: steps() == log(a, a, a) and (lambda v: v and sum(v) == 0)(lines()), "a third tap took both lines away", 10)
press(again, lambda: steps() == log(a, a), "the button took the last tap back")
check(lambda: (lambda v: v and v[a] == 2)(lines()), "and both lines are there again", 8)
press(again, lambda: steps() == log(a), "once more: one line"); press(again, lambda: steps() == [], "once more: none")
# A stroke from a star towards the star beside it draws the same line, either way round.
drag(stars[p]["at"], stars[q]["at"]); check(lambda: steps() == log(a), f"a stroke from star {p + 1} to star {q + 1} drew a line between them", 10)
drag(stars[q]["at"], stars[p]["at"]); check(lambda: steps() == log(a, a) and (lambda v: v and v[a] == 2)(lines()), "and a stroke back the other way drew the second", 10)
start(); check(lambda: steps() == log(a, a) and (lambda v: v and v[a] == 2 and sum(v) == 2)(lines()), "the two lines are there again after a restart", 10)
press(again, lambda: steps() == log(a), "one line taken back"); press(again, lambda: steps() == [], "and the other")
# The whole sky by touch, as worked out here.
for l in range(len(pairs)):
    for k in range(sol[l]):
        if sky() is None: break
        tap(at[l])
    if l == 1: shot("2-drawing")
check(lambda: "다음 밤하늘로" in screen() and "하나로 이어졌어요" in screen(), "every pair has the lines worked out here: the sky is drawn, and the game says so", 12)
check(steps() == log(*[l for l in range(len(pairs)) for k in range(sol[l])]), "and what was written down is that way of drawing it")
time.sleep(2.5); shot("3-done")
tap(find("다음 밤하늘로")); time.sleep(1.5); check(lambda: number() == 2 and steps() == [], "the next sky came")

# Sky 9 has pairs whose lines would cross, stars that want one line only, and a way to give every star its lines that leaves the stars in two groups.
start(9); stars, pairs, at, sol = read("sky 9", 6, 8)
p, q = next((i, j) for i in range(len(pairs)) for j in range(len(pairs)) if cross(pairs[i], pairs[j]))
tap(at[p]); check(lambda: steps() == log(p), "a line was drawn where another pair's line would cross", 10)
v = sky(); check(v is not None and v[1][pairs[q][:2]]["barred"] and sum(1 for k in v[1].values() if k["barred"]) == sum(1 for j in range(len(pairs)) if cross(pairs[p], pairs[j])), "the pairs it bars are told as barred")
tap(at[q]); xml = screen()
check("줄은 다른 줄을 가로지를 수 없어요" in xml and steps() == log(p) and (lambda v: v and v[q] == 0)(lines()), "a tap on a barred pair draws nothing, and the game says that lines cannot cross")
shot("barred")
press(again, lambda: steps() == [], "the line taken back"); check(lambda: (lambda v: v and not any(k["barred"] for k in v[1].values()))(sky()), "and nothing is barred any more", 8)
one = next(l for l in range(len(pairs)) if min(stars[pairs[l][0]]["need"], stars[pairs[l][1]]["need"]) == 1)
tap(at[one]); tap(at[one]); xml = screen()
check(steps() == log(one, one) and "줄이 너무 많은 별이 있어요" in xml, "two lines to a star that wants one: the game says a star has too many")
shot("too-many"); press(again, lambda: steps() == log(one), "one taken back"); press(again, lambda: steps() == [], "and the other")
# Help first takes away a line that does not belong, then draws those that do.
wrong = next(l for l in range(len(pairs)) if sol[l] == 0 and not any(sol[j] and cross(pairs[l], pairs[j]) for j in range(len(pairs))))
tap(at[wrong]); check(lambda: steps() == log(wrong), "a line was drawn where none belongs", 10)
press(bulb, lambda: steps() == log(wrong, wrong, wrong), "help took that line away first")
check(lambda: (lambda v: v and sum(v) == 0)(lines()), "and the sky is empty again", 8)
press(bulb, lambda: len(steps()) > 3, "help drew a line"); first = next(l for l in range(len(pairs)) if sol[l])
check(lambda: steps() == log(wrong, wrong, wrong, *[first] * sol[first]) and (lambda v: v and v[first] == sol[first] and sum(v) == sol[first])(lines()), f"it is the first pair that has lines in the drawn sky, with its {sol[first]}", 8)
for _ in range(sol[first]): press(again, lambda n=len(steps()): len(steps()) == n - 1, "taken back")
apart = drawings(stars, pairs, 1, together=False)
check(len(apart) == 1, "sky 9 has a way to give every star its lines that leaves the stars in more than one group, as found here")
for l in range(len(pairs)):
    for k in range(apart[0][l]): tap(at[l])
xml = screen(); v = sky(xml)
check(v is not None and all(s["has"] == s["need"] for s in v[0]) and "별들이 따로 떨어져 있어요" in xml and "다음 밤하늘로" not in xml, "with every star full but the stars in two groups the sky is not drawn, and the game says the stars stand apart")
shot("apart")

def helped(times, what):
    """Presses help so many times, each press waiting for its taps to be written down. Stops when the sky is drawn."""
    for k in range(times):
        if "다음 밤하늘로" in screen(): return k
        m = len(steps()); press(bulb, lambda: len(steps()) > m or "다음 밤하늘로" in screen(), f"{what}: help drew pair {k + 1}", 10)
    return times
for number_, wide, tall in ((2, 5, 5), (5, 6, 7), (13, 7, 8), (21, 7, 9), (30, 7, 9), (44, 7, 9)):
    # Six pairs by help, or on the smallest skies all but one of them: the last one would end the sky.
    start(number_); stars, pairs, at, sol = read(f"sky {number_}", wide, tall); drawn = [l for l in range(len(pairs)) if sol[l]]; drawn = drawn[:min(6, len(drawn) - 1)]
    helped(len(drawn), f"sky {number_}"); time.sleep(.8); v = lines()
    check(v is not None and all(v[l] == (sol[l] if l in drawn else 0) for l in range(len(pairs))), f"help drew the first {len(drawn)} pairs of sky {number_} as they are in the one way worked out here")
    shot(f"sky-{number_:02d}")
# Help alone draws a sky.
start(3); made = helped(30, "sky 3")
check(lambda: "다음 밤하늘로" in screen() and "하나로 이어졌어요" in screen(), f"help alone drew sky 3 in {made} presses", 10)
time.sleep(2.5); shot("sky-03-done")
start(14); tap(find("이은 별자리 보기")); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(21); shot(f"size-{size}")
    w, h = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * w, y * h))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 60 --pct-motion 30 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Byeoljari:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.byeoljari/.ui.MainActivity")
check(lambda: "com.jeiel85.byeoljari/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")
