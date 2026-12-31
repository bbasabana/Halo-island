package app.halo.home

import android.app.ActivityManager
import android.app.AlarmManager
import android.content.Context
import android.graphics.*
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.text.format.DateFormat
import app.halo.Halo
import app.halo.Prefs
import app.halo.R
import app.halo.core.*
import app.halo.island.MediaInfo
import app.halo.ui.*
import app.halo.wallpaper.Photos
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Dessine les widgets Halo : sur l'accueil, dans les aperçus et dans les widgets One UI. */
class WidgetPainter(private val ctx: Context, private val ink: Ink = Ink(ctx)) {
    private val d = ink.d
    private val grad = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    val glass = Glass(ink); val more = MoreWidgets(ctx, ink, glass)
    private var mem = 0f; private var disk = 0f; private var statsAt = 0L; private var alarm: String? = null

    private fun stats() {
        val now = System.currentTimeMillis(); if (now - statsAt < 60_000) return; statsAt = now
        val mi = ActivityManager.MemoryInfo(); ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(mi); mem = 1f - mi.availMem / mi.totalMem.toFloat()
        val fs = StatFs(Environment.getDataDirectory().path); disk = 1f - fs.availableBytes / fs.totalBytes.toFloat()
        alarm = ctx.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.let { DateFormat.getTimeFormat(ctx).format(it) }
    }

    fun battery() = ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
    private fun charging() = ctx.getSystemService(BatteryManager::class.java).isCharging

    /** Carte ordinaire : en verre, ou à sa couleur si le style « Couleur » est choisi. */
    private fun card(c: Canvas, b: RectF, top: Int, bottom: Int) { if (glass.on) glass.card(c, b) else solid(c, b, top, bottom) }
    private fun solid(c: Canvas, b: RectF, top: Int, bottom: Int) {
        grad.shader = LinearGradient(0f, b.top, 0f, b.bottom, top, bottom, Shader.TileMode.CLAMP)
        Ink.squircle(path, b.left, b.top, b.right, b.bottom, glass.radius(b)); c.drawPath(path, grad)
    }

