package com.doop.survival;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.ArrayMap;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * 홈 화면 위젯. 두 가지 방식을 오른쪽 위 버튼으로 바꾼다.
 * 고르기: 상대가 한 말을 보고 통하는 대답 고르기 → 결과와 이유 → 다음
 * 카드: 상황 한 줄 → 표현 보기 → 다음
 * 듣기: 앱에 들어 있는 녹음을 재생. 고르기에서 "가리기"를 켜면 상대의 말을 글자 없이 소리로만 듣는다.
 * 크기: 2x1, 4x1, 2x2는 카드만, 4x2는 지금 방식, 4x3 이상은 큰 글씨와 아래 메뉴.
 * 내용: 저장소 content 폴더의 문제·카드·녹음을 하루에 몇 번 받아와 쓴다 (Content, SyncJob).
 * 날짜가 바뀌면 두 방식 모두 다음 문제로 넘어간다.
 */
public class CardWidget extends AppWidgetProvider {
    static final String SHOW = "com.doop.survival.SHOW";
    static final String NEXT_CARD = "com.doop.survival.NEXTC";
    static final String NEXT_PICK = "com.doop.survival.NEXTP";
    static final String MODE = "com.doop.survival.MODE";
    static final String PICK = "com.doop.survival.PICK";
    static final String SAY_CARD = "com.doop.survival.SAYC";
    static final String SAY_PICK = "com.doop.survival.SAYP";
    static final String BLIND = "com.doop.survival.BLIND";
    private static MediaPlayer player;
    private static PendingResult playing;
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    private static final int[] OPTS = {R.id.opt1, R.id.opt2, R.id.opt3};

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        Content.schedule(ctx);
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
        if (SAY_CARD.equals(action) || SAY_PICK.equals(action)) {
            // 소리가 끝날 때까지 수신기를 살려 둔다. 화면은 바뀌지 않는다.
            say(ctx, currentText(ctx, p, SAY_PICK.equals(action)), goAsync());
            return;
        }
        SharedPreferences.Editor e = p.edit();
        if (BLIND.equals(action)) {
            e.putBoolean("blind", !p.getBoolean("blind", false));
        } else if (MODE.equals(action)) {
            e.putString("mode", pick ? "card" : "pick");
        } else if (SHOW.equals(action)) {
            e.putBoolean("shown", !p.getBoolean("shown", false));
        } else if (NEXT_PICK.equals(action)) {
            e.putInt("ppos", p.getInt("ppos", 0) + 1).putInt("chosen", -1);
        } else if (NEXT_CARD.equals(action)) {
            e.putInt("pos", p.getInt("pos", 0) + 1).putBoolean("shown", false);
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
        return Content.load(ctx, name);
    }

