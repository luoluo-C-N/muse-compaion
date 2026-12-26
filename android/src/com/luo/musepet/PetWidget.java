package com.luo.musepet;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** 桌面小组件轻量版：显示她在做什么 + 最后一句话，点开直达小屋。只读展示，无操控。 */
public class PetWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) manager.updateAppWidget(id, buildViews(context));
    }

    public static void updateAll(Context context) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, PetWidget.class));
            for (int id : ids) manager.updateAppWidget(id, buildViews(context));
        } catch (Exception ignored) {}
    }

    private static RemoteViews buildViews(Context context) {
        Prefs prefs = new Prefs(context);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_pet);
        boolean muted = System.currentTimeMillis() < prefs.mutedUntil();
        String status = prefs.token().isEmpty() ? "等你配对"
                : prefs.paused() ? "休息中"
                : muted ? "安静中"
                : prefs.isNightQuietNow() ? "小声陪你"
                : "在陪你";
        views.setTextViewText(R.id.widget_status, "Muse · " + status);
        String last = prefs.lastLine();
        views.setTextViewText(R.id.widget_line,
                last == null || last.isEmpty() ? "回到桌面，我陪你看屏幕 🌸" : last);
        views.setImageViewResource(R.id.widget_pet,
                prefs.paused() || muted ? R.drawable.pet_sleep : R.drawable.pet_idle);
        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_root, pi);
        return views;
    }
}