    /** [k] : échelle du contenu, 1 pour une case de 2 colonnes d'environ 165 dp. */
    fun draw(c: Canvas, t: WidgetType, b: RectF, opt: String = "", id: String = "") {
        val now = System.currentTimeMillis(); val cal = Calendar.getInstance()
        val k = minOf(b.height() / d / 165f, b.width() / d / (if (t.w == 4) 340f else 160f)).coerceIn(0.2f, 1.7f); val u = d * k
        val cx = b.centerX(); val cy = b.centerY(); val l = b.left + 16 * u; val r = b.right - 16 * u
        stats()
        when (t) {
            WidgetType.CLOCK -> clock(c, b, ClockOpt.decode(opt), now, u, k)
            WidgetType.CITIES -> cities(c, b, ClockOpt.decode(opt), now, u, k)
            WidgetType.DUO -> ClockOpt.decode(opt).let { rows(c, b, Cities.duo(it.cities), it.style, now, u, k) }
            WidgetType.SEARCH -> more.search(c, b)
            WidgetType.BIGDATE -> hm(cal).let { (h, m) -> more.bigDate(c, b, opt.toIntOrNull() ?: 0, h, m) }
            WidgetType.WEEK -> more.week(c, b)
            WidgetType.WEATHER -> more.weather(c, b, opt)
            WidgetType.NEWS -> more.news(c, b, opt, id)
            WidgetType.SPORT -> more.sport(c, b, opt, id)
            WidgetType.TOGGLE -> more.toggle(c, b, opt.toIntOrNull() ?: 0)
            WidgetType.SOUND -> more.sound(c, b)
            WidgetType.APPS -> more.apps(c, b, opt)
            WidgetType.NOTE -> more.note(c, b, id)
            WidgetType.QUOTE -> more.quote(c, b, opt.toIntOrNull() ?: 0)
            WidgetType.COMPASS -> more.compass(c, b)
            WidgetType.DIGITAL -> {
                // Sans réglage propre, même style que l'écran verrouillé.
                val o = ClockOpt.decode(opt); val s = if (opt.isEmpty()) Prefs.clockStyle else o.style; val city = o.cities.firstOrNull()?.let(Cities::of)
                ClockFace.draw(c, ink, cx, b.top + 6 * u, minOf(b.width(), b.height() * (if (s == 2) 0.98f else 2f)), s, Prefs.clockColor, now, DateFormat.is24HourFormat(ctx), city?.let { TimeZone.getTimeZone(it.zone) }, city?.label.orEmpty())
            }
            WidgetType.CALENDAR -> calendar(c, b, cal, u, k)
            WidgetType.BATTERY -> if (more.isStrip(b)) more.batteryStrip(c, b, battery(), charging()) else {
                card(c, b, 0xFF14261A.toInt(), 0xFF0A0F0B.toInt())
                val p = battery(); val col = if (p <= 20 && !charging()) Tint.RED else if (glass.on && !charging()) glass.accent else Tint.GREEN; val rad = minOf(b.width(), b.height()) * 0.3f
                ink.ring(c, cx, cy - 8 * u, rad, 11 * u, p / 100f, col, col.fade(0.18f))
                ink.text(c, "$p", cx, cy - 8 * u, 32f * k, Tint.WHITE, Fonts.bold, 1)
                if (charging()) { ink.circle(c, cx, cy - 8 * u - rad, 11 * u, 0xFF14261A.toInt()); ink.icon(c, R.drawable.ic_bolt, cx, cy - 8 * u - rad, 18 * u, Tint.GREEN) }
                ink.text(c, if (charging()) tr("En charge", "Charging") else tr("Batterie", "Battery"), cx, b.bottom - 17 * u, 12.5f * k, glass.soft, Fonts.medium, 1)
            }
            WidgetType.SMART -> {
                card(c, b, 0xFF27345C.toInt(), 0xFF12162B.toInt())
                val h = cal[Calendar.HOUR_OF_DAY]; val hello = when { h < 5 -> tr("Bonne nuit", "Good night"); h < 18 -> tr("Bonjour", "Good morning"); else -> tr("Bonsoir", "Good evening") }
                ink.text(c, hello, l, b.top + 28 * u, 24f * k, Tint.WHITE, Fonts.bold)
                ink.text(c, ClockFace.date(now), l, b.top + 54 * u, 14.5f * k, 0xFFB9C3E6.toInt(), Fonts.medium, 0, r - l)
                val rows = listOf(R.drawable.ic_alarm to (alarm?.let { tr("Réveil à $it", "Alarm at $it") } ?: tr("Aucun réveil prévu", "No alarm set")),
                    R.drawable.ic_notifications to Halo.notes.size.let { if (it == 0) tr("Aucune notification", "No notifications") else if (it == 1) "1 notification" else "$it notifications" },
                    R.drawable.ic_bolt to tr("Batterie à ${battery()} %", "Battery at ${battery()}%"))
                rows.forEachIndexed { i, (ic, s) -> val gap = ((b.height() / u - 104) / 3).coerceIn(25f, 32f); val y = b.bottom - (24 + (2 - i) * gap) * u; ink.icon(c, ic, l + 9 * u, y, 19 * u, 0xFF9FB2FF.toInt()); ink.text(c, s, l + 28 * u, y, 14.5f * k, Tint.WHITE, Fonts.medium, 0, r - l - 28 * u) }
            }
            WidgetType.MUSIC -> music(c, b, u, k)
            WidgetType.PHOTO -> more.photo(c, b, opt.toIntOrNull() ?: 0)
            WidgetType.SYSTEM -> {
                card(c, b, 0xFF2A2233.toInt(), 0xFF110E16.toInt())
                listOf(Triple(tr("Mémoire", "Memory"), mem, 0xFFBF8CFF.toInt()), Triple(tr("Stockage", "Storage"), disk, 0xFF64D2FF.toInt())).forEachIndexed { i, (n, v, col) ->
                    val y = b.top + b.height() * (0.29f + 0.42f * i)
                    ink.ring(c, l + 22 * u, y, 19 * u, 7 * u, v, col, col.fade(0.2f))
                    ink.text(c, tr("${(v * 100).toInt()} %", "${(v * 100).toInt()}%"), l + 54 * u, y - 9 * u, 18f * k, Tint.WHITE, Fonts.bold); ink.text(c, n, l + 54 * u, y + 11 * u, 12f * k, glass.soft, Fonts.medium)
                }
            }
        }
    }

