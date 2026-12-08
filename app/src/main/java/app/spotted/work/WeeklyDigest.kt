package app.spotted.work

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.spotted.MainActivity
import app.spotted.R
import app.spotted.SpottedApp
import app.spotted.core.Shadow
import app.spotted.ui.money
import app.spotted.ui.signedMoney
import app.spotted.widget.WidgetSnapshot
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

/** Sunday evening: who got your money this week, and how the shadow portfolio did. */
class WeeklyDigest(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SpottedApp
        app.repo.refresh()
        compose(app)?.let { (title, body) -> notify(app, title, body) }
        return Result.success()
    }

    companion object {
        private const val CHANNEL = "weekly"

        /** Title and text of the digest, or null when there is nothing to say yet. */
        suspend fun compose(app: SpottedApp): Pair<String, String>? {
            val scans = app.store.loadNow()
            val market = app.repo.market.value
            val all = Shadow.build(scans, market)
            WidgetSnapshot.publish(app, all, app.repo.catalog)
            val weekAgo = LocalDate.now().minusDays(7)
            val week = Shadow.build(scans.filter { runCatching { !LocalDate.parse(it.day).isBefore(weekAgo) }.getOrDefault(false) }, market)
            val top = all.positions.filter { it.spentUsd > 0 }.maxByOrNull { it.gain }
            val topName = top?.let { app.repo.catalog.byTicker[it.t]?.short }
            return when {
                week.spentUsd > 0 -> "This week: ${money(week.spentUsd)} to ${week.positions.count { it.spentUsd > 0 }} companies" to
                    "As their stock instead: ${signedMoney(all.gain)} on ${money(all.spentUsd)} so far." + (topName?.let { " Best: $it." } ?: "")
                all.spentUsd > 0 -> "If you'd owned what you bought: ${money(all.valueUsd)}" to
                    "${signedMoney(all.gain)} on ${money(all.spentUsd)} spent." + (topName?.let { " $it did best." } ?: "") + " Scan this week's receipts to keep it honest."
                else -> null
            }
        }

        fun schedule(context: Context) {
            val now = LocalDateTime.now()
            var next = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).withHour(18).withMinute(0).withSecond(0)
            if (!next.isAfter(now)) next = next.plusWeeks(1)
            val req = PeriodicWorkRequestBuilder<WeeklyDigest>(7, TimeUnit.DAYS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("weekly-digest", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        @SuppressLint("MissingPermission")
        fun notify(context: Context, title: String, body: String) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Weekly digest", NotificationManager.IMPORTANCE_DEFAULT))
            val pi = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_spotted)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(7, n)
        }
    }
}
