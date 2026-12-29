package dev.hyperqcy.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import dev.hyperqcy.MainActivity
import dev.hyperqcy.R
import dev.hyperqcy.appText
import dev.hyperqcy.monitor.HeadsetActionReceiver
import dev.hyperqcy.monitor.HeadsetSnapshot
import dev.hyperqcy.monitor.HeadsetSurfaces
import dev.hyperqcy.protocol.NoiseMode

/** Home screen widget with the battery levels and the three noise modes. */
class HeadsetWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = views(context, HeadsetSurfaces.current(context))
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    internal enum class Form { BUTTONS, LOW, TALL }

    companion object {
        fun component(context: Context) = ComponentName(context, HeadsetWidget::class.java)

        fun refresh(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context) ?: return
                if (manager.getAppWidgetIds(component(context)).isEmpty()) return
                manager.updateAppWidget(
                    component(context),
                    views(context, HeadsetSurfaces.current(context)),
                )
            }
        }

        /** Smaller forms leave text out, so the buttons keep a size one can hit. */
        internal fun views(context: Context, snapshot: HeadsetSnapshot): RemoteViews = RemoteViews(
            mapOf(
                SizeF(180f, 50f) to views(context, snapshot, Form.BUTTONS),
                SizeF(180f, 72f) to views(context, snapshot, Form.LOW),
                SizeF(180f, 122f) to views(context, snapshot, Form.TALL),
            ),
        )

        internal fun views(context: Context, snapshot: HeadsetSnapshot, form: Form): RemoteViews {
            val views = RemoteViews(
                context.packageName,
                if (form == Form.TALL) R.layout.widget_headset else R.layout.widget_headset_low,
            )
            val battery = snapshot.batteryLine()?.let(context::appText)
            val status = context.appText(
                when {
                    snapshot.connected -> "Connected"
                    snapshot.connecting -> "Connecting…"
                    else -> "Not connected"
                },
            )
            if (form == Form.TALL) {
                views.setTextViewText(R.id.widget_name, snapshot.name ?: context.appText("QCY headset"))
                views.setTextViewText(R.id.widget_status, status)
                views.setTextViewText(R.id.widget_battery, battery.orEmpty())
                views.setViewVisibility(
                    R.id.widget_battery,
                    if (battery == null) View.GONE else View.VISIBLE,
                )
            } else {
                views.setTextViewText(R.id.widget_battery, battery?.takeIf { snapshot.connected } ?: status)
                views.setViewVisibility(
                    R.id.widget_battery,
                    if (form == Form.LOW) View.VISIBLE else View.GONE,
                )
            }
            val app = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(android.R.id.background, app)

            buttons.forEach { (id, mode, label) ->
                val on = snapshot.noiseMode == mode
                val text = context.appText(label)
                views.setTextViewText(id, text)
                views.setInt(
                    id,
                    "setBackgroundResource",
                    if (on) R.drawable.widget_button_on else R.drawable.widget_button,
                )
                views.setColor(
                    id,
                    "setTextColor",
                    if (on) R.color.widget_on_accent else R.color.widget_text,
                )
                views.setOnClickPendingIntent(id, HeadsetActionReceiver.noiseMode(context, mode))
            }
            return views
        }

        private val buttons = listOf(
            Triple(R.id.widget_anc, NoiseMode.ANC, "ANC"),
            Triple(R.id.widget_transparency, NoiseMode.TRANSPARENCY, "Transparency"),
            Triple(R.id.widget_off, NoiseMode.OFF, "Off"),
        )
    }
}