    private fun cal(zone: String?, now: Long) = Calendar.getInstance(zone?.let(TimeZone::getTimeZone) ?: TimeZone.getDefault()).apply { timeInMillis = now }
    private fun hm(cal: Calendar): Pair<String, String> { val h24 = DateFormat.is24HourFormat(ctx); val m = "%02d".format(cal[Calendar.MINUTE]); return (if (h24) "%02d".format(cal[Calendar.HOUR_OF_DAY]) else "${(cal[Calendar.HOUR] + 11) % 12 + 1}") to m }

    /** Horloge carrée : aiguilles ou chiffres, ici ou dans une autre ville. */
    private fun clock(c: Canvas, b: RectF, o: ClockOpt, now: Long, u: Float, k: Float) {
        val city = o.cities.firstOrNull()?.let(Cities::of); val cal = cal(city?.zone, now); val cx = b.centerX(); val side = minOf(b.width(), b.height())
        val light = o.style == 1; val fg = if (light) Color.BLACK else Tint.WHITE
        if (o.style >= 5) {
            val (h, m) = hm(cal); val place = city?.label.orEmpty(); val loc = Lang.locale
            fun word(f: Int) = cal.getDisplayName(f, Calendar.SHORT, loc).orEmpty().trimEnd('.').uppercase()
            when (o.style) { 5 -> more.roller(c, b, h, cal[Calendar.MINUTE], place); 6 -> more.mono(c, b, listOf(word(Calendar.DAY_OF_WEEK), "${cal[Calendar.DAY_OF_MONTH]} ${word(Calendar.MONTH)}", "$h:$m", place.ifEmpty { tr("SEM ${cal[Calendar.WEEK_OF_YEAR]}", "WEEK ${cal[Calendar.WEEK_OF_YEAR]}") }.uppercase())); else -> more.stacked(c, b, h, m, place) }
            return
        }
        when (o.style) { 1 -> solid(c, b, 0xFFF7F7FA.toInt(), 0xFFDCDCE3.toInt()); 3 -> solid(c, b, 0xFFFF8A5C.toInt(), 0xFFB8408F.toInt()); 4 -> solid(c, b, 0x59000000, 0x40000000); else -> card(c, b, 0xFF1C1C1E.toInt(), 0xFF0B0B0C.toInt()) }
        if (o.style <= 1) {
            val foot = if (city == null) 0f else 22 * u; val r = (minOf(b.width(), b.height() - foot) / 2 - 12 * u)
            ClockFace.analog(c, ink, cx, b.centerY() - foot / 2, r, fg, cal, true)
            if (city != null) ink.text(c, city.label, cx, b.bottom - 17 * u, 13f * k, fg, Fonts.semibold, 1, b.width() - 20 * u)
        } else {
            // Un seul bloc centré, quelle que soit la hauteur de la case.
            val (h, m) = hm(cal); val s = side / d * 0.3f; val cy = b.centerY()
            ink.text(c, city?.label ?: ClockFace.weekday(now), cx, cy - side * 0.27f, 14.5f * k, fg.fade(0.85f), Fonts.semibold, 1, b.width() - 20 * u)
            ink.text(c, "$h:$m", cx, cy, s, fg, Fonts.bold, 1, b.width() - 12 * u)
            ink.text(c, city?.let { Cities.gap(it.zone, now) } ?: ClockFace.short(now), cx, cy + side * 0.26f, 13.5f * k, fg.fade(0.75f), Fonts.medium, 1, b.width() - 20 * u)
        }
    }

