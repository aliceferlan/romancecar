package com.example.romancecar

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class AutomationWorker(
    private val context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    companion object {
        private const val CHANNEL_ID = "romance_car_channel"
        private const val NOTIFICATION_ID = 1001
    }

    override suspend fun doWork(): Result {
        ensureNotificationChannel()

        android.util.Log.d("AutomationWorker", "doWork 開始")
        android.util.Log.d("AutomationWorker", "AccessibilityService: ${RomanceCarAccessibilityService.instance}")

        val engine = AutomationEngine(context)
        val result = engine.run()

        result.fold(
            onSuccess = { message ->
                notify("予約完了", message)
            },
            onFailure = { error ->
                notify("予約エラー", error.message ?: "不明なエラーが発生しました")
            }
        )

        // 成功・失敗どちらでも翌平日4:30を再スケジュール
        TaskScheduler.scheduleNext(context)

        return if (result.isSuccess) Result.success() else Result.failure()
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "ロマンスカー自動予約",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "自動予約の実行結果を通知します"
        }
        notificationManager().createNotificationChannel(channel)
    }

    private fun notify(title: String, text: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        notificationManager().notify(NOTIFICATION_ID, notification)
    }

    private fun notificationManager(): NotificationManager =
        context.getSystemService(NotificationManager::class.java)
}