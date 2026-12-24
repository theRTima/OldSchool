package com.oldschool.player

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context

class WidgetToggleProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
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
}

class WidgetPlayerProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
        context?.let { Widgets.updateAll(it) }
    }
}

class WidgetRecordProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
        context?.let { Widgets.updateAll(it) }
    }

}
