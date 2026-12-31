package app.halo.core

enum class Template(private val fr: String, private val en: String, private val hintFr: String, private val hintEn: String) {
    GLASS("Verre liquide", "Liquid glass", "Recherche, horloges, boutons rapides et tes apps", "Search, clocks, quick buttons and your apps"),
    MINI("Mini widgets", "Mini widgets", "De petits widgets au-dessus de tes apps", "Small widgets above your apps"),
    INFO("Actu et sport", "News and sports", "La date, l'actualité congolaise, puis le sport", "The date, the news, then sports"),
    HOUR("Grande heure", "Big time", "L'heure en géant, la météo et tes favoris", "Giant time, weather and your favorites"),
    CLASSIC("Classique", "Classic", "Horloge, calendrier, apps clés, puis dossiers", "Clock, calendar, key apps, then folders"),
    ULTRA("Ultra widgets", "Ultra widgets", "Un tableau de bord complet dès l'accueil", "A full dashboard on the home screen"),
    FOCUS("Focus", "Focus", "L'essentiel seulement, le reste dans la bibliothèque", "Only the essentials, the rest in the library"),
    FOLDERS("Tout rangé", "All tidy", "Chaque app dans son dossier, par thème", "Every app in its folder, by theme"),
    GRID("Grille", "Grid", "Toutes les apps, sans widget", "All apps, no widgets");

    val label get() = tr(fr, en)
    val hint get() = tr(hintFr, hintEn)
}

object Categorizer {
    // Ordre important : la première règle qui correspond l'emporte.
    private val rules = listOf(
        Category.COMMUNICATION to "whatsapp|telegram|messag|dialer|contacts|incallui|gmail|email|outlook|signal|viber|skype|zoom|discord|.mms|imo.|truecaller|orca",
        Category.SOCIAL to "facebook|instagram|twitter|tiktok|musically|snapchat|linkedin|pinterest|reddit|threads|bereal",
        Category.MUSIC to "spotify|music|deezer|soundcloud|boomplay|audiomack|shazam|.fmradio|podcast",
        Category.MEDIA to "camera|gallery|photo|youtube|netflix|video|capcut|lightroom|canal|vlc|disney|primevideo|twitch",
        Category.FINANCE to "bank|banque|paypal|wallet|pay.|money|mpesa|airtelmoney|orangemoney|wave.|binance|revolut|finance|spay",
        Category.TRAVEL to "maps|uber|bolt|yango|booking|airbnb|waze|transport|travel|weather|meteo",
        Category.SHOPPING to "amazon|jumia|aliexpress|shein|temu|shop|store.|ebay|alibaba|vending|galaxyapps",
        Category.HEALTH to "health|fitness|strava|sante|workout|fitbit",
        Category.WORK to "docs|sheets|slides|drive|office|notion|calendar|notes|.keep|trello|slack|teams|reminder|pdf|canva|claude|chatgpt|gemini|bard|wps",
        Category.NEWS to "news|kindle|book|bible|coran|quran|medium|flipboard|wattpad",
        Category.GAMES to "game|supercell|king.|gameloft|tencent.ig|freefire|roblox|minecraft",
        Category.TOOLS to "calculator|clock|settings|files|myfiles|chrome|browser|sbrowser|recorder|compass|tools|cleaner|vpn|scanner|flashlight|smartthings|wearable|phonemaster|halo.island",
    ).map { (c, r) -> c to Regex(r.replace(".", "\\."), RegexOption.IGNORE_CASE) }

    /** [system] = ApplicationInfo.category déclarée par l'app (0 jeu, 1 audio, 2 vidéo, 3 image, 4 social, 5 actu, 6 cartes, 7 productivité). */
    fun of(pkg: String, system: Int = -1): Category {
        if (system == 0) return Category.GAMES
        rules.firstOrNull { it.second.containsMatchIn(pkg) }?.let { return it.first }
        return when (system) {
            1 -> Category.MUSIC; 2, 3 -> Category.MEDIA; 4 -> Category.SOCIAL; 5 -> Category.NEWS
            6 -> Category.TRAVEL; 7 -> Category.WORK; else -> Category.OTHER
        }
    }
}

/** Range l'écran d'accueil tout seul à partir des apps installées. */
class Organizer(private val cols: Int = 4, private val rows: Int = 6) {
    private val stars = listOf(
        "whatsapp", "camera", "gallery", "photos", "youtube", "app.halo.island", "instagram", "facebook.katana", "musically", "maps", "gmail", "email",
        "spotify", "music", "telegram", "snapchat", "calendar", "clock", "settings", "chrome", "sbrowser", "netflix", "vending",
        "notes", "calculator", "myfiles", "orca", "linkedin", "drive", "weather", "health"
    )

