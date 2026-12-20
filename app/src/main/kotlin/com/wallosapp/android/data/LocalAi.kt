package com.wallosapp.android.data

import androidx.room.withTransaction
import com.wallosapp.core.Ai
import com.wallosapp.core.AiProvider
import com.wallosapp.core.AiType
import com.wallosapp.core.NewRecommendation
import com.wallosapp.core.Recommendation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** The AI settings and recommendations of a standalone app, kept on the device. */
class LocalAi(private val database: WallosDatabase) {
    private val dao get() = database.dao()

    val ai: Flow<Ai> = combine(dao.aiProviders(), dao.aiRecommendations()) { rows, recommendations ->
        val providers = rows.mapNotNull { row ->
            AiType.entries.firstOrNull { it.id == row.type }?.let {
                AiProvider(id = row.id.toInt(), type = it, model = row.model, host = row.host, hasKey = row.encryptedKey.isNotEmpty())
            }
        }
        Ai(
            providers = providers,
            active = rows.filter { row -> AiType.entries.any { it.id == row.type } }.indexOfFirst { it.selected }.coerceAtLeast(0),
            // Having a provider is what switches it on here, and it runs when asked.
            enabled = providers.isNotEmpty(),
            schedule = "manual",
            recommendations = recommendations.map { Recommendation(it.id.toInt(), it.title, it.description, it.savings) },
        )
    }

    /** Replaces the list. A provider saved without a key keeps the one it had, as on the server. */
    suspend fun save(providers: List<AiProvider>, active: Int) = database.withTransaction {
        val before = dao.aiProviderList().associateBy { it.id }
        dao.clearAiProviders()
        dao.insertAiProviders(
            providers.mapIndexed { index, provider ->
                val old = before[provider.id.toLong()]
                // Only while it would still go to the same place.
                val kept = old?.takeIf { it.type == provider.type.id && (!provider.type.needsHost || it.host == provider.host) }?.encryptedKey.orEmpty()
                AiProviderRow(
                    id = provider.id.toLong(), type = provider.type.id, model = provider.model, host = provider.host,
                    encryptedKey = if (provider.apiKey.isNotEmpty()) Secrets.encrypt(provider.apiKey) else if (provider.hasKey) kept else "",
                    selected = index == active.coerceIn(providers.indices),
                )
            },
        )
    }

    /** The provider in use, with its key, or null without one. */
    suspend fun active(): Pair<AiProvider, String>? {
        val rows = dao.aiProviderList().filter { row -> AiType.entries.any { it.id == row.type } }
        val row = rows.firstOrNull { it.selected } ?: rows.firstOrNull() ?: return null
        val provider = AiProvider(row.id.toInt(), AiType.entries.first { it.id == row.type }, row.model, row.host, hasKey = row.encryptedKey.isNotEmpty())
        // An unreadable key, such as after a restore onto another phone, counts as none.
        return provider to (row.encryptedKey.takeIf { it.isNotEmpty() }?.let(Secrets::decrypt).orEmpty())
    }

    /** The saved key of provider [id], while it would still go to the same place. */
    suspend fun keyFor(id: Int, type: AiType, host: String): String {
        val row = dao.aiProviderList().firstOrNull { it.id == id.toLong() } ?: return ""
        if (row.type != type.id || (type.needsHost && row.host != host)) return ""
        return row.encryptedKey.takeIf { it.isNotEmpty() }?.let(Secrets::decrypt).orEmpty()
    }

    suspend fun replaceRecommendations(found: List<NewRecommendation>) = database.withTransaction {
        dao.clearAiRecommendations()
        dao.insertAiRecommendations(found.map { AiRecommendationRow(title = it.title, description = it.description, savings = it.savings) })
    }

    suspend fun deleteRecommendation(id: Int) = dao.deleteAiRecommendation(id.toLong())

    suspend fun hasProvider() = dao.aiProviderList().isNotEmpty()
}
