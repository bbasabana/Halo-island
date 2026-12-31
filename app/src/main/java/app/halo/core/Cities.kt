package app.halo.core

import java.util.TimeZone

/** Ville et fuseau horaire. Les noms français couvrent les plus demandées, Android fournit le reste. */
data class City(val name: String, val zone: String, val lat: Double = 0.0, val lon: Double = 0.0, val land: String = "") {
    /** Nom affiché. [name] reste la clé enregistrée, quelle que soit la langue. */
    val label get() = if (Lang.english) ENGLISH[name] ?: name else name

    private companion object {
        val ENGLISH = "Dar es Salam=Dar es Salaam,Le Cap=Cape Town,Alger=Algiers,Le Caire=Cairo,Addis-Abeba=Addis Ababa,Bruxelles=Brussels,Genève=Geneva,Londres=London,Lisbonne=Lisbon,Athènes=Athens,Moscou=Moscow,Kiev=Kyiv,Montréal=Montreal,Mexico=Mexico City,Dubaï=Dubai,Riyad=Riyadh,Beyrouth=Beirut,Jérusalem=Jerusalem,Téhéran=Tehran,Singapour=Singapore,Pékin=Beijing,Canton=Guangzhou,Séoul=Seoul"
            .split(',').associate { it.substringBefore('=') to it.substringAfter('=') }
    }
}

object Cities {
    private val known = ("Kinshasa=Africa/Kinshasa,Lubumbashi=Africa/Lubumbashi,Goma=Africa/Lubumbashi,Bukavu=Africa/Lubumbashi,Kisangani=Africa/Lubumbashi,Mbuji-Mayi=Africa/Lubumbashi,Matadi=Africa/Kinshasa," +
        "Brazzaville=Africa/Brazzaville,Luanda=Africa/Luanda,Libreville=Africa/Libreville,Douala=Africa/Douala,Yaoundé=Africa/Douala,Bangui=Africa/Bangui,Kigali=Africa/Kigali,Bujumbura=Africa/Bujumbura,Kampala=Africa/Kampala,Nairobi=Africa/Nairobi," +
        "Dar es Salam=Africa/Dar_es_Salaam,Lusaka=Africa/Lusaka,Johannesburg=Africa/Johannesburg,Le Cap=Africa/Johannesburg,Lagos=Africa/Lagos,Abidjan=Africa/Abidjan,Dakar=Africa/Dakar,Accra=Africa/Accra,Bamako=Africa/Bamako,Cotonou=Africa/Porto-Novo,Lomé=Africa/Lome," +
        "Ouagadougou=Africa/Ouagadougou,Niamey=Africa/Niamey,Conakry=Africa/Conakry,Casablanca=Africa/Casablanca,Alger=Africa/Algiers,Tunis=Africa/Tunis,Le Caire=Africa/Cairo,Addis-Abeba=Africa/Addis_Ababa,Antananarivo=Indian/Antananarivo," +
        "Paris=Europe/Paris,Bruxelles=Europe/Brussels,Genève=Europe/Zurich,Londres=Europe/London,Berlin=Europe/Berlin,Madrid=Europe/Madrid,Lisbonne=Europe/Lisbon,Rome=Europe/Rome,Amsterdam=Europe/Amsterdam,Athènes=Europe/Athens,Istanbul=Europe/Istanbul,Moscou=Europe/Moscow,Kiev=Europe/Kiev," +
        "New York=America/New_York,Washington=America/New_York,Miami=America/New_York,Montréal=America/Toronto,Toronto=America/Toronto,Chicago=America/Chicago,Houston=America/Chicago,Denver=America/Denver,Los Angeles=America/Los_Angeles,San Francisco=America/Los_Angeles,Vancouver=America/Vancouver," +
        "Mexico=America/Mexico_City,São Paulo=America/Sao_Paulo,Buenos Aires=America/Argentina/Buenos_Aires,Bogota=America/Bogota,Port-au-Prince=America/Port-au-Prince," +
        "Dubaï=Asia/Dubai,Doha=Asia/Qatar,Riyad=Asia/Riyadh,Beyrouth=Asia/Beirut,Jérusalem=Asia/Jerusalem,Téhéran=Asia/Tehran,Mumbai=Asia/Kolkata,New Delhi=Asia/Kolkata,Bangkok=Asia/Bangkok,Singapour=Asia/Singapore,Jakarta=Asia/Jakarta," +
        "Pékin=Asia/Shanghai,Shanghai=Asia/Shanghai,Canton=Asia/Shanghai,Hong Kong=Asia/Hong_Kong,Séoul=Asia/Seoul,Tokyo=Asia/Tokyo,Sydney=Australia/Sydney,Melbourne=Australia/Melbourne,Auckland=Pacific/Auckland")
        .split(',').map { it.split('=').let { (n, z) -> City(n, z) } }