    private fun rank(a: AppEntry) = stars.indexOfFirst { a.pkg.contains(it) }.let { if (it < 0) stars.size else it }

    fun organize(template: Template, apps: List<AppEntry>, dock: List<String>): HomeLayout {
        val fixedDock = dock.filter { k -> apps.any { it.key == k } }.distinct().take(5)
        val rest = apps.distinctBy { it.key }.filter { it.key !in fixedDock }.sortedWith(compareBy({ rank(it) }, { it.label.lowercase() }))
        val b = Builder()
        val top = ArrayList<AppEntry>(rest); fun take(n: Int) { repeat(minOf(n, top.size)) { b.app(top.removeAt(0).key) } }
        when (template) {
            Template.GLASS -> {
                b.widget(WidgetType.SEARCH); b.widget(WidgetType.CLOCK, "5;"); b.widget(WidgetType.DUO, "0;")
                b.widget(WidgetType.BATTERY, "", 2, 1); b.widget(WidgetType.TOGGLE, "0"); b.widget(WidgetType.TOGGLE, "1"); take(cols * (rows - 4))
                b.newPage(); b.widget(WidgetType.WEATHER); b.widget(WidgetType.NOTE); b.widget(WidgetType.QUOTE, "0"); b.widget(WidgetType.MUSIC)
                b.newPage(); b.folders(top)
            }
            Template.MINI -> {
                b.widget(WidgetType.WEATHER, "", 2, 1); b.widget(WidgetType.BATTERY, "", 2, 1); b.widget(WidgetType.WEEK); take(cols * (rows - 3))
                b.widget(WidgetType.SOUND); b.widget(WidgetType.TOGGLE, "0"); b.widget(WidgetType.TOGGLE, "3")
                b.newPage(); b.widget(WidgetType.SEARCH); b.widget(WidgetType.CLOCK, "7;"); b.widget(WidgetType.PHOTO, "1"); b.folders(top)
            }
            Template.INFO -> {
                b.widget(WidgetType.BIGDATE, "0"); b.widget(WidgetType.NEWS); if (rows > 5) take(cols * (rows - 5))
                b.newPage(); b.widget(WidgetType.SPORT, "0"); b.widget(WidgetType.WEATHER, "", 4, 1); take(cols * (rows - 4).coerceAtLeast(1))
                b.newPage(); b.widget(WidgetType.SEARCH); b.folders(top)
            }
            Template.HOUR -> {
                b.widget(WidgetType.BIGDATE, "1"); b.widget(WidgetType.WEATHER, "", 2, 1); b.widget(WidgetType.BATTERY, "", 2, 1); b.widget(WidgetType.APPS); take(cols * (rows - 4))
                b.newPage(); b.widget(WidgetType.MUSIC); b.widget(WidgetType.COMPASS); b.widget(WidgetType.QUOTE, "0"); b.folders(top)
            }
            Template.CLASSIC -> {
                b.widget(WidgetType.CLOCK); b.widget(WidgetType.CALENDAR)
                val star = rest.take(cols * (rows - 2)); star.forEach { b.app(it.key) }
                b.newPage(); b.widget(WidgetType.SMART); b.folders(rest.drop(star.size))
            }
            Template.ULTRA -> {
                b.widget(WidgetType.SMART); b.widget(WidgetType.BATTERY); b.widget(WidgetType.CALENDAR)
                val star = rest.take(cols * (rows - 4)); star.forEach { b.app(it.key) }
                b.newPage(); b.widget(WidgetType.MUSIC); b.widget(WidgetType.PHOTO); b.widget(WidgetType.SYSTEM)
                b.newPage(); b.widget(WidgetType.CLOCK); b.folders(rest.drop(star.size))
            }
            Template.FOCUS -> {
                b.widget(WidgetType.DIGITAL)
                rest.take(cols * 2).forEachIndexed { i, a -> b.at(AppItem(a.key), i % cols, rows - 2 + i / cols) }
            }
            Template.FOLDERS -> { b.widget(WidgetType.DIGITAL); b.folders(rest) }
            Template.GRID -> rest.forEach { b.app(it.key) }
        }
        return HomeLayout(cols, rows, b.done(), fixedDock)
    }