    /** 내용을 새로 받은 뒤 등, 밖에서 위젯을 다시 그리게 할 때 쓴다. */
    static void refresh(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, CardWidget.class));
        if (ids.length > 0) mgr.updateAppWidget(ids, build(ctx));
    }

    /** 지금 위젯에 떠 있는 문제에서 읽어 줄 영어 문장. */
    private static String currentText(Context ctx, SharedPreferences p, boolean pick) {
        long seed = p.getLong("seed", 0L);
        JSONArray a = load(ctx, pick ? "picks.json" : "cards.json");
        int n = a.length();
        if (n == 0) return "";
        int at = ((p.getInt(pick ? "ppos" : "pos", 0) % n) + n) % n;
        JSONObject o = a.optJSONObject(shuffled(n, pick ? seed + 1 : seed).get(at));
        return o == null ? "" : o.optString(pick ? "said" : "a");
    }

    private static void stopPlaying() {
        if (player != null) {
            try {
                player.release();
            } catch (Exception ignored) {
            }
            player = null;
        }
        if (playing != null) {
            try {
                playing.finish();
            } catch (Exception ignored) {
            }
            playing = null;
        }
    }

    /** 녹음이 폰에 없으면(새로 추가된 문장) 먼저 받아온 뒤 재생한다. */
    private static void say(Context ctx, String text, final PendingResult result) {
        final Context app = ctx.getApplicationContext();
        final String hash = Content.hash(text);
        new Thread(() -> {
            if (!Content.hasClip(app, hash)) Content.fetchClip(app, hash);
            new Handler(Looper.getMainLooper()).post(() -> play(app, hash, result));
        }).start();
    }

    /** 설치 파일에 든 녹음, 없으면 내려받아 둔 녹음을 재생한다. */
    private static void play(Context ctx, String hash, PendingResult result) {
        stopPlaying();
        playing = result;
        try {
            MediaPlayer m = new MediaPlayer();
            player = m;
            m.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            if (Content.hasAsset(ctx, hash)) {
                try (AssetFileDescriptor fd = ctx.getAssets().openFd("clips/" + hash + ".mp3")) {
                    m.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
                }
            } else {
                File f = Content.clipFile(ctx, hash);
                if (!f.exists()) throw new java.io.IOException("no clip");
                m.setDataSource(f.getAbsolutePath());
            }
            m.setOnCompletionListener(x -> {
                if (player == x) stopPlaying();
            });
            m.setOnErrorListener((x, what, extra) -> {
                if (player == x) stopPlaying();
                return true;
            });
            m.prepare();
            m.start();
        } catch (Exception ex) {
            stopPlaying();
        }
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
        RemoteViews medium = make(ctx, p, seed, pick ? R.layout.widget_pick : R.layout.widget_card, pick);
        if (Build.VERSION.SDK_INT < 31) return medium;
        // 위젯 크기에 맞는 화면을 런처가 고른다 (가로 x 세로, dp). 작은 크기는 카드만 보여 준다.
        Map<SizeF, RemoteViews> bySize = new ArrayMap<>();
        bySize.put(new SizeF(100f, 40f), make(ctx, p, seed, R.layout.widget_tiny, false));
        bySize.put(new SizeF(230f, 40f), make(ctx, p, seed, R.layout.widget_strip, false));
        bySize.put(new SizeF(100f, 100f), make(ctx, p, seed, R.layout.widget_small, false));
        bySize.put(new SizeF(230f, 100f), medium);
        bySize.put(new SizeF(230f, 215f),
                make(ctx, p, seed, pick ? R.layout.widget_pick_large : R.layout.widget_card_large, pick));
        return new RemoteViews(bySize);
    }

    /** 한 가지 크기의 화면을 만든다. 화면에 없는 버튼에 건 동작은 무시된다. */
    private static RemoteViews make(Context ctx, SharedPreferences p, long seed, int layout, boolean pick) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), layout);
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent openApp = PendingIntent.getActivity(ctx, 3, open, FLAGS);
        v.setOnClickPendingIntent(R.id.tag, openApp);
        v.setOnClickPendingIntent(R.id.scene, openApp);
        v.setOnClickPendingIntent(R.id.situ, openApp);
        v.setOnClickPendingIntent(R.id.btn_open, openApp);
        v.setOnClickPendingIntent(R.id.mode, broadcast(ctx, MODE, 4));
        v.setOnClickPendingIntent(R.id.btn_next, broadcast(ctx, pick ? NEXT_PICK : NEXT_CARD, pick ? 2 : 7));
        v.setOnClickPendingIntent(R.id.btn_say, broadcast(ctx, pick ? SAY_PICK : SAY_CARD, pick ? 5 : 8));
        if (pick) fillPick(ctx, v, p, seed);
        else fillCard(ctx, v, p, seed);
        return v;
    }

    private static void fillCard(Context ctx, RemoteViews v, SharedPreferences p, long seed) {
        v.setOnClickPendingIntent(R.id.btn_show, broadcast(ctx, SHOW, 1));
        v.setOnClickPendingIntent(R.id.c_text, broadcast(ctx, SHOW, 1));
        JSONArray cs = load(ctx, "cards.json");
        int n = cs.length();
        if (n == 0) {
            v.setTextViewText(R.id.situ, "카드를 불러오지 못했습니다. 앱을 다시 설치해 주세요.");
            v.setTextViewText(R.id.c_text, "카드를 불러오지 못했습니다.");
            return;
        }
        int at = ((p.getInt("pos", 0) % n) + n) % n;
        JSONObject c = cs.optJSONObject(shuffled(n, seed).get(at));
        if (c == null) c = new JSONObject();
        v.setTextViewText(R.id.scene, c.optString("s", "생존영어"));
        v.setTextViewText(R.id.count, (at + 1) + " / " + n);
        v.setTextViewText(R.id.situ, c.optString("q"));
        String natural = c.optString("n");
        boolean shown = p.getBoolean("shown", false);
        // 작은 크기에서는 글 한 칸에 상황과 표현을 번갈아 보여 준다
        v.setTextViewText(R.id.c_text, shown ? c.optString("a") : c.optString("q"));
        v.setTextColor(R.id.c_text, ctx.getColor(shown ? R.color.sign : R.color.ink));
        if (shown) {
            v.setTextViewText(R.id.answer, c.optString("a"));
            v.setTextColor(R.id.answer, ctx.getColor(R.color.sign));
            v.setTextViewText(R.id.answer2, natural);
            v.setViewVisibility(R.id.answer2, natural.isEmpty() ? View.GONE : View.VISIBLE);
            v.setTextViewText(R.id.btn_show, "가리기");
            v.setViewVisibility(R.id.btn_say, View.VISIBLE);
        } else {
            v.setViewVisibility(R.id.btn_say, View.GONE);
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
        int answered = p.getInt("chosen", -1);
        boolean blind = p.getBoolean("blind", false);
        boolean hide = blind && answered < 0;
        v.setTextViewText(R.id.said, hide ? "듣기를 눌러 소리로만 들어 보세요." : "“" + q.optString("said") + "”");
        v.setTextColor(R.id.said, ctx.getColor(hide ? R.color.muted : R.color.sign));
        v.setTextViewText(R.id.btn_blind, blind ? "글자 보기" : "가리기");
        v.setOnClickPendingIntent(R.id.btn_blind, broadcast(ctx, BLIND, 6));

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
