package app.halo.core

enum class Category(val fr: String, val en: String) {
    COMMUNICATION("Messages", "Messages"), SOCIAL("Réseaux", "Social"), MEDIA("Photo & vidéo", "Photo & video"), MUSIC("Musique", "Music"), GAMES("Jeux", "Games"),
    WORK("Productivité", "Productivity"), FINANCE("Finances", "Finance"), TRAVEL("Voyages", "Travel"), SHOPPING("Achats", "Shopping"), HEALTH("Santé", "Health"),
    NEWS("Lecture", "Reading"), TOOLS("Utilitaires", "Utilities"), OTHER("Autres", "Other");

    val label get() = tr(fr, en)

    companion object {
        /** Un dossier rangé par Halo suit la langue de l'app ; un nom choisi à la main ne change jamais. */
        fun folder(name: String) = if (name == "Dossier" || name == "Folder") tr("Dossier", "Folder") else entries.firstOrNull { it.fr == name || it.en == name }?.label ?: name
    }
}

data class AppEntry(val key: String, val pkg: String, val label: String, val category: Category)

enum class WidgetType(val fr: String, val en: String, val w: Int, val h: Int) {
    CLOCK("Horloge", "Clock", 2, 2), DIGITAL("Heure & date", "Time & date", 4, 2), CALENDAR("Calendrier", "Calendar", 2, 2), BATTERY("Batteries", "Batteries", 2, 2),
    SMART("Ma journée", "My day", 4, 2), MUSIC("Musique", "Music", 4, 2), PHOTO("Photo", "Photo", 2, 2), SYSTEM("Mémoire", "Memory", 2, 2),
    CITIES("Heures du monde", "World clock", 4, 2), SEARCH("Recherche Google", "Google Search", 4, 1),
    DUO("Deux villes", "Two cities", 2, 2),
    BIGDATE("Grande date", "Big date", 4, 2), WEEK("Semaine", "Week", 4, 1), WEATHER("Météo", "Weather", 4, 2), NEWS("Actualité", "News", 4, 3), SPORT("Sport", "Sports", 4, 3),
    TOGGLE("Bouton rapide", "Quick button", 1, 1), SOUND("Son", "Sound", 2, 1), APPS("Mes apps", "My apps", 4, 1), NOTE("Note", "Note", 2, 2), QUOTE("Phrase", "Quote", 2, 2), COMPASS("Boussole", "Compass", 2, 2);

    val label get() = tr(fr, en)
    /** Ces widgets lisent des informations publiques sur Internet. */
    val online get() = this == WEATHER || this == NEWS || this == SPORT
    /** Largeur minimale, en cases. */
    val least get() = if (this == TOGGLE) 1 else 2

    /** Widgets d'heure : style et villes au choix. */
    val timed get() = this == CLOCK || this == DIGITAL || this == CITIES || this == DUO
}

sealed interface Item { val id: String }
data class AppItem(val key: String) : Item { override val id get() = key }
data class FolderItem(override val id: String, val name: String, val apps: List<String>) : Item
/** [opt] : réglage propre au widget (voir [ClockOpt]), vide par défaut. */
data class WidgetItem(override val id: String, val type: WidgetType, val opt: String = "") : Item
/** Widget d'une autre app (météo Samsung, etc.) hébergé par Android. */
data class HostedItem(val widgetId: Int) : Item { override val id get() = "h$widgetId" }

data class Placed(val item: Item, val col: Int, val row: Int, val w: Int = 1, val h: Int = 1) {
    fun covers(c: Int, r: Int) = c in col until col + w && r in row until row + h
    fun overlaps(c: Int, r: Int, ow: Int, oh: Int) = col < c + ow && c < col + w && row < r + oh && r < row + h
}

data class HomeLayout(val cols: Int, val rows: Int, val pages: List<List<Placed>>, val dock: List<String>) {
    fun fits(page: Int, c: Int, r: Int, w: Int, h: Int, ignore: String? = null): Boolean =
        c >= 0 && r >= 0 && c + w <= cols && r + h <= rows &&
            pages.getOrNull(page).orEmpty().none { it.item.id != ignore && it.overlaps(c, r, w, h) }

    fun firstFree(page: Int, w: Int = 1, h: Int = 1): Pair<Int, Int>? {
        for (r in 0..rows - h) for (c in 0..cols - w) if (fits(page, c, r, w, h)) return c to r
        return null
    }

    fun find(id: String): Pair<Int, Placed>? {
        pages.forEachIndexed { i, p -> p.firstOrNull { it.item.id == id }?.let { return i to it } }
        return null
    }

    fun allKeys(): Set<String> = buildSet {
        addAll(dock)
        pages.flatten().forEach { when (val i = it.item) { is AppItem -> add(i.key); is FolderItem -> addAll(i.apps); else -> {} } }
    }
}

/** Sérialisation compacte en texte, lisible et tolérante aux lignes abîmées. */
object LayoutCodec {
    fun encode(l: HomeLayout): String = buildString {
        append("L|${l.cols}|${l.rows}\n")
        l.dock.forEach { append("D|$it\n") }
        l.pages.forEach { page ->
            append("P\n")
            page.forEach { p ->
                val pos = "${p.col}|${p.row}|${p.w}|${p.h}"
                when (val i = p.item) {
                    is AppItem -> append("A|$pos|${i.key}\n")
                    is FolderItem -> append("F|$pos|${i.id}|${clean(i.name)}|${i.apps.joinToString(",")}\n")
                    is WidgetItem -> append("W|$pos|${i.id}|${i.type.name}${if (i.opt.isEmpty()) "" else "|" + clean(i.opt)}\n")
                    is HostedItem -> append("H|$pos|${i.widgetId}\n")
                }
            }
        }
    }

    fun clean(name: String) = name.replace('|', ' ').replace('\n', ' ').trim()

    fun decode(text: String): HomeLayout? {
        var cols = 0; var rows = 0
        val dock = ArrayList<String>()
        val pages = ArrayList<MutableList<Placed>>()
        for (line in text.lineSequence()) runCatching {
            val f = line.split('|')
            when (f[0]) {
                "L" -> { cols = f[1].toInt(); rows = f[2].toInt() }
                "D" -> dock.add(f[1])
                "P" -> pages.add(ArrayList())
                "A", "F", "W", "H" -> {
                    val item: Item = when (f[0]) {
                        "A" -> AppItem(f[5])
                        "F" -> FolderItem(f[5], f[6], f[7].split(',').filter { it.isNotEmpty() })
                        "W" -> WidgetItem(f[5], WidgetType.valueOf(f[6]), f.getOrNull(7).orEmpty())
                        else -> HostedItem(f[5].toInt())
                    }
                    val p = Placed(item, f[1].toInt(), f[2].toInt(), f[3].toInt(), f[4].toInt())
                    val page = pages.last()
                    if (p.col >= 0 && p.row >= 0 && p.col + p.w <= cols && p.row + p.h <= rows &&
                        page.none { it.overlaps(p.col, p.row, p.w, p.h) }) page.add(p)
                }
            }
        }
        return if (cols in 3..8 && rows in 3..12 && pages.isNotEmpty()) HomeLayout(cols, rows, pages, dock) else null
    }
}
