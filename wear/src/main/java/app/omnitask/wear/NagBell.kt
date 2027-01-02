package app.omnitask.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import app.omnitask.model.NagDeck
import app.omnitask.model.tr
import app.omnitask.time.*
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate

/**
 * The phone's deck of unfinished work on the watch ([NagDeck]): one buzz and [NagRingActivity] when it comes up on a phone
 * nobody is using. Answers go to the phone, which writes the notes; out of reach, they go when it is back.
 */
object NagBell {
    private const val TAG = "NagBell"
    private const val PREFS = "nag"
    private const val KEY_DECK = "deck"
    private const val CHANNEL = "nag"
    private const val NOTIFICATION = 7

    /** A deck that reaches the watch later than this is old news, and the phone asks again at its next time. */
    private const val FRESH_MS = 10 * 60_000L

    private val state = MutableStateFlow<NagDeck.Deck?>(null)

    /** The deck as it is now, for the screen. */
    val deck: StateFlow<NagDeck.Deck?> = state.asStateFlow()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The deck kept, read again when this app was closed since. */
    @Synchronized
    fun load(context: Context): NagDeck.Deck? = state.value ?: NagDeck.parse(prefs(context).getString(KEY_DECK, null)).also { state.value = it }

    private fun keep(context: Context, deck: NagDeck.Deck) {
        prefs(context).edit().putString(KEY_DECK, NagDeck.render(deck)).commit()
        state.value = deck
    }

    @Synchronized
    fun fromPhone(context: Context, map: DataMap) {
        PunchBell.words()
        val sent = NagDeck.parse(map.getString(NagDeck.KEY)) ?: return Unit.also { Log.w(TAG, "the phone's deck cannot be read") }
        val mine = load(context)
        val deck = NagDeck.onWatch(mine, sent)
        keep(context, deck)
        when {
            deck.over -> clear(context)
            mine?.id != deck.id && deck.rings && System.currentTimeMillis() - deck.at < FRESH_MS -> ring(context, deck)
        }
    }

    private fun ring(context: Context, deck: NagDeck.Deck) {
        val card = deck.current ?: return
        val notes = context.getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("เตือนงานค้าง", "Unfinished work"), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        val screen = PendingIntent.getActivity(
            context, 6, Intent(context, NagRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // A new one each time: Android opens the screen only for a notification that is added.
        notes.cancel(NOTIFICATION)
        notes.notify(
            NOTIFICATION,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(card.title)
                .setContentText(NagDeck.shortLine(card))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(screen)
                .setFullScreenIntent(screen, true)
                .setAutoCancel(true)
                .setTimeoutAfter(FRESH_MS)
                .build(),
        )
    }

    fun clear(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)

    /** Whether the deck kept is of today; an older one takes no more answers. */
    fun isToday(deck: NagDeck.Deck): Boolean = deck.today == LocalDate.now().toEpochDays()

    /** [card] answered here. */
    @Synchronized
    fun say(context: Context, card: NagDeck.Card, answer: NagDeck.Answer) {
        val deck = load(context)?.takeIf(::isToday) ?: return
        val next = deck.say(card.id, answer)
        if (next == deck) return
        keep(context, next)
        tell(context, NagDeck.tapsOf(next))
    }

    /** "เริ่มงานแรก": the phone gets [card] ready to open. */
    @Synchronized
    fun start(context: Context, card: NagDeck.Card) {
        val deck = load(context) ?: return
        tell(context, NagDeck.tapsOf(deck, start = card.id))
    }

    // One item holds them all, as writing it replaces what is still on its way.
    private fun tell(context: Context, taps: NagDeck.Taps) {
        val request = PutDataMapRequest.create(NagDeck.TO_PHONE).apply { dataMap.putString(NagDeck.KEY, NagDeck.renderTaps(taps)) }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(context).putDataItem(request).addOnFailureListener { Log.w(TAG, "it did not go to the phone", it) }
    }
}
