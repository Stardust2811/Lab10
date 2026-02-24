package com.example.lab10.data

import kotlinx.coroutines.delay
import java.util.Date

/**
 * Репозиторий для работы с новостями.
 * В реальном приложении здесь была бы логика работы с API и базой данных.
 */
class NewsRepository {
    
    /**
     * Симулирует получение свежих новостей.
     */
    suspend fun syncNews(): Pair<String, Int> {
        // Имитируем сетевую задержку
        delay(2000)

        val syncTime = Date().toString()
        val newsCount = (1..15).random()

        return syncTime to newsCount
    }

    suspend fun downloadNewsJson(): String {
        delay(1500)
        val count = (5..10).random()
        val items = (1..count).map { index ->
            """{"id":$index,"title":"News $index","category":"general"}"""
        }
        return "[${items.joinToString(",")}]"
    }

    suspend fun processNewsJson(rawJson: String): String {
        delay(1000)
        val tagged = rawJson.removeSuffix("]")
            .removePrefix("[")
            .split("}")
            .filter { it.isNotBlank() }
            .joinToString(",") { item ->
                val normalized = if (item.trim().startsWith("{")) item.trim() else "{${item.trim().trimStart(',')}}"
                if (normalized.contains("\"category\":\"general\"")) {
                    normalized.replace("\"category\":\"general\"", "\"category\":\"processed\"")
                } else {
                    normalized
                }
            }
        return "[$tagged]"
    }

    suspend fun saveNewsToDatabase(processedJson: String): Pair<String, Int> {
        delay(1500)
        val itemsCount = if (processedJson.isBlank() || processedJson == "[]") {
            0
        } else {
            processedJson.count { it == '{' }
        }
        val saveTime = Date().toString()
        return saveTime to itemsCount
    }
}

