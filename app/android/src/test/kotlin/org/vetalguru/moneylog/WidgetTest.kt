package org.vetalguru.moneylog

import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.vetalguru.moneylog.screens.Russian
import org.vetalguru.moneylog.screens.Source
import org.vetalguru.moneylog.ui.Tab

@RunWith(RobolectricTestRunner::class)
class WidgetTest {
    private val app: MoneylogApplication = ApplicationProvider.getApplicationContext()

    private fun shown(): View = Widget.views(app).apply(app, FrameLayout(app))
    private fun View.text(id: Int) = findViewById<TextView>(id).let { if (it.visibility == View.VISIBLE) it.text.toString() else null }

    @Test
    fun `shows the month and opens the entry with a category`() {
        assertEquals(app.ui.words.welcome, shown().text(R.id.main))
        val model = app.ui.model
        model.start(Russian, "Alex", 40, "")
        model.record(model.newEntry().copy(amount = "450", category = "car", source = Source.From("my-card")))
        val v = shown()
        assertEquals("Авто", v.text(R.id.category_1))
        assertTrue(v.text(R.id.main)!!.isNotEmpty())

        v.findViewById<View>(R.id.category_1).performClick()
        val intent: Intent = shadowOf(app).nextStartedActivity
        assertEquals("car", intent.getStringExtra(Widget.ENTRY))
        app.ui.tab = Tab.ACCOUNTS
        app.ui.goEntry("car")
        assertEquals(Tab.ENTRY, app.ui.tab)
        assertEquals("car", app.ui.entry.category)
    }
}
