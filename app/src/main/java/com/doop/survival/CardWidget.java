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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * 홈 화면 위젯. 두 가지 방식을 오른쪽 위 버튼으로 바꾼다.
 * 고르기: 상대가 한 말을 보고 통하는 대답 고르기 → 결과와 이유 → 다음
 * 카드: 상황 한 줄 → 표현 보기 → 다음
 * 날짜가 바뀌면 두 방식 모두 다음 문제로 넘어간다.
 */
public class CardWidget extends AppWidgetProvider {
    static final String SHOW = "com.doop.survival.SHOW";
    static final String NEXT = "com.doop.survival.NEXT";
    static final String MODE = "com.doop.survival.MODE";
    static final String PICK = "com.doop.survival.PICK";
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    private static final int[] OPTS = {R.id.opt1, R.id.opt2, R.id.opt3};
    private static final Map<String, JSONArray> cache = new HashMap<>();

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        mgr.updateAppWidget(ids, build(ctx));
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent.getAction();
        if (action == null || !action.startsWith("com.doop.survival.")) {
            super.onReceive(ctx, intent);
            return;
        }
        SharedPreferences p = prefs(ctx);
        boolean pick = isPick(p);
        SharedPreferences.Editor e = p.edit();
        if (MODE.equals(action)) {
            e.putString("mode", pick ? "card" : "pick");
        } else if (SHOW.equals(action)) {
            e.putBoolean("shown", !p.getBoolean("shown", false));
        } else if (NEXT.equals(action)) {
            if (pick) e.putInt("ppos", p.getInt("ppos", 0) + 1).putInt("chosen", -1);
            else e.putInt("pos", p.getInt("pos", 0) + 1).putBoolean("shown", false);
        } else if (action.startsWith(PICK)) {
            if (p.getInt("chosen", -1) < 0) {
                try {
                    e.putInt("chosen", Integer.parseInt(action.substring(PICK.length())));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        e.apply();
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, CardWidget.class));
        mgr.updateAppWidget(ids, build(ctx));
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("widget", Context.MODE_PRIVATE);
    }

    private static boolean isPick(SharedPreferences p) {
        return !"card".equals(p.getString("mode", "pick"));
    }

    private static JSONArray load(Context ctx, String name) {
        JSONArray a = cache.get(name);
        if (a == null) {
            try (InputStream in = ctx.getAssets().open(name)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                a = new JSONArray(out.toString("UTF-8"));
            } catch (Exception ex) {
                a = new JSONArray();
            }
            cache.put(name, a);
        }
        return a;
    }

    private static PendingIntent broadcast(Context ctx, String action, int request) {
        Intent i = new Intent(ctx, CardWidget.class).setAction(action);
        return PendingIntent.getBroadcast(ctx, request, i, FLAGS);
    }

