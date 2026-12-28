package com.oldschool.player

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

class WidgetToggleProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
        context?.let { Widgets.updateAll(it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context?, appWidgetManager: AppWidgetManager?, appWidgetId: Int, newOptions: Bundle?) {
        context?.let { Widgets.updateAll(it) }
    }
}

class WidgetNowPlayingProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
        context?.let { Widgets.updateAll(it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context?, appWidgetManager: AppWidgetManager?, appWidgetId: Int, newOptions: Bundle?) {
        context?.let { Widgets.updateAll(it) }
    }
}

class WidgetPlayerProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
        context?.let { Widgets.updateAll(it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context?, appWidgetManager: AppWidgetManager?, appWidgetId: Int, newOptions: Bundle?) {
        context?.let { Widgets.updateAll(it) }
    }
}

class WidgetRecordProvider : AppWidgetProvider() {
    companion object {
        const val ACTION_PLAY_ALBUM = "com.oldschool.player.widget.PLAY_ALBUM"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == ACTION_PLAY_ALBUM) {
            val path = intent.getStringExtra(PlayerService.EXTRA_ALBUM)
            if (context != null && !path.isNullOrEmpty()) {
                PlayerService.command(context, PlayerService.ACTION_PLAY, album = path)
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
        context?.let { Widgets.updateAll(it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context?, appWidgetManager: AppWidgetManager?, appWidgetId: Int, newOptions: Bundle?) {
        context?.let { Widgets.updateAll(it) }
    }

}
