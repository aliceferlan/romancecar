package com.example.romancecar

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object TaskScheduler {

    private const val WORK_NAME = "romance_car_automation"
    private val TARGET_TIME = LocalTime.of(4, 30)

    fun scheduleNext(context: Context) {
        val now = LocalDateTime.now(ZoneId.systemDefault())
        val next = nextWeekdayAt430(now)
        val delayMs = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() -
                System.currentTimeMillis()

        val request = OneTimeWorkRequestBuilder<AutomationWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<AutomationWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "${WORK_NAME}_manual",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    private fun nextWeekdayAt430(from: LocalDateTime): LocalDateTime {
        var date = from.toLocalDate().plusDays(1)
        while (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY) {
            date = date.plusDays(1)
        }
        return LocalDateTime.of(date, TARGET_TIME)
    }
}