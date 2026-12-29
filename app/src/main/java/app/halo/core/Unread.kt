package app.halo.core

/** Ce que l'island doit savoir d'une notification en attente. [loud] : assez importante pour être signalée. */
open class Mark(val key: String, val pkg: String, val time: Long, val loud: Boolean)

/** Notifications pas encore vues, la plus récente d'abord. */
fun <T : Mark> Collection<T>.unread(seenAt: Long): List<T> = filter { it.loud && it.time > seenAt }.sortedByDescending { it.time }

/** Une seule par app, pour les petites icônes de l'island. */
fun <T : Mark> List<T>.perApp(max: Int): List<T> = distinctBy { it.pkg }.take(max)
