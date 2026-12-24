package app.omnitask.facetest

import android.os.Parcel
import android.os.Parcelable
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/** Asks for the pictures the way the watch does, and packs the answer the way it is sent to the watch face. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class DialPictureTest {
    private fun send(source: DialPicture, type: ComplicationType) {
        val answer = runBlocking { source.onComplicationRequest(ComplicationRequest(1, type, false)) }
        call(answer, "validate")
        val wire = call(answer, "asWireComplicationData") as Parcelable
        val parcel = Parcel.obtain()
        wire.writeToParcel(parcel, 0)
        val size = parcel.dataSize()
        parcel.recycle()
        val covered = answer.timelineEntries.last().validity.end.epochSecond - Instant.now().epochSecond
        println("$type: ${answer.timelineEntries.size} pictures, $size bytes, ${covered / 60} minutes ahead")
        assertTrue("$size bytes will not fit in one message", size < 900_000)
        assertTrue("only $covered seconds ahead", covered > 35 * 60)
    }

    /** Both are internal to the library, which calls them just before it sends the answer. */
    private fun call(answer: ComplicationDataTimeline, name: String): Any? =
        answer.javaClass.methods.first { it.name.startsWith(name) }.invoke(answer)

    @Test fun theBigPictureCanBeSent() = send(Robolectric.setupService(BigPicture::class.java), ComplicationType.PHOTO_IMAGE)

    @Test fun theSmallPictureCanBeSent() = send(Robolectric.setupService(SmallPicture::class.java), ComplicationType.SMALL_IMAGE)
}
