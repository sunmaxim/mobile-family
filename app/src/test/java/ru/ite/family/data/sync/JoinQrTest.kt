package ru.ite.family.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JoinQrTest {
    @Test
    fun parsesFamilyQrWithMember() {
        val qr = JoinQrParser.parse(
            "family://join?server=http%3A%2F%2F192.0.2.10%3A8790&code=ABC123&member=abc-def",
        )
        assertEquals("http://192.0.2.10:8790", qr?.serverUrl)
        assertEquals("ABC123", qr?.inviteCode)
        assertEquals("abc-def", qr?.memberId)
    }

    @Test
    fun parsesFamilyQrWithoutMember() {
        val qr = JoinQrParser.parse(
            "family://join?server=http%3A%2F%2Ffamily.local&code=CODE",
        )
        assertEquals("http://family.local", qr?.serverUrl)
        assertEquals("CODE", qr?.inviteCode)
        assertNull(qr?.memberId)
    }

    @Test
    fun addsHttpWhenSchemeMissing() {
        val qr = JoinQrParser.parse("family://join?server=192.0.2.10%3A8790&code=CODE")
        assertEquals("http://192.0.2.10:8790", qr?.serverUrl)
    }

    @Test
    fun ignoresUnknownParameters() {
        val qr = JoinQrParser.parse(
            "family://join?server=http%3A%2F%2Fhost&code=CODE&member=m1&extra=1",
        )
        assertEquals("m1", qr?.memberId)
    }

    @Test
    fun rejectsForeignQr() {
        assertNull(JoinQrParser.parse("https://example.com/?code=CODE"))
        assertNull(JoinQrParser.parse("WIFI:S:home;T:WPA;P:secret;;"))
    }

    @Test
    fun rejectsQrWithoutCodeOrServer() {
        assertNull(JoinQrParser.parse("family://join?server=http%3A%2F%2Fhost"))
        assertNull(JoinQrParser.parse("family://join?code=CODE"))
        assertNull(JoinQrParser.parse("family://join?server=&code=CODE"))
    }
}
