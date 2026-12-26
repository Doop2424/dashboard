package com.doop.survival;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** 홈 화면 위젯: 상황 한 줄 → 표현 보기 → 다음. 날짜가 바뀌면 다음 카드로 넘어간다. */
public class CardWidget extends AppWidgetProvider {
    static final String SHOW = "com.doop.survival.SHOW";
    static final String NEXT = "com.doop.survival.NEXT";
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    private static JSONArray cards;

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        mgr.updateAppWidget(ids, build(ctx));
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent.getAction();
        if (SHOW.equals(action) || NEXT.equals(action)) {
            SharedPreferences p = prefs(ctx);
            if (SHOW.equals(action)) {
                p.edit().putBoolean("shown", !p.getBoolean("shown", false)).apply();
            } else {
                p.edit().putInt("pos", p.getInt("pos", 0) + 1).putBoolean("shown", false).apply();
            }
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, CardWidget.class));
            mgr.updateAppWidget(ids, build(ctx));
            return;
        }
        super.onReceive(ctx, intent);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("widget", Context.MODE_PRIVATE);
    }

    private static JSONArray cards(Context ctx) {
        if (cards == null) {
            try (InputStream in = ctx.getAssets().open("cards.json")) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                cards = new JSONArray(out.toString("UTF-8"));
            } catch (Exception e) {
                cards = new JSONArray();
            }
        }
        return cards;
    }

    private static PendingIntent broadcast(Context ctx, String action, int request) {
        Intent i = new Intent(ctx, CardWidget.class).setAction(action);
        return PendingIntent.getBroadcast(ctx, request, i, FLAGS);
    }

    static RemoteViews build(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_card);
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent openApp = PendingIntent.getActivity(ctx, 3, open, FLAGS);
        v.setOnClickPendingIntent(R.id.head, openApp);
        v.setOnClickPendingIntent(R.id.situ, openApp);
        v.setOnClickPendingIntent(R.id.btn_show, broadcast(ctx, SHOW, 1));
        v.setOnClickPendingIntent(R.id.btn_next, broadcast(ctx, NEXT, 2));

        JSONArray cs = cards(ctx);
        int n = cs.length();
        if (n == 0) {
            v.setTextViewText(R.id.situ, "카드를 불러오지 못했습니다. 앱을 다시 설치해 주세요.");
            return v;
        }

        SharedPreferences p = prefs(ctx);
        long seed = p.getLong("seed", 0L);
        if (seed == 0L) {
            seed = System.currentTimeMillis();
            p.edit().putLong("seed", seed).apply();
        }
        int pos = p.getInt("pos", 0);
        boolean shown = p.getBoolean("shown", false);
        String today = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        String day = p.getString("day", "");
        if (!today.equals(day)) {
            if (!day.isEmpty()) pos++;
            shown = false;
            p.edit().putString("day", today).putInt("pos", pos).putBoolean("shown", false).apply();
        }

        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) order.add(i);
        Collections.shuffle(order, new Random(seed));
        int at = ((pos % n) + n) % n;
        JSONObject c = cs.optJSONObject(order.get(at));
        if (c == null) c = new JSONObject();

        v.setTextViewText(R.id.scene, c.optString("s", "생존영어"));
        v.setTextViewText(R.id.count, (at + 1) + " / " + n);
        v.setTextViewText(R.id.situ, c.optString("q"));
        String natural = c.optString("n");
        if (shown) {
            v.setTextViewText(R.id.answer, c.optString("a"));
            v.setTextColor(R.id.answer, ctx.getColor(R.color.sign));
            v.setTextViewText(R.id.answer2, natural);
            v.setViewVisibility(R.id.answer2, natural.isEmpty() ? View.GONE : View.VISIBLE);
            v.setTextViewText(R.id.btn_show, "가리기");
        } else {
            v.setTextViewText(R.id.answer, "속으로 영어로 말해 보세요.");
            v.setTextColor(R.id.answer, ctx.getColor(R.color.muted));
            v.setViewVisibility(R.id.answer2, View.GONE);
            v.setTextViewText(R.id.btn_show, "표현 보기");
        }
        return v;
    }
}
