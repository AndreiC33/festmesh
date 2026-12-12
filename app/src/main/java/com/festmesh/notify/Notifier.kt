package com.festmesh.notify

import com.festmesh.map.distanceMeters
import com.festmesh.map.distanceLabel
import com.festmesh.map.Venue
import com.festmesh.model.MySos
import com.festmesh.model.SosStatus
import com.festmesh.model.SosAlert
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.festmesh.MainActivity
import com.festmesh.R
import com.festmesh.map.MapSpot
import com.festmesh.mesh.MeshApi
import com.festmesh.model.ChatMessage
import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.model.MeetPoint
import com.festmesh.model.MeshEvent
import com.festmesh.state.AppState
import com.festmesh.ui.model.Alerts
import com.festmesh.ui.model.Badges
import com.festmesh.ui.model.Nav
import com.festmesh.ui.model.cleanText
import com.festmesh.ui.model.hopsLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Local notifications (no internet needed), one Android channel per kind, so people can mute
 * chat without muting SOS:
 *  - SOS        high importance, red, long vibration, tap -> map centred on the person
 *  - Meet ASAP  high importance, gold, "On my way" button answers right from the notification
 *  - Messages   one conversation notification (MessagingStyle), not shown while the chat is open
 *  - I'm here   default importance, tap -> map centred on the pin
 *
 * Started once per app process (Session.load). It keeps collecting AppState.events as long as
 * the process lives, which the mesh's foreground service keeps alive with the screen off.
 * Everything shown is cleaned first: names and texts come from other phones.
 */
object Notifier {
    const val EXTRA_OPEN = "festmesh.open"     // "chat" | "map" | "staff"
    const val EXTRA_LAT = "festmesh.lat"
    const val EXTRA_LON = "festmesh.lon"
    const val EXTRA_TITLE = "festmesh.title"
    const val EXTRA_SUB = "festmesh.sub"
    const val EXTRA_KIND = "festmesh.kind"

    private const val CH_SOS = "sos"
    private const val CH_MEET = "meet"
    private const val CH_MSG = "messages"
    private const val CH_HERE = "here"
    private const val CH_STAFF = "staff_sos"

    private const val ID_CHAT = 100
    private const val ACTION_COMING = "com.festmesh.action.MEET_COMING"
    private const val EXTRA_MEET_ID = "meet_id"
    private const val EXTRA_NOTIF_ID = "notif_id"
    private const val EXTRA_SOS_ID = "sos_id"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var app: Context? = null

    /** Last few chat lines for the conversation notification; cleared when the chat is opened. */
    private val unread = ArrayDeque<ChatMessage>()

