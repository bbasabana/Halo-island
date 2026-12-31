package app.halo.core

/** Étapes du guide de démarrage, dans l'ordre où elles se présentent. */
enum class Step { WELCOME, HOME, NOTIFICATIONS, ISLAND, CALLS, ALIVE, THEME, LAYOUT, ICONS, NEWS, LOCK, PHOTO, STANDBY, DONE }

/** Où en est une autorisation spéciale : première demande, introuvable, bloquée par Android, débloquée à réessayer. */
enum class Ask { FIRST, LOST, BLOCKED, RETRY }

/** Écran d'Android d'où l'on revient sans l'autorisation. */
enum class Seen { SETTING, INFO }

/**
 * Déroulement du guide, sans rien d'Android.
 *
 * Depuis Android 13, une app installée depuis un fichier ne peut pas recevoir l'accessibilité ni l'accès aux
 * notifications tant que l'utilisateur ne l'a pas permis dans les infos de l'app. Le bouton ⋮ qui le permet
 * n'apparaît qu'après un premier refus : le guide passe donc toujours par ce refus avant d'y envoyer.
 * Android ne dit pas à l'app qu'elle est bloquée, il faut le déduire.
 */
object Guide {
    /** Origines de l'installation, comme PackageInstaller.PACKAGE_SOURCE_*. */
    const val STORE = 2
    private val strict = setOf("tecno", "infinix", "itel", "xiaomi", "redmi", "poco", "oppo", "realme", "oneplus", "vivo", "iqoo", "huawei", "honor", "meizu")

    /** Marques qui ferment les apps en arrière-plan si on ne leur dit rien. */
    fun strict(maker: String) = maker.trim().lowercase() in strict
    fun samsung(maker: String) = maker.trim().equals("samsung", true)

    /** Nom de la rubrique où Android range Halo dans l'accessibilité. */
    fun shelf(maker: String) = if (samsung(maker)) tr("Applications installées", "Installed apps") else tr("Applications téléchargées", "Downloaded apps")

    /** Étapes utiles sur ce téléphone. [done] : autorisations déjà données ; [open] : l'étape affichée reste toujours dans la liste. */
    fun steps(maker: String, done: Set<Step>, open: Step? = null) = Step.entries.filter { s ->
        s == open || s !in done && when (s) {
            Step.ALIVE -> strict(maker)
            // Ces choix n'ont d'effet qu'avec l'accueil ou l'island de Halo.
            Step.LAYOUT, Step.ICONS -> Step.HOME in done
            Step.THEME, Step.LOCK -> Step.ISLAND in done
            else -> true
        }
    }

    fun next(from: Step, maker: String, done: Set<Step>) = steps(maker, done).firstOrNull { it > from } ?: Step.DONE
    fun back(from: Step, maker: String, done: Set<Step>) = steps(maker, done).lastOrNull { it < from }

    /** Android peut-il bloquer les réglages spéciaux de cette app ? */
    fun mayBlock(sdk: Int, source: Int) = sdk >= 33 && source != STORE

    /** Que montrer quand on revient des réglages sans l'autorisation. [notifs] : l'accès aux notifications est déjà donné, donc plus rien n'est bloqué. */
    fun after(step: Step, seen: Seen, sdk: Int, source: Int, notifs: Boolean) = when {
        seen == Seen.INFO -> Ask.RETRY
        !mayBlock(sdk, source) || step == Step.ISLAND && notifs -> Ask.LOST
        else -> Ask.BLOCKED
    }
}