    private fun cities(c: Canvas, b: RectF, o: ClockOpt, now: Long, u: Float, k: Float) {
        val list = o.cities.mapNotNull(Cities::of).ifEmpty { listOf(Cities.local(), City("Paris", "Europe/Paris"), City("New York", "America/New_York"), City("Dubaï", "Asia/Dubai")).distinctBy { it.name } }.take(4)
        if (o.style >= 1) { rows(c, b, list, o.style - 1, now, u, k); return }
        card(c, b, 0xFF1C1C1E.toInt(), 0xFF0E0E10.toInt())
        val cw = (b.width() - 16 * u) / list.size; val r = minOf(cw / 2 - 5 * u, b.height() * 0.27f, 46 * u)
        // Cadran et textes forment un bloc centré.
        val top = b.centerY() - (2 * r + 62 * u) / 2
        list.forEachIndexed { i, city ->
            val x = b.left + 8 * u + cw * (i + 0.5f); val y = top + r; val z = cal(city.zone, now); val day = Cities.phase(z[Calendar.HOUR_OF_DAY]) in 1..2; val (h, m) = hm(z)
            // Cadran clair le jour, bleu nuit le soir.
            ink.circle(c, x, y, r, if (day) 0xFFF2F2F7.toInt() else 0xFF2B2F63.toInt()); ClockFace.analog(c, ink, x, y, r * 0.94f, if (day) Color.BLACK else Tint.WHITE, z, false)
            ink.text(c, city.label, x, y + r + 17 * u, 13f * k, Tint.WHITE, Fonts.semibold, 1, cw - 4 * u)
            ink.text(c, "$h:$m", x, y + r + 36 * u, 15f * k, Tint.WHITE, Fonts.bold, 1, cw - 4 * u)
            ink.text(c, Cities.gap(city.zone, now), x, y + r + 54 * u, 11f * k, 0xFFAEAEB2.toInt(), Fonts.medium, 1, cw - 4 * u)
        }
    }

    /** Une ligne par ville dans un seul bloc, avec un fin trait entre elles ; la deuxième heure prend une autre couleur. */
    private fun rows(c: Canvas, b: RectF, list: List<City>, style: Int, now: Long, u: Float, k: Float) {
        val dark = style == 4; val fg = if (dark) 0xFF141417.toInt() else Tint.WHITE
        fun phase(z: City) = Cities.phase(cal(z.zone, now)[Calendar.HOUR_OF_DAY])
        val second = when (style) { 2 -> 0xFFFFE1B0.toInt(); 3 -> 0xFFB5E6FF.toInt(); 4 -> mixBlack(glass.accent, 0.72f); 5 -> 0xFFFFE9A8.toInt(); else -> glass.accent }
        when (style) {
            1 -> solid(c, b, 0xFF202024.toInt(), 0xFF0B0B0D.toInt()); 2 -> solid(c, b, 0xFFEE6340.toInt(), 0xFFB92A62.toInt()); 3 -> solid(c, b, 0xFF1D7FCB.toInt(), 0xFF123C86.toInt()); 4 -> solid(c, b, 0xFFF8F8FB.toInt(), 0xFFE2E2E9.toInt())
            // Le ciel de chaque ville, fondu de l'une à l'autre.
            5 -> { grad.shader = LinearGradient(0f, b.top, 0f, b.bottom, SKY[phase(list.first())], SKY[phase(list.last())].let { if (it == SKY[phase(list.first())]) mixBlack(it, 0.6f) else it }, Shader.TileMode.CLAMP); Ink.squircle(path, b.left, b.top, b.right, b.bottom, glass.radius(b)); c.drawPath(path, grad) }
            else -> card(c, b, 0xFF1C1C1E.toInt(), 0xFF0E0E10.toInt())
        }
        val pad = if (list.size > 2) 7 * u else 0f; val rh = (b.height() - 2 * pad) / list.size; val l = b.left + 17 * u; val r = b.right - 17 * u
        list.forEachIndexed { i, city ->
            val z = cal(city.zone, now); val (h, m) = hm(z); val t = b.top + pad + i * rh; val col = if (i % 2 == 1) second else fg; val sky = if (Cities.phase(z[Calendar.HOUR_OF_DAY]) in 1..2) R.drawable.ic_wb_sunny else R.drawable.ic_bedtime
            val gap = Cities.gap(city.zone, now); val same = gap == tr("Même heure", "Same time"); val quiet = fg.fade(0.75f)
            if (i > 0) { ink.paint.shader = null; ink.paint.color = fg.fade(0.24f); c.drawRect(l, t - 0.5f * d, r, t + 0.5f * d, ink.paint) }
            if (b.width() > rh * 2.6f) {
                val s = minOf(rh / d * 0.5f, 44f * k); val w = ink.text(c, "$h:$m", r, t + rh / 2, s, col, Fonts.bold, 2); val q = minOf(rh * 0.32f, 21 * u)
                ink.icon(c, sky, r - w - 11 * u - q / 2, t + rh / 2, q, quiet); val max = r - w - q - 22 * u - l; val n1 = minOf(18f * k, rh / d * 0.32f); val n2 = minOf(12.5f * k, rh / d * 0.23f)
                ink.text(c, city.label, l, t + rh / 2 - n1 * d * 0.56f, n1, fg, Fonts.bold, 0, max)
                ink.text(c, Cities.day(city.zone, now) + if (same) "" else " · $gap", l, t + rh / 2 + n2 * d * 0.95f, n2, quiet, Fonts.medium, 0, max)
            } else {
                // Les deux moitiés respirent autant : le contenu se rapproche du trait.
                val shift = if (i == 0) rh * 0.03f else if (i == list.lastIndex) -rh * 0.03f else 0f; val y1 = t + rh * 0.27f + shift; val y2 = t + rh * 0.66f + shift
                val w = if (same) 0f else ink.text(c, gap, r, y1, 12.5f * k, quiet, Fonts.semibold, 2); val room = r - l - w - 28 * u; val nw = ink.text(c, city.label, l, y1, 14.5f * k * (room / ink.measure(city.label, 14.5f * k, Fonts.semibold)).coerceIn(0.76f, 1f), fg, Fonts.semibold, 0, room); ink.icon(c, sky, l + nw + 13 * u, y1, 15 * u, quiet)
                ink.text(c, "$h:$m", l - 1 * u, y2, minOf(rh / d * 0.46f, b.width() / d * 0.28f), col, Fonts.bold)
            }
        }
    }

