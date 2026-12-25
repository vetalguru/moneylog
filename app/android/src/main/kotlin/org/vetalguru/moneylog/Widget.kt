package org.vetalguru.moneylog

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import org.vetalguru.moneylog.screens.Glance

/** What can be spent today, and a purchase one tap away. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = manager.updateAppWidget(ids, views(context))

    companion object {
        /** The entry, with a category in the address when one was tapped. */
        const val ENTRY = "org.vetalguru.moneylog.ENTRY"
        private val categories = listOf(R.id.category_1, R.id.category_2, R.id.category_3)

        /** After any change of the records. */
        fun update(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, Widget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context))
        }

        internal fun views(context: Context): RemoteViews {
            val ui = (context.applicationContext as MoneylogApplication).ui
            val v = RemoteViews(context.packageName, R.layout.widget)
            v.setOnClickPendingIntent(R.id.widget, open(context, null))
            v.setOnClickPendingIntent(R.id.add, open(context, null))
            v.setContentDescription(R.id.add, ui.words.entry)
            if (ui.model.isNew) {
                v.setTextViewText(R.id.main, ui.words.welcome)
                categories.forEach { v.setViewVisibility(it, View.GONE) }
                return v
            }
            val g = Glance.of(ui.model.books, ui.words, LocalDate.now())
            v.setTextViewText(R.id.main, g.main)
            v.setTextViewText(R.id.below, g.below)
            v.setViewVisibility(R.id.below, if (g.below.isEmpty()) View.GONE else View.VISIBLE)
            categories.forEachIndexed { i, id ->
                val c = g.categories.getOrNull(i)
                v.setViewVisibility(id, if (c == null) View.GONE else View.VISIBLE)
                if (c != null) {
                    v.setTextViewText(id, c.name)
                    v.setOnClickPendingIntent(id, open(context, c.id))
                }
            }
            return v
        }

        private fun open(context: Context, category: String?): PendingIntent {
            // The address makes each button's intent one of its own.
            val intent = Intent(
                context,
                MainActivity::class.java,
            ).setAction(ENTRY).setData(Uri.fromParts("moneylog", category ?: "entry", null))
            if (category != null) intent.putExtra(ENTRY, category)
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
