package org.vetalguru.babylog.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the widget (kept as the android-screenshots artifact): at rest, while a feeding runs, while asleep, in the dark, and small. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w392dp-h850dp-port-xhdpi")
class WidgetScreenshotsTest {
    private val now = 1_797_969_600_000L
    private val out = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
    private val rest = WidgetModel("kid", "Anna", mapOf("feeding" to now - 7_800_000, "sleep" to now - 2_400_000, "diaper" to now - 2_100_000), null, "right", birthDate = "2026-12-04")

    private fun save(model: WidgetModel, name: String, wDp: Int = 300, hDp: Int = 280) {
        val context: Context = ApplicationProvider.getApplicationContext()
        val view = BabyWidget.views(context, model, now, SystemClock.elapsedRealtime()).apply(context, FrameLayout(context))
        val density = context.resources.displayMetrics.density
        // A 3x3 widget on a phone is about 300 by 280 dp; a 3x2 one about 280 by 190.
        val w = (wDp * density).toInt()
        val h = (hDp * density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun atRestWhileFeedingAndAsleep() {
        save(rest, "widget-1-rest")
        save(rest.copy(feedingSince = now - 720_000, feedingSide = "left"), "widget-2-feeding")
        save(rest.copy(sleepingSince = now - 3_900_000), "widget-3-asleep")
        save(rest, "widget-5-small", 280, 190)
    }

    @Test
    fun inTheDarkInRussian() {
        RuntimeEnvironment.setQualifiers("+ru-night")
        save(rest, "widget-4-dark-ru")
    }
}