    private fun calendar(c: Canvas, b: RectF, cal: Calendar, u: Float, k: Float) {
        card(c, b, 0xFF1C1C1E.toInt(), 0xFF111112.toInt())
        val today = cal[Calendar.DAY_OF_MONTH]; val first = cal.firstDayOfWeek
        ink.text(c, cal.getDisplayName(Calendar.MONTH, Calendar.LONG_STANDALONE, Lang.locale).orEmpty().uppercase(), b.left + 16 * u, b.top + 20 * u, 12f * k, Tint.RED, Fonts.bold)
        val m = (cal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }; val lead = (m[Calendar.DAY_OF_WEEK] - first + 7) % 7
        val cw = (b.width() - 20 * u) / 7; val x0 = b.left + 10 * u + cw / 2; val weeks = (lead + m.getActualMaximum(Calendar.DAY_OF_MONTH) + 6) / 7; val rh = (b.height() - 56 * u) / weeks
        val names = java.text.DateFormatSymbols.getInstance(Lang.locale).shortWeekdays
        for (i in 0 until 7) ink.text(c, names[(first - 1 + i) % 7 + 1].take(1).uppercase(), x0 + i * cw, b.top + 38 * u, 9f * k, glass.soft, Fonts.semibold, 1)
        for (day in 1..m.getActualMaximum(Calendar.DAY_OF_MONTH)) {
            val i = lead + day - 1; val x = x0 + i % 7 * cw; val y = b.top + 46 * u + rh * (i / 7 + 0.5f)
            if (day == today) ink.circle(c, x, y, minOf(cw, rh) * 0.52f, Tint.RED)
            ink.text(c, "$day", x, y, 10.5f * k, if (day == today || i % 7 < 5) Tint.WHITE else glass.soft, if (day == today) Fonts.bold else Fonts.medium, 1)
        }
    }

