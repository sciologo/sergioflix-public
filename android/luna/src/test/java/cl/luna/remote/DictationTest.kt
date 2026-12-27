package cl.luna.remote

import org.junit.Assert.*
import org.junit.Test

class DictationTest {
    @Test fun noVoiceDoesNotCreateAQuery() {
        assertNull(Dictation.finalText(null))
        assertNull(Dictation.finalText(emptyList()))
        assertNull(Dictation.finalText(listOf(null,"", "  ")))
    }

    @Test fun singleFinalHypothesis() {
        val query = Dictation.finalText(listOf(" ", " Karaoke   Queen ", "otra alternativa"))
        assertEquals("Karaoke Queen",query)
        assertEquals("launch=search&q=Karaoke%20Queen",YoutubeSearch.payload(requireNotNull(query)))
    }

    @Test fun spanishDictation() {
        assertEquals("Música en español",Dictation.finalText(listOf("Música\nen\tespañol")))
    }
}
