package com.corewatch.companion.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.corewatch.companion.CoreWatchApp
import com.corewatch.companion.MainActivity
import com.corewatch.companion.R
import com.corewatch.companion.insights.Insights

/** Four numbers of today on the home screen. A tap opens the Today tab. */
class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Starts the app's hub when it isn't running; that fills the widget as soon as the numbers are ready.
        val hub = (context.applicationContext as CoreWatchApp).hub
        manager.updateAppWidget(ids, views(context, hub.insights.value))
    }

    companion object {
        fun update(context: Context, x: Insights) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context, x))
        }

        /** Asks the home screen to add the widget; the user sees a preview and decides. False when it can't. */
        fun offer(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            return manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(ComponentName(context, TodayWidget::class.java), null, null)
        }

        /** Debug builds: the widget as a picture, to check it without changing the home screen. */
        fun picture(context: Context, x: Insights?, widthPx: Int, heightPx: Int): android.graphics.Bitmap {
            val v = views(context, x).apply(context, android.widget.FrameLayout(context))
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec(widthPx, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(heightPx, android.view.View.MeasureSpec.EXACTLY))
            v.layout(0, 0, widthPx, heightPx)
            return android.graphics.Bitmap.createBitmap(widthPx, heightPx, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
        }

        private fun views(context: Context, x: Insights?): RemoteViews = RemoteViews(context.packageName, R.layout.widget_today).apply {
            val open = Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_PAGE, MainActivity.PAGE_TODAY)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 41, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            if (x == null) return@apply
            setTextViewText(R.id.w_ready, x.readiness?.score?.toString() ?: "--")
            setTextViewText(R.id.w_energy, x.energy.lastOrNull()?.level?.toInt()?.toString() ?: "--")
            setTextViewText(R.id.w_steps, "%,d".format(x.today.steps))
            setTextViewText(R.id.w_sleep, x.today.sleepMin?.let { "%d:%02d".format(it / 60, it % 60) } ?: "--")
        }
    }
}
