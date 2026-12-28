package com.oldschool.player

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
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