    private inner class Builder {
        private var layout = HomeLayout(cols, rows, listOf(emptyList()), emptyList())
        private var page = 0
        private var n = 0

        fun newPage() { if (layout.pages[page].isNotEmpty()) { layout = layout.copy(pages = layout.pages + listOf(emptyList())); page = layout.pages.lastIndex } }

        fun at(item: Item, c: Int, r: Int, w: Int = 1, h: Int = 1) {
            layout = layout.copy(pages = layout.pages.mapIndexed { i, p -> if (i == page) p + Placed(item, c, r, w, h) else p })
        }

        private fun add(item: Item, w: Int, h: Int) {
            val spot = layout.firstFree(page, w, h) ?: run { newPage(); layout.firstFree(page, w, h) } ?: return
            at(item, spot.first, spot.second, w, h)
        }

        fun app(key: String) = add(AppItem(key), 1, 1)
        fun widget(t: WidgetType, opt: String = "", w: Int = t.w, h: Int = t.h) = add(WidgetItem("w${n++}_${t.name}", t, opt), w.coerceAtMost(cols), h)
        fun folders(apps: List<AppEntry>) {
            apps.groupBy { it.category }.toSortedMap().forEach { (c, l) ->
                // Un dossier d'une seule app n'aide personne : on la pose directement.
                if (l.size == 1) app(l[0].key) else add(FolderItem("f${n++}_${c.name}", c.label, l.map { it.key }), 1, 1)
            }
        }

        fun done(): List<List<Placed>> = layout.pages.filter { it.isNotEmpty() }.ifEmpty { listOf(emptyList()) }
    }
}

/** Modifications manuelles. Chaque opération rend une nouvelle disposition valide, ou l'originale si impossible. */
object LayoutEditor {
    const val DOCK_MAX = 5

    private fun HomeLayout.edit(page: Int, f: (List<Placed>) -> List<Placed>) =
        copy(pages = pages.mapIndexed { i, p -> if (i == page) f(p) else p })

    fun remove(l: HomeLayout, id: String): HomeLayout =
        l.copy(pages = l.pages.map { p -> p.filter { it.item.id != id } }, dock = l.dock - id)

    /** Retire une app d'un dossier ; un dossier d'une app redevient cette app. */
    fun removeFromFolder(l: HomeLayout, folderId: String, key: String): HomeLayout = l.copy(pages = l.pages.map { p ->
        p.mapNotNull { x ->
            val f = x.item as? FolderItem
            if (f == null || f.id != folderId) x else when (val left = f.apps - key) {
                emptyList<String>() -> null
                else -> if (left.size == 1) x.copy(item = AppItem(left[0])) else x.copy(item = f.copy(apps = left))
            }
        }
    })

    fun drop(l: HomeLayout, item: Item, w: Int, h: Int, page: Int, col: Int, row: Int): HomeLayout {
        var base = remove(l, item.id)
        while (base.pages.size <= page) base = base.copy(pages = base.pages + listOf(emptyList()))
        val c = col.coerceIn(0, l.cols - w); val r = row.coerceIn(0, l.rows - h)
        if (base.fits(page, c, r, w, h)) return base.edit(page) { it + Placed(item, c, r, w, h) }.trim()
        val hit = base.pages[page].firstOrNull { it.covers(c, r) }
        if (item is AppItem && w == 1 && h == 1 && hit != null) {
            val merged: Item? = when (val t = hit.item) {
                is AppItem -> FolderItem("f_${item.key.hashCode()}_${t.key.hashCode()}", tr("Dossier", "Folder"), listOf(t.key, item.key))
                is FolderItem -> t.copy(apps = (t.apps + item.key).distinct())
                else -> null
            }
            if (merged != null) return base.edit(page) { p -> p.map { if (it === hit) it.copy(item = merged) else it } }.trim()
        }
        if (item !is AppItem) return move(l, item, w, h, page, col, row).trim()
        val (fc, fr) = base.nearest(page, w, h, c, r) ?: return l
        return base.edit(page) { it + Placed(item, fc, fr, w, h) }.trim()
    }

