package moe.rukamori.archivetune.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginUrlTest {
    @Test
    fun onlyGoogleAndYouTubePagesOpenInTheLoginScreen() {
        listOf(
            "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/",
        ).forEach { url -> assertTrue(url, isTrustedLoginUrl(url)) }
        listOf(
            "",
            "http://music.youtube.com/",
            "https://accounts.google.com.example.org/",
            "https://accounts.google.com@example.org/",
            "https://notyoutube.com/",
            "javascript:alert(1)",
            "file:///data/local/tmp/login.html",
        ).forEach { url -> assertFalse(url, isTrustedLoginUrl(url)) }
    }
}
