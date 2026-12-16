package com.nyota.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nyota.tv.dream.NyotaSkyView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NyotaSkyViewTest {

    @Test
    fun drawsAStarfieldWithoutCrashing() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val view = NyotaSkyView(context)
        val w = 960
        val h = 540
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, w, h)

        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // Several frames: exercises twinkle, the hero star and the clock path.
        repeat(5) { view.draw(Canvas(bitmap)) }

        val background = context.getColor(R.color.nyota_background)
        var lit = 0
        for (y in 0 until h step 3) {
            for (x in 0 until w step 3) {
                if (bitmap.getPixel(x, y) != background) lit++
            }
        }
        assertTrue("expected stars/clock on a dark sky, lit samples=$lit", lit > 20)
        // The sky must stay mostly dark: it is a night sky, not a wallpaper.
        val total = (w / 3) * (h / 3)
        assertTrue("sky too bright: $lit of $total samples lit", lit < total / 4)
        assertTrue(Color.alpha(bitmap.getPixel(0, 0)) == 255)
    }
}
