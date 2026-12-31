package app.halo.core

import java.util.Locale

/**
 * Langue de l'app : français ou anglais. Chaque texte porte ses deux versions là où il s'affiche,
 * avec [tr] ; une liste de textes doit donc être recalculée à la lecture, jamais figée dans un `val`.
 */
object Lang {
    @Volatile var english = false
    val code get() = if (english) "en" else "fr"

    /** Langue des dates et des pays. La région du téléphone est gardée quand elle parle la même langue. */
    val locale: Locale get() = Locale.getDefault().takeIf { it.language == code } ?: if (english) Locale.ENGLISH else Locale.FRENCH

    /** [choice] : « fr », « en » ou vide pour suivre le téléphone. Sinon, la première langue connue du téléphone ; à défaut, l'anglais. */
    fun english(choice: String, phone: List<String>) = when (choice) { "fr" -> false; "en" -> true; else -> phone.firstOrNull { it == "fr" || it == "en" } != "fr" }

    private fun set(s: String) = s.split(' ').toSet()
    /** Pays où l'anglais, ou le français, est la langue la plus utile à proposer. Les pays bilingues (Canada, Cameroun…) ne sont dans aucune liste. */
    private val anglophone = set("BW ER ET GH GM KE LR LS MW NA NG RW SL SS SZ SD TZ UG ZA ZM ZW US GB IE AU NZ IN PK PH SG JM TT BB BS GY BZ MT FJ PG")
    private val francophone = set("BJ BF CD CF CG CI DJ GA GN KM MG ML NE SN TD TG BI MA TN DZ MR FR MC RE GP MQ GF YT NC PF HT")

    /** Vrai quand il vaut la peine de proposer l'autre langue : pays connu, aucun choix fait, question jamais posée. */
    fun suggest(country: String, english: Boolean, choice: String, asked: Boolean) = !asked && choice.isEmpty() && country.uppercase() in if (english) francophone else anglophone
}

fun tr(fr: String, en: String) = if (Lang.english) en else fr

/** Pays proposés d'office dans « Mon pays » ; la recherche couvre tous les autres. */
object Lands {
    val africa = "DZ AO BJ BW BF BI CV CM CF TD KM CG CD CI DJ EG GQ ER SZ ET GA GM GH GN GW KE LS LR LY MG MW ML MR MU MA MZ NA NE NG RW ST SN SC SL SO ZA SS SD TZ TG TN UG ZM ZW".split(' ')
    val world = "US CA FR BE DE IT PT CN NL JP KR GB ES CH LU IE BR MX HT IN TR AE SA QA LB RU AU SE".split(' ')
}
