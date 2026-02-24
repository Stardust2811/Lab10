package com.example.lab10.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.lab10.worker.DownloadNewsWorker
import com.example.lab10.worker.ProcessNewsWorker
import com.example.lab10.worker.SaveNewsWorker
import java.util.concurrent.TimeUnit

class NewsViewModel(application: Application) : AndroidViewModel(application) {

    private val workManager = WorkManager.getInstance(application)

    private val SYNC_WORK_NAME = "news_sync_work"
    private val SEQUENTIAL_CHAIN_NAME = "news_chain_sequential"
    private val PARALLEL_CHAIN_NAME = "news_chain_parallel"

    private val _syncStatus = MutableLiveData("Ожидание...")
    val syncStatus: LiveData<String> = _syncStatus

    private val _syncProgress = MutableLiveData(0)
    val syncProgress: LiveData<Int> = _syncProgress

    fun startPeriodicSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .setRequiresCharging(true)
            .build()

        val syncRequest = PeriodicWorkRequestBuilder<DownloadNewsWorker>(
            6, TimeUnit.HOURS,
            15, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .addTag("news_sync_tag")
            .build()

        workManager.enqueueUniquePeriodicWork(
            SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            syncRequest
        )

        _syncStatus.value = "Синхронизация запланирована (6ч, Wi-Fi, Зарядка)"
    }

    fun cancelSync() {
        workManager.cancelUniqueWork(SYNC_WORK_NAME)
        workManager.cancelUniqueWork(SEQUENTIAL_CHAIN_NAME)
        workManager.cancelUniqueWork(PARALLEL_CHAIN_NAME)
        _syncStatus.value = "Синхронизация отменена"
        _syncProgress.value = 0
    }

    fun runSingleSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val download = OneTimeWorkRequestBuilder<DownloadNewsWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                10,
                TimeUnit.SECONDS
            )
            .addTag("news_chain_step")
            .build()

        val process = OneTimeWorkRequestBuilder<ProcessNewsWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                10,
                TimeUnit.SECONDS
            )
            .addTag("news_chain_step")
            .build()

        val save = OneTimeWorkRequestBuilder<SaveNewsWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                10,
                TimeUnit.SECONDS
            )
            .addTag("news_chain_step")
            .build()

        workManager.beginUniqueWork(
            SEQUENTIAL_CHAIN_NAME,
            ExistingWorkPolicy.REPLACE,
            download
        )
            .then(process)
            .then(save)
            .enqueue()

        _syncStatus.value = "Цепочка: загрузка → обработка → сохранение"
        observeSequentialChain()
    }

    fun runParallelChain() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val download = OneTimeWorkRequestBuilder<DownloadNewsWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                10,
                TimeUnit.SECONDS
            )
            .addTag("news_chain_step")
            .build()

        val process1 = OneTimeWorkRequestBuilder<ProcessNewsWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                10,
                TimeUnit.SECONDS
            )
            .addTag("news_chain_step")
            .build()

        val process2 = OneTimeWorkRequestBuilder<ProcessNewsWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                10,
                TimeUnit.SECONDS
            )
            .addTag("news_chain_step")
            .build()

        val save1 = OneTimeWorkRequestBuilder<SaveNewsWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                10,
                TimeUnit.SECONDS
            )
            .addTag("news_chain_step")
            .build()

        val save2 = OneTimeWorkRequestBuilder<SaveNewsWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                10,
                TimeUnit.SECONDS
            )
            .addTag("news_chain_step")
            .build()

        workManager.beginUniqueWork(
            PARALLEL_CHAIN_NAME,
            ExistingWorkPolicy.REPLACE,
            download
        )
            .then(listOf(process1, process2))
            .then(listOf(save1, save2))
            .enqueue()

        _syncStatus.value = "Параллельная цепочка: две ветки обработки"
        observeParallelChain()
    }

    private fun observeSequentialChain() {
        workManager.getWorkInfosForUniqueWorkLiveData(SEQUENTIAL_CHAIN_NAME)
            .observeForever { workInfos ->
                if (workInfos.isNullOrEmpty()) return@observeForever

                val running = workInfos.find { it.state == WorkInfo.State.RUNNING }
                val current = running ?: workInfos.last()

                val progressValue = current.progress.getInt("progress", _syncProgress.value ?: 0)
                _syncProgress.postValue(progressValue)

                when (current.state) {
                    WorkInfo.State.ENQUEUED -> _syncStatus.postValue("Цепочка в очереди...")
                    WorkInfo.State.RUNNING -> _syncStatus.postValue("Выполняется цепочка...")
                    WorkInfo.State.SUCCEEDED -> {
                        val output = current.outputData
                        val saveTime = output.getString("save_time")
                        val savedCount = output.getInt("saved_count", 0)
                        if (saveTime != null) {
                            _syncStatus.postValue("Успех: сохранено $savedCount новостей ($saveTime)")
                        } else {
                            _syncStatus.postValue("Цепочка успешно завершена")
                        }
                    }
                    WorkInfo.State.FAILED -> _syncStatus.postValue("Ошибка при выполнении цепочки")
                    WorkInfo.State.CANCELLED -> _syncStatus.postValue("Цепочка отменена")
                    else -> {}
                }
            }
    }

    private fun observeParallelChain() {
        workManager.getWorkInfosForUniqueWorkLiveData(PARALLEL_CHAIN_NAME)
            .observeForever { workInfos ->
                if (workInfos.isNullOrEmpty()) return@observeForever

                val completed = workInfos.count { it.state == WorkInfo.State.SUCCEEDED }
                val total = workInfos.size
                val running = workInfos.count { it.state == WorkInfo.State.RUNNING }

                val baseProgress = if (total > 0) (completed * 100) / total else 0
                val extra = if (running > 0 && total > 0) (100 / total) / 2 else 0
                _syncProgress.postValue(baseProgress + extra)

                val hasFailed = workInfos.any { it.state == WorkInfo.State.FAILED }
                val allSucceeded = workInfos.all { it.state == WorkInfo.State.SUCCEEDED }

                when {
                    hasFailed -> _syncStatus.postValue("Ошибка в параллельной цепочке")
                    allSucceeded -> _syncStatus.postValue("Параллельная цепочка завершена")
                    else -> _syncStatus.postValue("Выполняется параллельная цепочка...")
                }
            }
    }
}

