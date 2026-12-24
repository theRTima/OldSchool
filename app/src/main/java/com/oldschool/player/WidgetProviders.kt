package com.oldschool.player

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context

class WidgetToggleProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
        Widgets.updateAll(context!!)
    }
}

class WidgetNowPlayingProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
        Widgets.updateAll(context!!)
    }
}

class WidgetPlayerProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
        Widgets.updateAll(context!!)
    }
}

class WidgetRecordProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager?, appWidgetIds: IntArray?) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context?) {
        Widgets.updateAll(context!!)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle?
    ) {
        Widgets.updateRecordWidget(context, appWidgetManager, appWidgetId)
    }
}
