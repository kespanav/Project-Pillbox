package com.projectpillbox.app.feature.assistant

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AssistantTest {
    @Test fun localAgendaNeverLeavesDevice() = runTest {
        var sent = emptyList<ChatLine>()
        val chat = AssistantSession { lines -> sent = lines; "Respuesta de prueba" }
        chat.local("Mi agenda privada", "Registro privado")
        chat.send("Hola", null)
        assertEquals(listOf("Hola"), sent.map { it.text })
        assertFalse(assistantRequest(chat.lines).toString().contains("privad"))
        assertEquals(4, chat.lines.size)
    }

    @Test fun remoteConversationKeepsTextButNotPreviousImage() = runTest {
        val requests = mutableListOf<List<ChatLine>>()
        val chat = AssistantSession { lines -> requests.add(lines); "Texto visible" }
        chat.send("Describe", byteArrayOf(1, 2, 3))
        chat.send("Continúa", null)
        assertNotNull(requests[0].last().photo)
        assertTrue(requests[1].all { it.photo == null })
        assertEquals(listOf("Describe", "Texto visible", "Continúa"), requests[1].map { it.text })
        chat.clear()
        assertTrue(chat.lines.isEmpty())
    }

    @Test fun failureDoesNotLeaveUnansweredMessage() = runTest {
        val chat = AssistantSession { throw AssistantProblem("Sin clave") }
        chat.send("Hola", null)
        assertEquals("Sin clave", chat.error)
        assertTrue(chat.lines.isEmpty())
        assertFalse(chat.busy)
    }

    @Test fun knownServerCodesGiveUsefulErrors() {
        assertTrue(assistantError(503, "not_configured").message!!.contains("configurar"))
        assertTrue(assistantError(429, null).message!!.contains("límite"))
    }
}
