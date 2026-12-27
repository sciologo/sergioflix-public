package cl.luna.remote

import org.junit.Assert.*
import org.junit.Test

class YoutubeSearchTest {
    @Test fun eachReceiverUsesItsOwnDialHeaders() {
        val (mu,frame) = TvTarget.profiles("192.168.0.10","192.168.0.11")
        assertEquals(mapOf("Content-Type" to "text/plain; charset=utf-8"),YoutubeSearch.headers(mu))
        assertEquals(mapOf("Content-Type" to "text/plain", "Origin" to "package:cl.luna.remote"),
            YoutubeSearch.headers(frame))
    }

    @Test fun verifiedQueriesReplaceTheWholeField() {
        assertEquals("launch=search&q=Karaoke%20Queen",YoutubeSearch.payload("Karaoke Queen"))
        assertEquals("launch=search&q=Karaoke%20Bee%20Gees",YoutubeSearch.payload("Karaoke Bee Gees"))
    }

    @Test fun oneParameterWithUnicodeAndPunctuation() {
        assertEquals("launch=search&q=Ni%C3%B1a%20%26%20C%2B%2B%3F%23%3D",
            YoutubeSearch.payload("Niña & C++?#="))
    }

    @Test fun rejectInvalidQueries() {
        for (input in listOf(" ","abc\u0000def","a".repeat(201)))
            assertThrows(IllegalArgumentException::class.java) { YoutubeSearch.payload(input) }
    }
}
