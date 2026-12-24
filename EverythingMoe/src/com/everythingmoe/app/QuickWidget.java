package com.everythingmoe.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** The home screen widget: four one-tap shortcuts into the app. */
public class QuickWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_quick);
            bind(context, views, R.id.widget_home, HomeActivity.class, 1);
            bind(context, views, R.id.widget_files, MyFilesActivity.class, 2);
            bind(context, views, R.id.widget_downloads, DownloadsActivity.class, 3);
            bind(context, views, R.id.widget_toolbox, OfflineToolboxActivity.class, 4);
            manager.updateAppWidget(id, views);
        }
    }

    static void refresh(Context context) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            ComponentName name = new ComponentName(context, QuickWidget.class);
            int[] ids = manager.getAppWidgetIds(name);
            if (ids != null && ids.length > 0) {
                new QuickWidget().onUpdate(context, manager, ids);
            }
        } catch (Throwable bad) {
        }
    }

    private static void bind(Context context, RemoteViews views, int viewId,
                             Class<?> target, int code) {
        Intent intent = new Intent(context, target);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, code, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(viewId, pending);
    }
}
