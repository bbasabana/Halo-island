package app.halo

import app.halo.core.*
import org.junit.Assert.*
import org.junit.Test

class ClassifierTest {
    private fun k(n: NotifInfo) = Classifier.classify(n)

    @Test fun appels() {
        assertEquals(Kind.CALL_INCOMING, k(NotifInfo("com.samsung.android.incallui", "call", "Maria", callType = 1, ongoing = true)))
        assertEquals(Kind.CALL_ACTIVE, k(NotifInfo("com.whatsapp", "call", "Maria", callType = 2, ongoing = true)))
        assertEquals(Kind.CALL_INCOMING, k(NotifInfo("com.whatsapp", "call", "Maria", answerable = true)))
    }

    @Test fun `horloges Samsung, Tecno et Google`() {
        for (p in listOf("com.sec.android.app.clockpackage", "com.transsion.deskclock", "com.google.android.deskclock")) {
            assertEquals(Kind.TIMER, k(NotifInfo(p, title = "Minuteur", text = "04:59", ongoing = true)))
            assertEquals(Kind.STOPWATCH, k(NotifInfo(p, title = "Chronomètre", ongoing = true)))
            assertEquals(Kind.ALARM, k(NotifInfo(p, "alarm", "Réveil", ongoing = true, importance = 4)))
            assertNull("prochaine alarme : silencieuse", k(NotifInfo(p, title = "Alarme à venir", importance = 2)))
        }
    }

    @Test fun `fichier recu en Bluetooth`() =
        assertEquals(Kind.TRANSFER, k(NotifInfo("com.android.bluetooth", title = "Réception", ongoing = true, hasProgress = true, importance = 2)))

    @Test fun `messages et bruit de fond`() {
        assertEquals(Kind.MESSAGE, k(NotifInfo("com.whatsapp", "msg", "Paul", "Salut")))
        assertEquals(Kind.NOTIFICATION, k(NotifInfo("com.shop", title = "Promo", text = "-20%")))
        assertNull(k(NotifInfo("com.whatsapp", "msg", "3 messages", groupSummary = true)))
        assertNull(k(NotifInfo("com.vpn", title = "Connecté", ongoing = true)))
        assertNull(k(NotifInfo("x", title = "discret", importance = 2)))
        assertNull(k(NotifInfo("com.spotify.music", "transport", "Titre", mediaStyle = true)))
    }

    @Test fun codes() {
        assertEquals("482913", Classifier.findCode("Votre code de vérification est 482913."))
        assertEquals("123456", Classifier.findCode("Code WhatsApp : 123-456. Ne le partagez pas"))
        assertEquals("5521", Classifier.findCode("5521 is your OTP"))
        assertNull(Classifier.findCode("Rendez-vous à 15:30 le 12/05/2026"))
        for (m in listOf("25000 $", "25000 FC", "1500USD", "2000 €", "5000 fcfa")) assertNull(m, Classifier.findCode("Code promo : payez $m"))
        assertNull(Classifier.findCode("Appelle-moi au 0812345678"))
        assertEquals(Kind.CODE, k(NotifInfo("com.samsung.android.messaging", "msg", "Banque", "Code 889900")))
    }

    @Test fun `lecture d'une duree`() {
        assertEquals(299_000L, Classifier.parseClock("Reste 04:59")); assertEquals(3_723_000L, Classifier.parseClock("1:02:03"))
        assertNull(Classifier.parseClock("rien"))
    }
}