    private fun music(c: Canvas, b: RectF, u: Float, k: Float) {
        if (more.isStrip(b)) { musicStrip(c, more.strip(b)); return }
        val m = Halo.media; val accent = m?.accent?.takeIf { it != 0 && it != Tint.WHITE } ?: 0xFF8E5BD6.toInt()
        if (glass.on) glass.card(c, b) else solid(c, b, mixBlack(accent, 0.45f), mixBlack(accent, 0.16f))
        val s = b.height() - 32 * u; val x = b.left + 16 * u; val y = b.top + 16 * u; val art = m?.art as? Bitmap
        if (art != null) ink.image(c, art, x, y, x + s, y + s, 16 * u) else { ink.round(c, x, y, x + s, y + s, 16 * u, 0x26FFFFFF); ink.icon(c, R.drawable.ic_music_note, x + s / 2, y + s / 2, 44 * u, Tint.WHITE) }
        val tx = x + s + 16 * u; val w = b.right - 14 * u - tx
        ink.text(c, m?.title ?: tr("Aucune lecture", "Nothing playing"), tx, y + 24 * u, 17f * k, Tint.WHITE, Fonts.bold, 0, w)
        ink.text(c, m?.text ?: tr("Lance ta musique", "Play some music"), tx, y + 48 * u, 13.5f * k, 0xCCFFFFFF.toInt(), Fonts.regular, 0, w)
        controls(b).getOrNull(1)?.let { ink.circle(c, it.centerX(), it.centerY(), 24 * u, glass.accent) }
        controls(b).forEachIndexed { i, r -> ink.icon(c, when (i) { 0 -> R.drawable.ic_skip_previous; 2 -> R.drawable.ic_skip_next; else -> if ((m?.payload as? MediaInfo)?.playing == true) R.drawable.ic_pause else R.drawable.ic_play_arrow }, r.centerX(), r.centerY(), (if (i == 1) 30 else 32) * u, if (i == 1) glass.onAccent() else Tint.WHITE) }
    }

    private fun musicStrip(c: Canvas, b: RectF) {
        glass.card(c, b, b.height() / 2); val m = Halo.media; val r = b.height() / 2 - 10 * d; val x = b.left + b.height() / 2; val art = m?.art as? Bitmap; val z = controls(b)
        if (art != null) ink.image(c, art, x - r, b.centerY() - r, x + r, b.centerY() + r, r) else { ink.circle(c, x, b.centerY(), r, 0x33FFFFFF); ink.icon(c, R.drawable.ic_music_note, x, b.centerY(), r, Tint.WHITE) }
        val tx = x + r + 12 * d; val w = z[0].left - tx
        ink.text(c, m?.title ?: tr("Aucune lecture", "Nothing playing"), tx, b.centerY() - 9 * d, 14.5f, Tint.WHITE, Fonts.bold, 0, w); ink.text(c, m?.text ?: tr("Lance ta musique", "Play some music"), tx, b.centerY() + 10 * d, 12f, glass.soft, Fonts.medium, 0, w)
        ink.circle(c, z[1].centerX(), b.centerY(), 19 * d, glass.accent)
        z.forEachIndexed { i, q -> ink.icon(c, when (i) { 0 -> R.drawable.ic_skip_previous; 2 -> R.drawable.ic_skip_next; else -> if ((m?.payload as? MediaInfo)?.playing == true) R.drawable.ic_pause else R.drawable.ic_play_arrow }, q.centerX(), b.centerY(), 25 * d, if (i == 1) glass.onAccent() else Tint.WHITE) }
    }

    /** Zones tactiles du widget musique. */
    fun controls(b: RectF): List<RectF> {
        if (more.isStrip(b)) { val s = more.strip(b); val w = 44 * d; return (0..2).map { RectF(s.right - 14 * d - (3 - it) * w, s.top, s.right - 14 * d - (2 - it) * w, s.bottom) } }
        val u = d * minOf(b.height() / d / 165f, b.width() / d / 340f); val tx = b.left + b.height(); val w = (b.right - 14 * u - tx) / 3; val y = b.bottom - 42 * u
        return (0..2).map { RectF(tx + it * w, y - 28 * u, tx + (it + 1) * w, y + 28 * u) }
    }

    private fun mixBlack(c: Int, k: Float) = Color.rgb((Color.red(c) * k).toInt(), (Color.green(c) * k).toInt(), (Color.blue(c) * k).toInt())

    companion object {
        val ROW_NAMES get() = listOf(tr("Verre", "Glass"), tr("Nuit", "Night"), tr("Corail", "Coral"), tr("Océan", "Ocean"), tr("Blanc", "White"), tr("Jour et nuit", "Day and night"))
        private val SKY = intArrayOf(0xFF262B66.toInt(), 0xFFE58A5E.toInt(), 0xFF2A83CF.toInt(), 0xFFB9476B.toInt())
    }
}