    val all: List<City> by lazy {
        val zones = known.mapTo(HashSet()) { it.zone }
        known + TimeZone.getAvailableIDs().filter { '/' in it && it.substringBefore('/') in REGIONS && it !in zones }.map { City(it.substringAfterLast('/').replace('_', ' '), it) }.sortedBy { it.name }
    }

    private fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().replace('-', ' ')
    fun search(q: String): List<City> { val t = plain(q.trim()); return if (t.isEmpty()) known else all.filter { plain(it.name).contains(t) || plain(it.label).contains(t) }.sortedBy { !plain(it.label).startsWith(t) } }
    /** Villes trouvées en ligne et choisies : elles s'ajoutent à la liste, avec leur position. */
    private val extra = LinkedHashMap<String, City>()
    fun remember(c: City): City {
        val clean = c.name.replace(Regex("[|;,\n]"), " ").trim(); val same = known.firstOrNull { it.name == clean }
        // Deux villes du même nom : le pays les distingue.
        val taken = extra[clean]?.let { it.land != c.land } ?: (same != null && same.zone != c.zone)
        val out = c.copy(name = if (taken) "$clean (${c.land.replace(Regex("[|;,\n]"), " ")})" else clean); extra[out.name] = out; return out
    }
    fun export() = extra.values.joinToString("\n") { "${it.name}|${it.zone}|${it.lat}|${it.lon}|${it.land.replace('|', ' ')}" }
    fun restore(s: String) = s.lines().forEach { l -> runCatching { val f = l.split('|'); extra[f[0]] = City(f[0], f[1], f[2].toDouble(), f[3].toDouble(), f[4]) } }

    fun of(name: String): City? = extra[name] ?: all.firstOrNull { it.name == name }
    fun local(): City = TimeZone.getDefault().id.let { z -> known.firstOrNull { it.zone == z } ?: City(z.substringAfterLast('/').replace('_', ' '), z) }

    /** Décalage avec ici : « même heure », « +5 h », « -3 h 30 ». */
    fun gap(zone: String, now: Long, here: TimeZone = TimeZone.getDefault()): String {
        val m = (TimeZone.getTimeZone(zone).getOffset(now) - here.getOffset(now)) / 60_000; if (m == 0) return tr("Même heure", "Same time")
        val a = kotlin.math.abs(m); return (if (m > 0) "+" else "-") + "${a / 60} h" + if (a % 60 > 0) " ${a % 60}" else ""
    }

    /** Moment de la journée là-bas : 0 nuit, 1 matin, 2 jour, 3 soir. */
    fun phase(hour: Int) = when (hour) { in 6..8 -> 1; in 9..16 -> 2; in 17..19 -> 3; else -> 0 }

    /** « Hier », « Aujourd'hui » ou « Demain » par rapport à ici. */
    fun day(zone: String, now: Long, here: TimeZone = TimeZone.getDefault()): String {
        fun n(z: TimeZone) = Math.floorDiv(now + z.getOffset(now), 86_400_000L)
        val g = n(TimeZone.getTimeZone(zone)) - n(here); return if (g > 0) tr("Demain", "Tomorrow") else if (g < 0) tr("Hier", "Yesterday") else tr("Aujourd'hui", "Today")
    }

    /** Les deux villes d'un widget double : ici en haut, une autre en bas tant que rien n'est choisi. */
    fun duo(chosen: List<String>): List<City> {
        val top = chosen.getOrNull(0)?.let(::of) ?: local()
        return listOf(top, chosen.getOrNull(1)?.let(::of) ?: listOf("Paris", "New York").first { it != top.name }.let { of(it)!! })
    }

    private val REGIONS = setOf("Africa", "America", "Asia", "Atlantic", "Australia", "Europe", "Indian", "Pacific")
}

/** Réglage d'un widget d'heure : style et villes (vide = heure d'ici). Tient sur une ligne : « 2;Paris,Tokyo ». */
data class ClockOpt(val style: Int = 0, val cities: List<String> = emptyList()) {
    fun encode() = "$style;" + cities.joinToString(",") { it.replace(Regex("[|;,\n]"), " ") }
    companion object {
        fun decode(s: String): ClockOpt { val f = s.split(';'); return ClockOpt(f[0].toIntOrNull()?.coerceAtLeast(0) ?: 0, f.getOrNull(1).orEmpty().split(',').filter { it.isNotBlank() }) }
    }
}
