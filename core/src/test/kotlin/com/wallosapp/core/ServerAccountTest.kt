package com.wallosapp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ServerAccountTest {

    @Test
    fun readsEscapedText() {
        assertEquals("Tom & \"Jo\" <x> &lt;", unescapeHtml("Tom &amp; &quot;Jo&quot; &lt;x&gt; &amp;lt;"))
    }

    /**
     * Skipped unless WALLOS_TEST_URL and WALLOS_TEST_KEY name a test account.
     * Changes only what it can put back; nothing needing a password is done.
     */
    @Test
    fun worksAgainstAServer() {
        val url = System.getenv("WALLOS_TEST_URL")
        val key = System.getenv("WALLOS_TEST_KEY")
        assumeTrue(!url.isNullOrEmpty() && !key.isNullOrEmpty())
        val server = WallosServer(ServerClient(normalizeServerUrl(url!!), key!!))

        val before = server.account()
        try {
            server.saveProfile("Tom & \"Jo\"", before.lastName, before.email, before.language)
            assertEquals("Tom & \"Jo\"", server.account().firstName)
        } finally {
            server.saveProfile(before.firstName, before.lastName, before.email, before.language)
        }
        // A new address needs the password.
        assertEquals(
            ServerException.Problem.REFUSED,
            assertThrows(ServerException::class.java) {
                server.saveProfile(before.firstName, before.lastName, "other@example.com", before.language)
            }.problem,
        )
        val builtin = server.avatars().builtin
        assertTrue(builtin.isNotEmpty())
        // A one pixel PNG.
        val png = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==",
        )
        server.uploadAvatar(png)
        val uploaded = server.account().avatar
        try {
            assertTrue(uploaded in server.avatars().uploaded)
        } finally {
            server.chooseAvatar(before.avatar.ifEmpty { builtin.first() })
            server.deleteAvatar(uploaded)
        }
        assertTrue(uploaded !in server.avatars().uploaded)

        val setup = server.startTwoFactor()
        assertTrue(setup.link.startsWith("otpauth://totp/") && setup.secret in setup.link)
        assertThrows(ServerException::class.java) { server.enableTwoFactor(setup.secret, "000000", "wrong") }

        val notifications = server.notificationSettings()
        try {
            val values = mapOf("bot_token" to "123:abc", "chat_id" to "42")
            server.saveChannel(Channel.TELEGRAM, false, values)
            val saved = server.notificationSettings().channels.getValue(Channel.TELEGRAM)
            assertEquals("42", saved.values["chat_id"])
            assertEquals("", saved.values["bot_token"])
            assertEquals(setOf("bot_token"), saved.storedSecrets)
            server.switchChannel(Channel.TELEGRAM, true)
            val switched = server.notificationSettings().channels.getValue(Channel.TELEGRAM)
            assertTrue(switched.enabled)
            assertEquals(setOf("bot_token"), switched.storedSecrets)
            server.switchChannel(Channel.TELEGRAM, false)
            server.saveNotificationDefaults(3, true)
            assertEquals(3, server.notificationSettings().days)
        } finally {
            server.saveNotificationDefaults(notifications.days, notifications.periodSummary)
        }

        val ai = server.ai()
        if (ai.providers.isEmpty()) {
            try {
                server.saveAi(listOf(AiProvider(0, AiType.CHATGPT, "model-x", apiKey = "sk-test")), 0, false, "weekly")
                val stored = server.ai().providers.single()
                assertEquals("model-x", stored.model)
                assertTrue(stored.hasKey)
                // Changing the schedule does not need the key again.
                server.saveAi(listOf(stored), 0, false, "monthly")
                assertEquals("monthly", server.ai().schedule)
                assertTrue(server.ai().providers.single().hasKey)
            } finally {
                server.saveAi(emptyList(), 0, false, "manual")
            }
        }

        if (before.isAdministrator) {
            assertTrue(server.users().any { it.id == before.id })
        } else {
            assertThrows(ServerException::class.java) { server.users() }
        }
    }
}
