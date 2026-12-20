package com.wallosapp.core

import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LogoSearchTest {

    @Test
    fun theFullPictureIsKeptOnlyWhenItIsABitmap() {
        assertEquals(listOf("https://a/x.PNG?s=1", "https://a/t"), LogoHit("https://a/t", "https://a/x.PNG?s=1").downloads)
        assertEquals(listOf("https://a/t"), LogoHit("https://a/t", "https://a/x.svg").downloads)
        assertEquals(listOf("https://a/x.png"), LogoHit("https://a/x.png", "https://a/x.png").downloads)
    }

    @Test
    fun iconIndexesAreMatchedByNameOrSlug() {
        val selfhst = """[{"Name":"Disney+","Reference":"disney-plus","PNG":"Yes"},{"Name":"Other","Reference":"other","PNG":"Yes"},
            {"Name":"Disney Plus SVG","Reference":"disney-plus-svg","PNG":"No"}]"""
        assertEquals(listOf("disney-plus.png"), selfhstHits(selfhst, "Disney Plus").map { it.image.substringAfterLast('/') })
        val dashboard = """{"png":["plex-media.png","plex.png","plex-dark.png","jellyfin.png"]}"""
        assertEquals(listOf("plex.png", "plex-media.png"), dashboardIconHits(dashboard, "plex").map { it.image.substringAfterLast('/') })
    }

    @Test
    fun duckDuckGoFallsBackWhenTransparentPicturesGiveNothing() {
        val asked = mutableListOf<String>()
        val hits = searchDuckDuckGo("Plex") { url, _ ->
            asked += url
            when {
                "i.js" !in url -> """<script>vqd="4-123";</script>"""
                "filetype" in url -> """{"results":[]}"""
                else -> """{"results":[{"thumbnail":"https://t/1","image":"https://i/1.jpg"},{"thumbnail":"https://t/2","image":"https://i/2.png"}]}"""
            }
        }
        assertEquals(listOf("https://i/2.png", "https://i/1.jpg"), hits.map { it.image })
        assertEquals(4, asked.size)
        assertThrows(IOException::class.java) { searchDuckDuckGo("Plex") { _, _ -> "blocked" } }
    }

    @Test
    fun braveAddressesAreReadFromThePageWithoutTheFavicons() {
        val page = """x"https://imgs.search.brave.com/abc/rs:fit:32:32:1/g:ce/aaa"y
            "https://imgs.search.brave.com/def/rs:fit:500:0:1/g:ce/bbb"\"""
        assertEquals(
            listOf("https://imgs.search.brave.com/def/rs:fit:500:0:1/g:ce/bbb"),
            searchBrave("Plex") { _, _ -> page }.map { it.image },
        )
        assertThrows(IOException::class.java) { searchBrave("Plex") { _, _ -> "<html></html>" } }
    }

    @Test
    fun googleAndTheServerReportTheirErrors() {
        val hits = searchGoogle("Plex", "k") { _, _ -> """{"images_results":[{"thumbnail":"https://t","original":"https://o.png"},{}]}""" }
        assertEquals(listOf(LogoHit("https://t", "https://o.png")), hits)
        assertThrows(IOException::class.java) { searchGoogle("Plex", "k") { _, _ -> """{"error":"Invalid API key"}""" } }
        assertThrows(IOException::class.java) { serverHits(Json.parseToJsonElement("""{"error":"limited"}""") as JsonObject) }
        assertEquals(1, serverHits(Json.parseToJsonElement("""{"results":[{"thumbnail":"https://t","image":"https://i"}]}""") as JsonObject).size)
    }
}
