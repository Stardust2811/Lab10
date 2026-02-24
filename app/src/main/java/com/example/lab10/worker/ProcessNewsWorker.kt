package com.example.lab10.worker

import android.content.Context
import android.media.AudioManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.lab10.data.NewsRepository

class ProcessNewsWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!isSilentMode()) {
            return Result.failure()
        }

        val rawJson = inputData.getString("raw_news_json") ?: return Result.failure()

        return try {
            setProgress(workDataOf("progress" to 50))
            val repository = NewsRepository()
            val processedJson = repository.processNewsJson(rawJson)
            setProgress(workDataOf("progress" to 70))

            val output = workDataOf(
                "processed_news_json" to processedJson
            )
            Result.success(output)
        } catch (e: Exception) {
            retryOrFail()
        }
    }

    private fun isSilentMode(): Boolean {
        val audioManager = applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val ringerMode = audioManager.ringerMode
        return ringerMode == AudioManager.RINGER_MODE_SILENT
    }

    private fun retryOrFail(maxRetries: Int = 3): Result {
        return if (runAttemptCount >= maxRetries) {
            Result.failure()
        } else {
            Result.retry()
        }
    }
}