    /** Place libre la plus proche de la case voulue. */
    private fun HomeLayout.nearest(page: Int, w: Int, h: Int, c0: Int, r0: Int): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null; var min = Int.MAX_VALUE
        for (r in 0..rows - h) for (c in 0..cols - w) { val q = (c - c0) * (c - c0) + (r - r0) * (r - r0); if (q < min && fits(page, c, r, w, h)) { min = q; best = c to r } }
        return best
    }

    /**
     * Pose un widget exactement où on le veut : les autres s'écartent vers la place la plus proche, les grands
     * d'abord, quitte à pousser de plus petits. Ce qui ne tient plus passe à la page suivante. Garde les pages vides.
     */
    fun move(l: HomeLayout, item: Item, w: Int, h: Int, page: Int, col: Int, row: Int): HomeLayout {
        var cur = remove(l, item.id); while (cur.pages.size <= page) cur = cur.copy(pages = cur.pages + listOf(emptyList()))
        val c = col.coerceIn(0, l.cols - w); val r = row.coerceIn(0, l.rows - h); val wait = ArrayList<Placed>(); val over = ArrayList<Placed>()
        fun put(p: Placed) { val out = cur.pages[page].filter { it.overlaps(p.col, p.row, p.w, p.h) }; wait.addAll(out); cur = cur.edit(page) { q -> q.filter { it !in out } + p } }
        put(Placed(item, c, r, w, h))
        while (wait.isNotEmpty()) {
            val o = wait.maxBy { it.w * it.h }; wait.remove(o)
            val free = cur.nearest(page, o.w, o.h, o.col, o.row)
            if (free != null) { put(o.copy(col = free.first, row = free.second)); continue }
            var best: Placed? = null; var min = Int.MAX_VALUE
            for (y in 0..l.rows - o.h) for (x in 0..l.cols - o.w) {
                val hits = cur.pages[page].filter { it.overlaps(x, y, o.w, o.h) }
                if (hits.any { it.item.id == item.id || it.w * it.h >= o.w * o.h }) continue
                val q = hits.size * 100 + (x - o.col) * (x - o.col) + (y - o.row) * (y - o.row); if (q < min) { min = q; best = o.copy(col = x, row = y) }
            }
            if (best != null) put(best) else over.add(o)
        }
        for (o in over) cur = add(cur, o.item, o.w, o.h, page + 1)
        return cur
    }

    fun toDock(l: HomeLayout, key: String, index: Int): HomeLayout {
        val base = remove(l, key)
        if (base.dock.size >= DOCK_MAX) return l
        return base.copy(dock = base.dock.toMutableList().apply { add(index.coerceIn(0, size), key) }).trim()
    }

    /** Ajoute au premier emplacement libre, en créant une page si besoin. */
    fun add(l: HomeLayout, item: Item, w: Int, h: Int, fromPage: Int = 0): HomeLayout {
        if (w > l.cols || h > l.rows) return l
        for (p in fromPage.coerceAtLeast(0) until l.pages.size) l.firstFree(p, w, h)?.let { (c, r) -> return l.edit(p) { it + Placed(item, c, r, w, h) } }
        return l.copy(pages = l.pages + listOf(listOf(Placed(item, 0, 0, w, h))))
    }

    fun update(l: HomeLayout, item: Item) = l.copy(pages = l.pages.map { p -> p.map { if (it.item.id == item.id) it.copy(item = item) else it } })

    /** Change la taille sur place ; ce qui gêne part vers la première place libre, rien n'est perdu. */
    fun resize(l: HomeLayout, id: String, w: Int, h: Int): HomeLayout {
        val (pg, p) = l.find(id) ?: return l
        val nw = w.coerceIn(1, l.cols - p.col); val nh = h.coerceIn(1, l.rows - p.row)
        if (nw == p.w && nh == p.h) return l
        val out = l.pages[pg].filter { it.item.id != id && it.overlaps(p.col, p.row, nw, nh) }
        var next = l.edit(pg) { q -> q.filter { it !in out }.map { if (it.item.id == id) it.copy(w = nw, h = nh) else it } }
        for (o in out) next = add(next, o.item, o.w, o.h, pg)
        return next
    }

    fun renameFolder(l: HomeLayout, id: String, name: String) = l.copy(pages = l.pages.map { p ->
        p.map { x -> (x.item as? FolderItem)?.takeIf { it.id == id }?.let { x.copy(item = it.copy(name = LayoutCodec.clean(name).ifEmpty { tr("Dossier", "Folder") })) } ?: x }
    })

    /** Apps désinstallées : retirées. Les nouvelles vont dans la bibliothèque, sans bousculer l'écran. */
    fun prune(l: HomeLayout, installed: Set<String>): HomeLayout {
        if (l.allKeys().all { it in installed }) return l
        return l.copy(dock = l.dock.filter { it in installed }, pages = l.pages.map { p ->
            p.mapNotNull { x ->
                when (val i = x.item) {
                    is AppItem -> x.takeIf { i.key in installed }
                    is FolderItem -> i.apps.filter { it in installed }.let { left ->
                        when (left.size) { 0 -> null; 1 -> x.copy(item = AppItem(left[0])); else -> x.copy(item = i.copy(apps = left)) }
                    }
                    else -> x
                }
            }
        }).trim()
    }

    private fun HomeLayout.trim() = copy(pages = pages.filter { it.isNotEmpty() }.ifEmpty { listOf(emptyList()) })
}
