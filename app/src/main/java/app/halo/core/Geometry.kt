package app.halo.core

data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val cx get() = (left + right) / 2
    val cy get() = (top + bottom) / 2
}

/** Réglages de l'utilisateur, en dp. */
data class IslandPrefs(val scale: Float = 1f, val widthExtra: Float = 0f, val offsetY: Float = 0f, val offsetX: Float = 0f)

/**
 * Calcule la taille de l'island à partir du poinçon réel de l'écran, en dp : la même formule
 * convient à tous les Galaxy depuis le S20 et aux Tecno, sans table de modèles.
 */
class Geometry(val screenW: Float, cutout: Box?, statusBarH: Float, val prefs: IslandPrefs = IslandPrefs()) {
    /** Un poinçon excentré (ex. S20 Ultra : centré ; certains Tecno : à gauche) n'est suivi que s'il est central. */
    private val hole = cutout?.takeIf { it.width in 1f..screenW * 0.45f && kotlin.math.abs(it.cx - screenW / 2) < screenW * 0.12f }
        // Samsung déclare un rectangle qui descend du bord de l'écran : le vrai trou est un cercle en son centre.
        ?.let { if (it.height > it.width * 1.3f) Box(it.left, it.cy - it.width / 2, it.right, it.cy + it.width / 2) else it }

    val centerX = (hole?.cx ?: (screenW / 2)) + prefs.offsetX
    val pillH = (hole?.let { (minOf(it.width, it.height) * 1.25f).coerceIn(30f, 38f).coerceAtMost((it.cy * 2 - 2f).coerceAtLeast(24f)) } ?: 26f) * prefs.scale
    private val centerY = ((hole?.cy ?: (statusBarH / 2)) + prefs.offsetY)
    val top = (centerY - pillH / 2).coerceAtLeast(1f)

    /** Bas de la caméra par rapport au haut de l'island : le contenu important reste dessous. */
    val cameraBottom = ((hole?.bottom ?: 0f) - top).coerceIn(0f, 44f)

    private val maxW = (2 * minOf(centerX, screenW - centerX) - 16f).coerceIn(200f, 420f)

    val idleW = (pillH * 3.4f + prefs.widthExtra).coerceIn(pillH, maxW)

    /** Laisse l'heure à gauche et le réseau à droite toujours lisibles. */
    fun compactW(wide: Boolean, withSide: Boolean = false) =
        (idleW + (if (withSide) 30f else if (wide) 64f else 38f) * prefs.scale).coerceAtMost(screenW * 0.52f)

    /** Avec une bulle à droite, l'ensemble se décale pour épargner les icônes réseau ; la caméra reste couverte. */
    val sideShift = -12f * prefs.scale

    val bannerW = maxW
    val bannerH = maxOf(78f, cameraBottom + 58f)
    val expandedW = maxW

    /** Décalage vertical du contenu pour dégager la caméra dans les grands formats. */
    val contentTop = maxOf(16f, cameraBottom + 6f)
}
