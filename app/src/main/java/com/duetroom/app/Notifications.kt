package com.duetroom.app

import android.Manifest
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
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

const val EXTRA_ROOM_ID = "room_id"
private const val CHANNEL_MESSAGES = "messages"
private const val CHANNEL_MENTIONS = "mentions"
private const val WORK_NAME = "duet-room-poll"

object Notifier {
    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_MESSAGES, "새 메시지", NotificationManager.IMPORTANCE_DEFAULT),
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_MENTIONS, "나를 부른 메시지", NotificationManager.IMPORTANCE_HIGH),
            )
        }
    }

    private fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun notifyRoom(ctx: Context, room: Room, newCount: Int, mentions: Int) {
        if (!canNotify(ctx)) return
        ensureChannels(ctx)
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_ROOM_ID, room.id)
        }
        val pi = PendingIntent.getActivity(
            ctx,
            room.id.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = room.name.ifBlank { room.id }
        val text = if (mentions > 0) {
            "나를 부른 메시지 ${mentions}개 · 새 메시지 ${newCount}개"
        } else {
            "새 메시지 ${newCount}개"
        }
        val n = NotificationCompat.Builder(ctx, if (mentions > 0) CHANNEL_MENTIONS else CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(if (mentions > 0) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(room.id.hashCode(), n)
        } catch (_: SecurityException) {
        }
    }

    fun cancelRoom(ctx: Context, roomId: String) {
        NotificationManagerCompat.from(ctx).cancel(roomId.hashCode())
    }

    /** Android allows background checks every 15 minutes at the shortest. */
    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<PollWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            req,
        )
    }

    fun unschedule(ctx: Context) {
        WorkManager.getInstance(ctx).cancelUniqueWork(WORK_NAME)
    }
}

/**
 * Background check. Uses only the room list and room status, which do
 * not move read receipts, so checking never marks messages as read.
 */
class PollWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val api = Prefs.api(ctx) ?: return Result.success()
        val me = Prefs.me(ctx) ?: return Result.success()
        return try {
            for (room in api.rooms()) {
                val seen = Prefs.seenCount(ctx, room.id)
                if (seen < 0) {
                    Prefs.setSeen(ctx, room.id, room.messageCount)
                    continue
                }
                if (room.messageCount <= seen) continue
                val status = api.status(room.id)
                val mine = status.participants.firstOrNull { it.id == me.id }
                val lastWasMine = mine?.lastMessageAt != null && mine.lastMessageAt == status.lastActivityAt
                if (!lastWasMine) {
                    Notifier.notifyRoom(ctx, room, room.messageCount - seen, status.mentionsForMe)
                }
                Prefs.setSeen(ctx, room.id, room.messageCount)
            }
            Result.success()
        } catch (e: ApiException) {
            if (e.code == 401) Result.success() else Result.retry()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
