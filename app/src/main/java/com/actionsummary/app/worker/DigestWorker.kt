package com.actionsummary.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.actionsummary.app.ActionSummaryApp
import com.actionsummary.app.data.repo.DigestExecutionOutcome

class DigestWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? ActionSummaryApp ?: return Result.failure()
        val settings = app.container.settingsStore.current()
        val isManual = inputData.getBoolean(DigestScheduler.KEY_IS_MANUAL, false)

        return when (val outcome = app.container.digestRepository.runDigest()) {
            is DigestExecutionOutcome.Success -> {
                if (outcome.itemsFound > 0 || settings.notifyWhenEmpty || isManual) {
                    val title = if (outcome.itemsFound > 0) {
                        "Action Summary: ${outcome.itemsFound} important item(s)"
                    } else {
                        "Action Summary: Nothing urgent today"
                    }
                    val body = "Scanned ${outcome.messagesScanned} message(s) from your tracked groups."
                    NotificationHelper.showDigestNotification(applicationContext, title, body)
                }
                Result.success()
            }

            is DigestExecutionOutcome.NoMessages -> {
                if (settings.notifyWhenEmpty && !isManual) {
                    NotificationHelper.showDigestNotification(
                        applicationContext,
                        "Action Summary: All quiet",
                        outcome.reason
                    )
                }
                Result.success()
            }

            is DigestExecutionOutcome.Failure -> {
                val transient = outcome.error.contains("Network error", ignoreCase = true) ||
                    outcome.error.contains("server issue", ignoreCase = true) ||
                    outcome.error.contains("429")
                if (transient && runAttemptCount < 2 && !isManual) {
                    Result.retry()
                } else {
                    if (!isManual) {
                        NotificationHelper.showDigestNotification(
                            applicationContext,
                            "Action Summary couldn't run",
                            outcome.error
                        )
                    }
                    Result.failure()
                }
            }
        }
    }
}