    private static List<Integer> shuffled(int n, long seed) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) order.add(i);
        Collections.shuffle(order, new Random(seed));
        return order;
    }

    static RemoteViews build(Context ctx) {
        SharedPreferences p = prefs(ctx);
        long seed = p.getLong("seed", 0L);
        if (seed == 0L) {
            seed = System.currentTimeMillis();
            p.edit().putLong("seed", seed).apply();
        }
        String today = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        String day = p.getString("day", "");
        if (!today.equals(day)) {
            SharedPreferences.Editor e = p.edit().putString("day", today);
            if (!day.isEmpty()) {
                e.putInt("pos", p.getInt("pos", 0) + 1).putBoolean("shown", false);
                e.putInt("ppos", p.getInt("ppos", 0) + 1).putInt("chosen", -1);
            }
            e.commit();
        }

        boolean pick = isPick(p);
        RemoteViews v = new RemoteViews(ctx.getPackageName(), pick ? R.layout.widget_pick : R.layout.widget_card);
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent openApp = PendingIntent.getActivity(ctx, 3, open, FLAGS);
        v.setOnClickPendingIntent(R.id.tag, openApp);
        v.setOnClickPendingIntent(R.id.scene, openApp);
        v.setOnClickPendingIntent(R.id.situ, openApp);
        v.setOnClickPendingIntent(R.id.mode, broadcast(ctx, MODE, 4));
        v.setOnClickPendingIntent(R.id.btn_next, broadcast(ctx, NEXT, 2));
        if (pick) fillPick(ctx, v, p, seed);
        else fillCard(ctx, v, p, seed);
        return v;
    }

    private static void fillCard(Context ctx, RemoteViews v, SharedPreferences p, long seed) {
        v.setOnClickPendingIntent(R.id.btn_show, broadcast(ctx, SHOW, 1));
        JSONArray cs = load(ctx, "cards.json");
        int n = cs.length();
        if (n == 0) {
            v.setTextViewText(R.id.situ, "카드를 불러오지 못했습니다. 앱을 다시 설치해 주세요.");
            return;
        }
        int at = ((p.getInt("pos", 0) % n) + n) % n;
        JSONObject c = cs.optJSONObject(shuffled(n, seed).get(at));
        if (c == null) c = new JSONObject();
        v.setTextViewText(R.id.scene, c.optString("s", "생존영어"));
        v.setTextViewText(R.id.count, (at + 1) + " / " + n);
        v.setTextViewText(R.id.situ, c.optString("q"));
        String natural = c.optString("n");
        if (p.getBoolean("shown", false)) {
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
    }

    private static void fillPick(Context ctx, RemoteViews v, SharedPreferences p, long seed) {
        JSONArray ps = load(ctx, "picks.json");
        int n = ps.length();
        if (n == 0) {
            v.setTextViewText(R.id.situ, "문제를 불러오지 못했습니다. 앱을 다시 설치해 주세요.");
            return;
        }
        int ppos = p.getInt("ppos", 0);
        int at = ((ppos % n) + n) % n;
        JSONObject q = ps.optJSONObject(shuffled(n, seed + 1).get(at));
        if (q == null) q = new JSONObject();
        JSONArray o = q.optJSONArray("o");
        if (o == null) o = new JSONArray();
        v.setTextViewText(R.id.scene, q.optString("s", "생존영어"));
        v.setTextViewText(R.id.count, (at + 1) + " / " + n);
        v.setTextViewText(R.id.situ, q.optString("q"));
        v.setTextViewText(R.id.said, "“" + q.optString("said") + "”");

        // 보기 순서는 문제마다 고정된 무작위 (다시 그려도 순서가 바뀌지 않게)
        List<Integer> order = shuffled(OPTS.length, seed * 31 + ppos);
        int chosen = p.getInt("chosen", -1);
        String why = "";
        boolean good = false;
        for (int d = 0; d < OPTS.length; d++) {
            JSONArray one = o.optJSONArray(order.get(d));
            if (one == null) one = new JSONArray();
            boolean ok = one.optInt(1) == 1;
            v.setTextViewText(OPTS[d], one.optString(0));
            if (chosen < 0) {
                v.setViewVisibility(OPTS[d], View.VISIBLE);
                v.setInt(OPTS[d], "setBackgroundResource", R.drawable.btn_dark);
                v.setOnClickPendingIntent(OPTS[d], broadcast(ctx, PICK + d, 10 + d));
            } else {
                if (d == chosen) {
                    good = ok;
                    why = one.optString(2);
                }
                v.setViewVisibility(OPTS[d], ok || d == chosen ? View.VISIBLE : View.GONE);
                v.setInt(OPTS[d], "setBackgroundResource", ok ? R.drawable.btn_ok : R.drawable.btn_no);
            }
        }
        if (chosen < 0) {
            v.setViewVisibility(R.id.result, View.GONE);
        } else {
            v.setViewVisibility(R.id.result, View.VISIBLE);
            v.setTextViewText(R.id.verdict, (good ? "통했다 · " : "안 통했다 · ") + why);
            v.setTextColor(R.id.verdict, ctx.getColor(good ? R.color.ok_text : R.color.no_text));
        }
    }
}