    fun start(context: Context) {
        if (app != null) return
        val ctx = context.applicationContext
        app = ctx
        createChannels(ctx)

        // "On my way" button. Registered at runtime (not in the manifest, which is person A's
        // file); not exported, so other apps can't fake an answer.
        ContextCompat.registerReceiver(ctx, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val meetId = i.getLongExtra(EXTRA_MEET_ID, 0L)
                if (meetId != 0L) MeshApi.answerMeet(meetId, coming = true)
                if (i.hasExtra(EXTRA_SOS_ID)) MeshApi.answerSos(i.getLongExtra(EXTRA_SOS_ID, 0L))   // staff "On my way"
                NotificationManagerCompat.from(c).cancel(i.getIntExtra(EXTRA_NOTIF_ID, 0))
            }
        }, IntentFilter(ACTION_COMING), ContextCompat.RECEIVER_NOT_EXPORTED)

        scope.launch {
            AppState.events.collect { e ->
                when (e) {
                    is MeshEvent.SosReceived -> { Alerts.addSos(e.fromName, e.position); showSos(e.fromName, e.position) }
                    is MeshEvent.MeetReceived -> showMeet(e.fromName, e.point)
                    is MeshEvent.MessageReceived -> if (!Nav.chatVisible) { Badges.unreadChat.value++; showMessage(e.message) }
                    is MeshEvent.HereReceived -> showHere(e.friend)
                }
            }
        }

        // Staff phone: one alarm per new SOS call (sosAlerts is a list, so remember what we've shown).
        scope.launch {
            val shown = HashSet<Long>()
            AppState.sosAlerts.collect { list ->
                if (!AppState.staffMode.value) { shown.clear(); return@collect }
                list.filter { it.status != SosStatus.COMING && shown.add(it.msgId) }.forEach(::showStaffSos)
            }
        }

        // Sender: tell me when staff got my SOS and when someone is on the way (phone may be in a pocket).
        scope.launch {
            var last: Pair<Long, SosStatus>? = null
            AppState.mySos.collect { s ->
                if (s == null) return@collect
                val now = s.msgId to s.status
                if (now != last && s.status != SosStatus.SENT) showMySos(s)
                last = now
            }
        }
    }

    /** Called when the chat comes on screen. */
    fun clearChat() {
        unread.clear()
        app?.let { NotificationManagerCompat.from(it).cancel(ID_CHAT) }
    }

    // -----------------------------------------------------------------------------------------

    private fun showSos(fromName: String, at: GeoPoint) {
        val ctx = app ?: return
        val name = clean(fromName, 20)
        notify(ctx, idFor("sos:$name"), NotificationCompat.Builder(ctx, CH_SOS)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(Color.parseColor("#FF453A"))
            .setContentTitle("SOS from $name")
            .setContentText("$name needs help. Tap to see where.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVibrate(longArrayOf(0, 600, 200, 600, 200, 600))
            .setContentIntent(openMap(ctx, MapSpot(at, "SOS · $name", "Needs help", MapSpot.Kind.SOS), idFor("sos:$name")))
            .setAutoCancel(true))
    }

    private fun showStaffSos(a: SosAlert) {
        val ctx = app ?: return
        val name = clean(a.fromName, 20).ifBlank { "Someone" }
        val venue = runCatching { Venue.cached(ctx) }.getOrNull()
        val near = venue?.landmarks?.minByOrNull { distanceMeters(a.position, it.position) }
            ?.let { "${distanceLabel(distanceMeters(a.position, it.position))} from ${it.name}" }
        val id = idFor("staffsos:${a.msgId}")
        val coming = PendingIntent.getBroadcast(
            ctx, id,
            Intent(ACTION_COMING).setPackage(ctx.packageName).putExtra(EXTRA_SOS_ID, a.msgId).putExtra(EXTRA_NOTIF_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        notify(ctx, id, NotificationCompat.Builder(ctx, CH_STAFF)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(Color.parseColor("#FF453A"))
            .setContentTitle("SOS · $name needs help")
            .setContentText(listOfNotNull(near, hopsLabel(a.hops)).joinToString(" · "))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVibrate(longArrayOf(0, 600, 200, 600, 200, 600))
            .setContentIntent(PendingIntent.getActivity(ctx, id, launch(ctx).putExtra(EXTRA_OPEN, "staff"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .addAction(0, "On my way", coming)
            .setAutoCancel(true))
    }

    private fun showMySos(s: MySos) {
        val ctx = app ?: return
        val (title, text) = when (s.status) {
            SosStatus.COMING -> "Help is on the way" to "Festival staff are coming to you. Stay where you are if you can."
            else -> "Staff received your SOS" to "Festival staff have your location."
        }
        notify(ctx, idFor("mysos:${s.msgId}"), NotificationCompat.Builder(ctx, CH_SOS)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(Color.parseColor("#FF453A"))
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openMap(ctx, MapSpot(s.position, "Your SOS", title, MapSpot.Kind.SOS), idFor("mysos:${s.msgId}")))
            .setAutoCancel(true))
    }

    private fun showMeet(fromName: String, p: MeetPoint) {
        val ctx = app ?: return
        val name = clean(fromName, 20)
        val id = idFor("meet:${p.msgId}")
        val coming = PendingIntent.getBroadcast(
            ctx, id,
            Intent(ACTION_COMING).setPackage(ctx.packageName).putExtra(EXTRA_MEET_ID, p.msgId).putExtra(EXTRA_NOTIF_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        notify(ctx, id, NotificationCompat.Builder(ctx, CH_MEET)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(Color.parseColor("#FFC94D"))
            .setContentTitle("$name: meet ASAP")
            .setContentText(clean(p.label, 60))
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openMap(ctx, MapSpot(p.position, clean(p.label, 60), "$name asked · ASAP", MapSpot.Kind.MEET), id))
            .addAction(0, "On my way", coming)
            .setAutoCancel(true))
    }

    private fun showMessage(m: ChatMessage) {
        val ctx = app ?: return
        unread.addLast(m)
        while (unread.size > 6) unread.removeFirst()
        val me = Person.Builder().setName("You").build()
        val style = NotificationCompat.MessagingStyle(me)
            .setConversationTitle(AppState.group.value?.name?.let { clean(it, 32) } ?: "Crew")
            .setGroupConversation(true)
        unread.forEach { u ->
            style.addMessage(clean(u.text, 280), u.timestamp * 1000, Person.Builder().setName(clean(u.senderName, 20)).build())
        }
        notify(ctx, ID_CHAT, NotificationCompat.Builder(ctx, CH_MSG)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(Color.parseColor("#00FF00"))
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openChat(ctx))
            .setOnlyAlertOnce(false)
            .setAutoCancel(true))
    }

    private fun showHere(f: Friend) {
        val ctx = app ?: return
        val name = clean(f.name, 20)
        val note = f.note?.let { clean(it, 60) }?.takeIf { it.isNotBlank() }
        val id = idFor("here:${f.senderId}") // one per friend: a newer pin replaces the older one
        notify(ctx, id, NotificationCompat.Builder(ctx, CH_HERE)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(Color.parseColor("#E24CF8"))
            .setContentTitle("$name is here")
            .setContentText(listOfNotNull(note, hopsLabel(f.hops)).joinToString(" · "))
            .setContentIntent(openMap(ctx, MapSpot(f.position, "$name is here", note, MapSpot.Kind.HERE), id))
            .setAutoCancel(true))
    }

    // -----------------------------------------------------------------------------------------

    private fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_SOS, "SOS from your crew", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Someone in your crew needs help"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 200, 600, 200, 600)
                lightColor = Color.RED
                enableLights(true)
            },
            NotificationChannel(CH_STAFF, "SOS calls (staff phones)", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Someone at the festival needs help. Only on staff phones."
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 200, 600, 200, 600)
                lightColor = Color.RED
                enableLights(true)
            },
            NotificationChannel(CH_MEET, "Meet ASAP", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A friend asks the crew to meet"
            },
            NotificationChannel(CH_MSG, "Crew chat", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "New messages from your crew"
            },
            NotificationChannel(CH_HERE, "\"I'm here\" pins", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A friend shared where they are"
            },
        ))
    }

    private fun notify(ctx: Context, id: Int, b: NotificationCompat.Builder) {
        // Android 13+: no permission -> skip quietly (the app still shows everything inside).
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        try {
            NotificationManagerCompat.from(ctx).notify(id, b.build())
        } catch (_: SecurityException) {
        }
    }

    private fun openChat(ctx: Context): PendingIntent =
        PendingIntent.getActivity(ctx, ID_CHAT, launch(ctx).putExtra(EXTRA_OPEN, "chat"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun openMap(ctx: Context, spot: MapSpot, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, requestCode,
            launch(ctx).putExtra(EXTRA_OPEN, "map")
                .putExtra(EXTRA_LAT, spot.position.lat).putExtra(EXTRA_LON, spot.position.lon)
                .putExtra(EXTRA_TITLE, spot.title).putExtra(EXTRA_SUB, spot.subtitle).putExtra(EXTRA_KIND, spot.kind.name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun launch(ctx: Context) = Intent(ctx, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    private fun idFor(key: String) = 1000 + (key.hashCode() and 0x7FFFFFF)

    /** Text from other phones: no line breaks or control characters, short. */
    private fun clean(s: String, maxBytes: Int) = cleanText(s, maxBytes).trim()
}
