package com.wallosapp.core

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private fun quote(text: String) = JsonPrimitive(text).toString()

private inline fun <reified T : Throwable> assertFailsWith(block: () -> Unit): T {
    try {
        block()
    } catch (error: Throwable) {
        if (error is T) return error
        throw error
    }
    fail("expected ${T::class.simpleName}")
    throw IllegalStateException()
}

class LocalAiTest {
    private val reply = """[{"title":"Drop one","description":"Two streaming services","savings":"10 EUR/month"}]"""

    @Test
    fun `the prompt lists the subscriptions as the server does`() {
        val prompt = aiPrompt(listOf(AiSubscription("Netflix", 15.0, "EUR", Cycle.MONTHS, 1, "Streaming", "Ana")), "English")
        assertTrue("all text should be in the user's language: English." in prompt)
        assertTrue("\"price\": \"15 EUR\"" in prompt)
        assertTrue("\"frequency\": \"Every month\"" in prompt)
        assertTrue(prompt.endsWith("]"))
        assertTrue("Every 2 years" in aiPrompt(listOf(AiSubscription("a", 1.5, "", Cycle.YEARS, 2, "c", "p")), "x"))
        val once = aiPrompt(listOf(AiSubscription("Editor", 49.0, "EUR", Cycle.ONE_TIME, 1, "c", "p")), "x")
        assertTrue("\"frequency\": \"One-time purchase (lifetime)\"" in once)
        assertTrue("Do NOT suggest cancelling or changing one-time purchases" in once)
    }

    @Test
    fun `each provider is asked where and how it wants`() {
        val chat = aiCompletionRequest(AiType.CHATGPT, "gpt", "", "k", "hi")
        assertEquals("https://api.openai.com/v1/chat/completions", chat.url)
        assertEquals("Bearer k", chat.headers["Authorization"])
        val gemini = aiCompletionRequest(AiType.GEMINI, "gemini-x", "", "a b", "hi")
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-x:generateContent?key=a+b", gemini.url)
        assertEquals(null, gemini.headers["Authorization"])
        val local = aiCompletionRequest(AiType.OLLAMA, "llama", "http://nas:11434/", "", "hi")
        assertEquals("http://nas:11434/api/generate", local.url)
        assertTrue("\"stream\":false" in local.body!!)
        assertEquals("http://nas/v1/chat/completions", aiCompletionRequest(AiType.COMPATIBLE, "m", "http://nas/v1", "", "hi").url)
    }

    @Test
    fun `missing settings are caught before anything is sent`() {
        assertFailsWith<AiException> { aiCompletionRequest(AiType.CHATGPT, "gpt", "", "", "hi") }
        assertFailsWith<AiException> { aiCompletionRequest(AiType.OLLAMA, "llama", "nas:11434", "", "hi") }
        assertFailsWith<AiException> { aiCompletionRequest(AiType.GEMINI, "", "", "k", "hi") }
    }

    @Test
    fun `the answer is read for each provider`() {
        val openai = """{"choices":[{"message":{"content":${quote(reply)}}}]}"""
        assertEquals(reply, aiCompletionText(AiType.CHATGPT, AiAnswer(200, openai)))
        val gemini = """{"candidates":[{"content":{"parts":[{"text":${quote(reply)}}]}}]}"""
        assertEquals(reply, aiCompletionText(AiType.GEMINI, AiAnswer(200, gemini)))
        assertEquals(reply, aiCompletionText(AiType.OLLAMA, AiAnswer(200, """{"response":${quote(reply)}}""")))
        val parts = """{"choices":[{"message":{"content":[{"text":"a"},{"text":"b"}]}}]}"""
        assertEquals("ab", aiCompletionText(AiType.COMPATIBLE, AiAnswer(200, parts)))
    }

    @Test
    fun `a refusal says what the provider said`() {
        val error = assertFailsWith<AiException> {
            aiCompletionText(AiType.CHATGPT, AiAnswer(401, """{"error":{"message":"Incorrect API key"}}"""))
        }
        assertEquals(AiException.Reason.PROVIDER, error.reason)
        assertEquals("HTTP 401: Incorrect API key", error.message)
        assertEquals(
            AiException.Reason.UNREADABLE,
            assertFailsWith<AiException> { aiCompletionText(AiType.CHATGPT, AiAnswer(200, "<html>")) }.reason,
        )
    }

    @Test
    fun `recommendations are found in fences, remarks and wrappers`() {
        val expected = listOf(NewRecommendation("Drop one", "Two streaming services", "10 EUR/month"))
        assertEquals(expected, aiRecommendations(reply))
        assertEquals(expected, aiRecommendations("```json\n$reply\n```"))
        assertEquals(expected, aiRecommendations("Here you go: $reply Hope it helps"))
        assertEquals(expected, aiRecommendations("""{"recommendations":$reply}"""))
        // Without a title or description there is nothing to show.
        assertEquals(
            expected,
            aiRecommendations("""[{"title":"","description":"x"},{"title":"Drop one","description":"Two streaming services","savings":"10 EUR/month"}]"""),
        )
        assertFailsWith<AiException> { aiRecommendations("no json here") }
        assertFailsWith<AiException> { aiRecommendations("""[{"title":"only"}]""") }
    }

    @Test
    fun `models are listed from each provider`() {
        assertEquals(listOf("gpt-a"), aiModelNames(AiType.CHATGPT, AiAnswer(200, """{"data":[{"id":"gpt-a"}]}""")))
        assertEquals(listOf("gemini-x"), aiModelNames(AiType.GEMINI, AiAnswer(200, """{"models":[{"name":"models/gemini-x"}]}""")))
        assertEquals(listOf("llama"), aiModelNames(AiType.OLLAMA, AiAnswer(200, """{"models":[{"name":"llama"}]}""")))
    }

    @Test
    fun `the whole round trip goes through one send`() {
        var asked: AiRequest? = null
        val found = aiRecommend(AiType.OLLAMA, "llama", "http://nas", "", "prompt") {
            asked = it
            AiAnswer(200, """{"response":${quote(reply)}}""")
        }
        assertEquals(1, found.size)
        assertEquals("http://nas/api/generate", asked!!.url)
    }
}
