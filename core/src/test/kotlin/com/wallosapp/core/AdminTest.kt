package com.wallosapp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class AdminTest {

    @Test
    fun comparesVersions() {
        assertTrue(newerVersion("v5.14.0", "v5.13.1"))
        assertTrue(newerVersion("v5.13.10", "v5.13.9"))
        assertFalse(newerVersion("v5.13.1", "v5.13.1"))
        assertFalse(newerVersion("", "v5.13.1"))
    }

    /**
     * The administrator's calls, against a throwaway server: it changes instance
     * settings. Skipped unless WALLOS_TEST_ADMIN_URL and WALLOS_TEST_ADMIN_KEY are set.
     */
    @Test
    fun worksForAnAdministrator() {
        val url = System.getenv("WALLOS_TEST_ADMIN_URL")
        val key = System.getenv("WALLOS_TEST_ADMIN_KEY")
        assumeTrue(!url.isNullOrEmpty() && !key.isNullOrEmpty())
        val server = WallosServer(ServerClient(normalizeServerUrl(url!!), key!!))

        server.saveAdminSettings(
            mapOf("max_users" to "7", "smtp_password" to "hunter2", "gotify_server" to "https://gotify.example"),
        )
        val read = server.adminSettings()
        assertEquals("7", read.values["max_users"])
        assertEquals(STORED_SECRET, read.values["smtp_password"])
        assertEquals("https://gotify.example", read.values["gotify_server"])
        assertTrue(read.currentVersion.startsWith("v"))

        server.saveOidcSettings(mapOf("name" to "Provider", "client_secret" to "s3cret", "oidc_enabled" to "0"))
        val oidc = server.oidcSettings()
        assertEquals("Provider", oidc.values["name"])
        assertEquals(STORED_SECRET, oidc.values["client_secret"])
        assertEquals("0", oidc.values["oidc_enabled"])

        server.deleteUnusedLogos()
        assertEquals(0, server.adminSettings().unusedLogos)
        assertTrue(server.runJob(MaintenanceJob.STORE_YEARLY_COST).isNotEmpty())
        // No mail server is there to take it.
        val failed = runCatching { server.testSmtp(mapOf("smtp_address" to "", "smtp_port" to "")) }
        assertTrue(failed.exceptionOrNull() is ServerException)
    }
}
