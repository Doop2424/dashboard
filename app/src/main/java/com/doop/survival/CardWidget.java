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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 홈 화면 위젯. 두 가지 방식을 버튼으로 바꾼다.
 * 고르기: 상대가 한 말을 보고 통하는 대답 고르기 → 결과와 이유 → 다음
 * 카드: 상황 한 줄 → 표현 보기 → 알았다 / 막혔다
 *
 * 내는 순서 (고르기와 카드 각각):
 * - 5개가 한 세트. 다 풀면 "세트 완료" 화면이 나오고, 다음 세트는 이어서 나온다.
 * - 새 문제는 전체에서 겹치지 않게, 별이 많은(자주 쓰는) 문장부터 낸다. 맞힌 문제는 한 바퀴가 끝날 때까지 다시 나오지 않는다.
 * - 틀린 문제만 다시 나온다. 다음 날 → 맞히면 3일 뒤 → 또 맞히면 7일 뒤 → 또 맞히면 통과. 세트마다 2개까지 먼저 섞인다.
 * - 통과 수, 오늘 세트 수, 연속 일수를 세트 완료 화면에 보여 준다.
 *
 * 듣기: 앱에 든 녹음을 재생. 고르기에서 답을 고른 뒤에는 통하는 대답을 읽는다.
 * 크기: 2x1, 4x1, 2x2는 카드만, 4x2는 기본, 4x3 이상은 큰 글씨와 아래 메뉴.
 * 내용: 저장소 content 폴더를 하루에 몇 번 받아와 쓴다 (Content, SyncJob).
 * 상황: 장면 이름을 누르면 나올 상황을 고른다 (SceneActivity).
 */
public class CardWidget extends AppWidgetProvider {
    static final String SHOW = "com.doop.survival.SHOW";
    static final String KNEW = "com.doop.survival.KNEW";
    static final String STUCK = "com.doop.survival.STUCK";
    static final String NEXT_CARD = "com.doop.survival.NEXTC";
    static final String NEXT_PICK = "com.doop.survival.NEXTP";
    static final String MODE = "com.doop.survival.MODE";
    static final String PICK = "com.doop.survival.PICK";
    static final String SAY_CARD = "com.doop.survival.SAYC";
    static final String SAY_PICK = "com.doop.survival.SAYP";
    static final String BLIND = "com.doop.survival.BLIND";
    private static final int SET_SIZE = 5;
    private static final int REVIEWS_FIRST = 2;
    private static final int[] STEPS = {1, 3, 7};
    private static final int RETRY_AFTER = 2;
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
        if (SAY_CARD.equals(action) || SAY_PICK.equals(action)) {
            // 소리가 끝날 때까지 수신기를 살려 둔다. 화면은 바뀌지 않는다.
            say(ctx, currentText(ctx, p, SAY_PICK.equals(action)), goAsync());
            return;
        }
        if (BLIND.equals(action)) {
            p.edit().putBoolean("blind", !p.getBoolean("blind", false)).apply();
        } else if (MODE.equals(action)) {
            p.edit().putString("mode", isPick(p) ? "card" : "pick").apply();
        } else if (action.startsWith(PICK)) {
            answerPick(ctx, p, action.substring(PICK.length()));
        } else if (NEXT_PICK.equals(action)) {
            Item it = current(ctx, p, true);
            if (it == null) compose(ctx, p, true);
            else if (p.getInt("chosen", -1) >= 0) step(p, true);
        } else if (SHOW.equals(action)) {
            if (current(ctx, p, false) != null) p.edit().putBoolean("shown", true).apply();
        } else if (KNEW.equals(action) || STUCK.equals(action)) {
            Item it = current(ctx, p, false);
            if (it != null && p.getBoolean("shown", false)) {
                boolean right = KNEW.equals(action);
                grade(p, "c", it.key, right);
                Haptic.play(ctx, right);
                if (right) p.edit().putInt("setok_c", p.getInt("setok_c", 0) + 1).apply();
                step(p, false);
            }
        } else if (NEXT_CARD.equals(action)) {
            // 작은 위젯의 버튼 하나: 세트가 끝났으면 새 세트, 가려져 있으면 보여 주고, 보이는 상태면 알았다로 넘긴다
            Item it = current(ctx, p, false);
            if (it == null) {
                compose(ctx, p, false);
            } else if (!p.getBoolean("shown", false)) {
                p.edit().putBoolean("shown", true).apply();
            } else {
                grade(p, "c", it.key, true);
                Haptic.play(ctx, true);
                p.edit().putInt("setok_c", p.getInt("setok_c", 0) + 1).apply();
                step(p, false);
            }
        }
        refresh(ctx);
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

    // ───────── 세트와 복습 ─────────

    /** 지금 풀 항목 하나. */
    private static final class Item {
        final JSONObject o;
        final String key;
        final int at;
        final int size;

        Item(JSONObject o, String key, int at, int size) {
            this.o = o;
            this.key = key;
            this.at = at;
            this.size = size;
        }
    }

    private static long today() {
        return LocalDate.now().toEpochDay();
    }

    private static String m(boolean pick) {
        return pick ? "p" : "c";
    }

    /** 항목을 구분하는 이름. 내용이 바뀌어도 같은 문제면 기록이 이어지도록 문장으로 만든다. */
    private static String keyOf(JSONObject o, boolean pick) {
        if (o == null) return "";
        return pick ? o.optString("q") + "|" + o.optString("said") : o.optString("q");
    }

    private static Set<String> passed(SharedPreferences p, String m) {
        return new HashSet<>(p.getStringSet("pass_" + m, new HashSet<String>()));
    }

    /** 복습 대기: 문장 → [다시 낼 날, 단계]. */
    private static JSONObject reviews(SharedPreferences p, String m) {
        try {
            return new JSONObject(p.getString("rev_" + m, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static long dueDay(JSONObject rev, String key) {
        JSONArray r = rev.optJSONArray(key);
        return r == null ? Long.MAX_VALUE : r.optLong(0);
    }

    private static long seed(SharedPreferences p) {
        long seed = p.getLong("seed", 0L);
        if (seed == 0L) {
            seed = System.currentTimeMillis();
            p.edit().putLong("seed", seed).apply();
        }
        return seed;
    }

    /** 오늘 다시 낼 것: 문장 → [오늘, 몇 세트를 끝낸 뒤 낼지]. */
    private static JSONObject again(SharedPreferences p, String m) {
        try {
            return new JSONObject(p.getString("again_" + m, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** 오늘 이 모드에서 끝낸 세트 수. */
    private static int doneToday(SharedPreferences p, String m) {
        return p.getLong("done_day_" + m, 0L) == today() ? p.getInt("done_n_" + m, 0) : 0;
    }

    /**
     * 맞히면 통과(복습 중이면 다음 간격으로), 틀리면 오늘 2세트 뒤에 한 번 더 + 내일 다시.
     * 오늘 다시 나온 문제는 맞혀도 내일 복습이 그대로 남는다.
     */
    private static void grade(SharedPreferences p, String m, String key, boolean right) {
        Set<String> pass = passed(p, m);
        JSONObject rev = reviews(p, m);
        JSONObject again = again(p, m);
        long today = today();
        try {
            JSONArray r = rev.optJSONArray(key);
            JSONArray a = again.optJSONArray(key);
            JSONArray later = new JSONArray().put(today).put(doneToday(p, m) + RETRY_AFTER);
            if (a != null && a.optLong(0) == today && r != null && r.optLong(0) > today) {
                if (right) again.remove(key);
                else again.put(key, later);
                p.edit().putString("again_" + m, again.toString()).apply();
                return;
            }
            if (!right) again.put(key, later);
            if (right) {
                if (r != null) {
                    int next = r.optInt(1) + 1;
                    if (next >= STEPS.length) {
                        rev.remove(key);
                        pass.add(key);
                    } else {
                        rev.put(key, new JSONArray().put(today() + STEPS[next]).put(next));
                    }
                } else {
                    pass.add(key);
                }
            } else {
                pass.remove(key);
                rev.put(key, new JSONArray().put(today() + STEPS[0]).put(0));
            }
        } catch (Exception ignored) {
        }
        p.edit().putStringSet("pass_" + m, pass).putString("rev_" + m, rev.toString())
                .putString("again_" + m, again.toString()).apply();
    }

    /** 새 세트를 짠다: 복습할 것 2개까지 먼저, 나머지는 아직 통과하지 않은 새 문제(별 많은 순). */
    private static void compose(Context ctx, SharedPreferences p, final boolean pick) {
        final String m = m(pick);
        final JSONArray a = load(ctx, pick ? "picks.json" : "cards.json");
        List<Integer> pool = pool(a, p);
        Set<String> pass = passed(p, m);
        final JSONObject rev = reviews(p, m);
        long today = today();
        // 오늘 틀린 것 가운데 2세트가 지난 것. 어제 것은 버린다.
        final JSONObject again = again(p, m);
        List<String> old = new ArrayList<>();
        for (java.util.Iterator<String> it = again.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONArray g = again.optJSONArray(k);
            if (g == null || g.optLong(0) != today) old.add(k);
        }
        for (String k : old) again.remove(k);
        int dn = doneToday(p, m);
        List<Integer> retry = new ArrayList<>();
        List<Integer> due = new ArrayList<>();
        List<Integer> waiting = new ArrayList<>();
        List<Integer> fresh = new ArrayList<>();
        for (int i : pool) {
            String k = keyOf(a.optJSONObject(i), pick);
            JSONArray g = again.optJSONArray(k);
            if (g != null && g.optInt(1) <= dn && rev.has(k) && dueDay(rev, k) > today) retry.add(i);
            if (rev.has(k)) {
                if (dueDay(rev, k) <= today) due.add(i);
                else waiting.add(i);
            } else if (!pass.contains(k)) {
                fresh.add(i);
            }
        }
        boolean lap = false;
        if (fresh.isEmpty() && due.isEmpty() && retry.isEmpty() && !pool.isEmpty()) {
            if (waiting.size() < pool.size()) {
                // 한 바퀴를 다 돌았다: 이 범위의 통과 기록을 지우고 처음부터 다시 낸다
                for (int i : pool) {
                    String k = keyOf(a.optJSONObject(i), pick);
                    pass.remove(k);
                    if (!rev.has(k)) fresh.add(i);
                }
                lap = true;
            } else {
                // 전부 복습 날짜를 기다리는 중이면 날짜가 가까운 것부터 미리 낸다
                due.addAll(waiting);
            }
        }
        Collections.sort(due, (x, y) -> Long.compare(
                dueDay(rev, keyOf(a.optJSONObject(x), pick)), dueDay(rev, keyOf(a.optJSONObject(y), pick))));
        final long seed = seed(p) + (pick ? 1 : 0);
        Collections.shuffle(fresh, new Random(seed));
        Collections.sort(fresh, (x, y) -> Integer.compare(freq(a, y), freq(a, x)));
        Collections.sort(retry, (x, y) -> Integer.compare(
                again.optJSONArray(keyOf(a.optJSONObject(x), pick)).optInt(1),
                again.optJSONArray(keyOf(a.optJSONObject(y), pick)).optInt(1)));
        // 앞자리 2개: 오늘 틀려서 다시 낼 것 먼저, 그다음 날짜가 된 복습
        List<Integer> first = new ArrayList<>(retry);
        for (int i : due) if (!first.contains(i)) first.add(i);
        List<Integer> set = new ArrayList<>(first.subList(0, Math.min(REVIEWS_FIRST, first.size())));
        set.addAll(fresh);
        if (first.size() > REVIEWS_FIRST) set.addAll(first.subList(REVIEWS_FIRST, first.size()));
        JSONArray keys = new JSONArray();
        for (int i = 0; i < Math.min(SET_SIZE, set.size()); i++) keys.put(keyOf(a.optJSONObject(set.get(i)), pick));
        SharedPreferences.Editor e = p.edit()
                .putStringSet("pass_" + m, pass)
                .putString("again_" + m, again.toString())
                .putString("set_" + m, keys.toString())
                .putInt("seti_" + m, 0)
                .putInt("setok_" + m, 0)
                .putBoolean("lap_" + m, lap);
        if (pick) e.putInt("chosen", -1);
        else e.putBoolean("shown", false);
        e.apply();
    }

    private static JSONArray setKeys(SharedPreferences p, String m) {
        try {
            return new JSONArray(p.getString("set_" + m, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    /** 지금 풀 항목. 세트를 다 풀었으면 null (세트 완료 화면). 세트가 없으면 새로 짠다. */
    private static Item current(Context ctx, SharedPreferences p, boolean pick) {
        String m = m(pick);
        JSONArray a = load(ctx, pick ? "picks.json" : "cards.json");
        if (a.length() == 0) return null;
        JSONArray keys = setKeys(p, m);
        if (keys.length() == 0) {
            compose(ctx, p, pick);
            keys = setKeys(p, m);
        }
        int at = p.getInt("seti_" + m, 0);
        while (at < keys.length()) {
            String k = keys.optString(at);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (k.equals(keyOf(o, pick))) return new Item(o, k, at, keys.length());
            }
            // 내용이 바뀌어 없어진 문제는 건너뛴다
            at++;
            p.edit().putInt("seti_" + m, at).apply();
        }
        return null;
    }

    /** 다음 문제로. 세트의 마지막이었으면 오늘 세트 수와 연속 일수를 올린다. */
    private static void step(SharedPreferences p, boolean pick) {
        String m = m(pick);
        int at = p.getInt("seti_" + m, 0) + 1;
        SharedPreferences.Editor e = p.edit().putInt("seti_" + m, at);
        if (pick) e.putInt("chosen", -1);
        else e.putBoolean("shown", false);
        if (at >= setKeys(p, m).length()) {
            long today = today();
            e.putLong("done_day_" + m, today).putInt("done_n_" + m, doneToday(p, m) + 1);
            e.putLong("sets_day", today).putInt("sets_n", (p.getLong("sets_day", 0L) == today ? p.getInt("sets_n", 0) : 0) + 1);
            long last = p.getLong("streak_day", 0L);
            if (last != today) {
                e.putLong("streak_day", today).putInt("streak_n", last == today - 1 ? p.getInt("streak_n", 0) + 1 : 1);
            }
        }
        e.apply();
    }

    private static void answerPick(Context ctx, SharedPreferences p, String shown) {
        Item it = current(ctx, p, true);
        if (it == null || p.getInt("chosen", -1) >= 0) return;
        int d;
        try {
            d = Integer.parseInt(shown);
        } catch (NumberFormatException e) {
            return;
        }
        JSONArray o = it.o.optJSONArray("o");
        if (o == null || d < 0 || d >= OPTS.length) return;
        JSONArray one = o.optJSONArray(optionOrder(p, it.key).get(d));
        boolean right = one != null && one.optInt(1) == 1;
        grade(p, "p", it.key, right);
        Haptic.play(ctx, right);
        SharedPreferences.Editor e = p.edit().putInt("chosen", d);
        if (right) e.putInt("setok_p", p.getInt("setok_p", 0) + 1);
        e.apply();
    }

    /** 보기 순서는 문제마다 고정된 무작위 (다시 그려도 순서가 바뀌지 않게). */
    private static List<Integer> optionOrder(SharedPreferences p, String key) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < OPTS.length; i++) order.add(i);
        Collections.shuffle(order, new Random(seed(p) * 31 + key.hashCode()));
        return order;
    }

    /** "통과 32/86 · 오늘 2세트 · 연속 4일" */
    private static String stats(Context ctx, SharedPreferences p, boolean pick) {
        JSONArray a = load(ctx, pick ? "picks.json" : "cards.json");
        List<Integer> pool = pool(a, p);
        Set<String> pass = passed(p, m(pick));
        int done = 0;
        for (int i : pool) if (pass.contains(keyOf(a.optJSONObject(i), pick))) done++;
        long today = today();
        int sets = p.getLong("sets_day", 0L) == today ? p.getInt("sets_n", 0) : 0;
        long last = p.getLong("streak_day", 0L);
        int streak = last == today || last == today - 1 ? p.getInt("streak_n", 0) : 0;
        return "통과 " + done + "/" + pool.size() + " · 오늘 " + sets + "세트 · 연속 " + streak + "일";
    }

    /** 지금 위젯에 떠 있는 문제에서 읽어 줄 영어 문장. */
    private static String currentText(Context ctx, SharedPreferences p, boolean pick) {
        Item it = current(ctx, p, pick);
        if (it == null) return "";
        // 고르기에서 답을 고른 뒤에는 상대의 말 대신 통하는 대답을 읽어 준다
        if (pick && p.getInt("chosen", -1) >= 0) return Content.rightAnswer(it.o);
        return it.o.optString(pick ? "said" : "a");
    }

    // ───────── 소리 ─────────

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

    /** 앱 화면에서 문장을 읽어 달라고 할 때 쓴다. */
    static void speak(Context ctx, String text) {
        say(ctx, text, null);
    }

    /** 녹음이 폰에 없으면(새로 추가된 문장) 먼저 받아온 뒤 재생한다. */
    private static void say(Context ctx, String text, final PendingResult result) {
        final Context app = ctx.getApplicationContext();
        if (text == null || text.isEmpty()) {
            if (result != null) result.finish();
            return;
        }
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
            MediaPlayer mp = new MediaPlayer();
            player = mp;
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            if (Content.hasAsset(ctx, hash)) {
                try (AssetFileDescriptor fd = ctx.getAssets().openFd("clips/" + hash + ".mp3")) {
                    mp.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
                }
            } else {
                File f = Content.clipFile(ctx, hash);
                if (!f.exists()) throw new java.io.IOException("no clip");
                mp.setDataSource(f.getAbsolutePath());
            }
            mp.setOnCompletionListener(x -> {
                if (player == x) stopPlaying();
            });
            mp.setOnErrorListener((x, what, extra) -> {
                if (player == x) stopPlaying();
                return true;
            });
            mp.prepare();
            mp.start();
        } catch (Exception ex) {
            stopPlaying();
        }
    }

    // ───────── 장면과 별 ─────────

    private static PendingIntent broadcast(Context ctx, String action, int request) {
        Intent i = new Intent(ctx, CardWidget.class).setAction(action);
        return PendingIntent.getBroadcast(ctx, request, i, FLAGS);
    }

    /** 장면 이름. 돌발 문제는 원래 장면에 묶는다. */
    static String sceneOf(JSONObject o) {
        String s = o == null ? "" : o.optString("s");
        int cut = s.indexOf(" · 돌발");
        return cut >= 0 ? s.substring(0, cut) : s;
    }

    /** 내용에 들어 있는 장면 이름들 (처음 나온 순서). */
    static List<String> scenes(Context ctx) {
        Set<String> names = new LinkedHashSet<>();
        for (String file : new String[]{"cards.json", "picks.json"}) {
            JSONArray a = load(ctx, file);
            for (int i = 0; i < a.length(); i++) {
                String s = sceneOf(a.optJSONObject(i));
                if (!s.isEmpty()) names.add(s);
            }
        }
        return new ArrayList<>(names);
    }

    /** 고른 상황에 해당하는 항목 번호들. 고른 것이 없거나 해당 항목이 없으면 전체. */
    private static List<Integer> pool(JSONArray a, SharedPreferences p) {
        Set<String> chosen = p.getStringSet("scenes", null);
        List<Integer> all = new ArrayList<>();
        List<Integer> some = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            all.add(i);
            if (chosen != null && chosen.contains(sceneOf(a.optJSONObject(i)))) some.add(i);
        }
        return some.isEmpty() ? all : some;
    }

    /** 빈도 별표. f가 3이면 ★★★, 없으면 빈칸. */
    static String stars(int f) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(Math.max(f, 0), 3); i++) b.append('★');
        return b.toString();
    }

    /** 위젯 왼쪽 위에 보이는 글: 별표, 장면 이름, 고를 수 있다는 표시. 별을 앞에 둬야 이름이 길어 잘려도 보인다. */
    private static String label(JSONObject o) {
        String st = stars(o.optInt("f", 0));
        return (st.isEmpty() ? "" : st + " ") + o.optString("s", "생존영어") + " ▾";
    }

    /** 장면별 별 개수 (그 장면 항목 중 가장 큰 값). */
    static Map<String, Integer> sceneStars(Context ctx) {
        Map<String, Integer> out = new ArrayMap<>();
        for (String file : new String[]{"cards.json", "picks.json"}) {
            JSONArray a = load(ctx, file);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String s = sceneOf(o);
                Integer old = out.get(s);
                int f = o.optInt("f", 0);
                if (old == null || f > old) out.put(s, f);
            }
        }
        return out;
    }

    private static int freq(JSONArray a, int i) {
        JSONObject o = a.optJSONObject(i);
        return o == null ? 0 : o.optInt("f", 0);
    }

    // ───────── 화면 ─────────

    static RemoteViews build(Context ctx) {
        SharedPreferences p = prefs(ctx);
        boolean pick = isPick(p);
        RemoteViews medium = make(ctx, p, pick ? R.layout.widget_pick : R.layout.widget_card, pick);
        if (Build.VERSION.SDK_INT < 31) return medium;
        // 위젯 크기에 맞는 화면을 런처가 고른다 (가로 x 세로, dp). 작은 크기는 카드만 보여 준다.
        Map<SizeF, RemoteViews> bySize = new ArrayMap<>();
        bySize.put(new SizeF(100f, 40f), make(ctx, p, R.layout.widget_tiny, false));
        bySize.put(new SizeF(230f, 40f), make(ctx, p, R.layout.widget_strip, false));
        bySize.put(new SizeF(100f, 100f), make(ctx, p, R.layout.widget_small, false));
        bySize.put(new SizeF(230f, 100f), medium);
        bySize.put(new SizeF(230f, 215f),
                make(ctx, p, pick ? R.layout.widget_pick_large : R.layout.widget_card_large, pick));
        return new RemoteViews(bySize);
    }

    /** 한 가지 크기의 화면을 만든다. 화면에 없는 버튼에 건 동작은 무시된다. */
    private static RemoteViews make(Context ctx, SharedPreferences p, int layout, boolean pick) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), layout);
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent openApp = PendingIntent.getActivity(ctx, 3, open, FLAGS);
        v.setOnClickPendingIntent(R.id.tag, openApp);
        v.setOnClickPendingIntent(R.id.situ, openApp);
        // 장면 이름이나 "상황 선택"을 누르면 나올 상황을 고르는 창이 뜬다
        Intent choose = new Intent(ctx, SceneActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent chooseScene = PendingIntent.getActivity(ctx, 9, choose, FLAGS);
        v.setOnClickPendingIntent(R.id.scene, chooseScene);
        v.setOnClickPendingIntent(R.id.btn_scene, chooseScene);
        v.setOnClickPendingIntent(R.id.mode, broadcast(ctx, MODE, 4));
        v.setOnClickPendingIntent(R.id.btn_say, broadcast(ctx, pick ? SAY_PICK : SAY_CARD, pick ? 5 : 8));
        if (pick) fillPick(ctx, v, p);
        else fillCard(ctx, v, p);
        // 새 버전이 있으면 오른쪽 위 숫자 자리에 알리고, 누르면 설치 파일을 내려받게 한다
        if (Content.updateAvailable(ctx)) {
            Intent get = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Content.APK_URL))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            v.setTextViewText(R.id.count, "새 버전 받기 ↓");
            v.setTextColor(R.id.count, ctx.getColor(R.color.sign));
            v.setOnClickPendingIntent(R.id.count, PendingIntent.getActivity(ctx, 11, get, FLAGS));
        }
        return v;
    }

    private static void fillCard(Context ctx, RemoteViews v, SharedPreferences p) {
        PendingIntent show = broadcast(ctx, SHOW, 1);
        PendingIntent knew = broadcast(ctx, KNEW, 12);
        PendingIntent stuck = broadcast(ctx, STUCK, 13);
        PendingIntent more = broadcast(ctx, NEXT_CARD, 7);
        if (load(ctx, "cards.json").length() == 0) {
            v.setTextViewText(R.id.situ, "카드를 불러오지 못했습니다. 앱을 다시 설치해 주세요.");
            v.setTextViewText(R.id.c_text, "카드를 불러오지 못했습니다.");
            return;
        }
        Item it = current(ctx, p, false);
        if (it == null) {
            // 세트 완료 화면
            int n = setKeys(p, "c").length();
            String done = "세트 완료 · " + n + "개 중 " + p.getInt("setok_c", 0) + "개 알았음";
            v.setTextViewText(R.id.scene, "세트 완료");
            v.setTextViewText(R.id.count, n + " / " + n);
            v.setTextViewText(R.id.situ, done);
            v.setTextViewText(R.id.answer, stats(ctx, p, false));
            v.setTextColor(R.id.answer, ctx.getColor(R.color.sign));
            v.setViewVisibility(R.id.answer2, View.VISIBLE);
            v.setTextViewText(R.id.answer2, "막힌 표현은 2세트 뒤와 내일 다시 나옵니다.");
            v.setTextViewText(R.id.c_text, done + "\n눌러서 한 세트 더");
            v.setTextColor(R.id.c_text, ctx.getColor(R.color.sign));
            v.setViewVisibility(R.id.btn_show, View.GONE);
            v.setViewVisibility(R.id.btn_say, View.GONE);
            v.setViewVisibility(R.id.btn_next, View.VISIBLE);
            v.setTextViewText(R.id.btn_next, "한 세트 더");
            v.setOnClickPendingIntent(R.id.btn_next, more);
            v.setOnClickPendingIntent(R.id.btn_tiny, more);
            v.setOnClickPendingIntent(R.id.c_text, more);
            v.setOnClickPendingIntent(R.id.answers, more);
            return;
        }
        JSONObject c = it.o;
        boolean shown = p.getBoolean("shown", false);
        v.setTextViewText(R.id.scene, label(c));
        v.setTextViewText(R.id.count, (it.at + 1) + " / " + it.size);
        v.setTextViewText(R.id.situ, c.optString("q"));
        String natural = c.optString("n");
        // 작은 크기에서는 글 한 칸에 상황과 표현을 번갈아 보여 준다
        v.setTextViewText(R.id.c_text, shown ? c.optString("a") : c.optString("q"));
        v.setTextColor(R.id.c_text, ctx.getColor(shown ? R.color.sign : R.color.ink));
        v.setViewVisibility(R.id.btn_show, View.VISIBLE);
        // 가운데 넓은 칸과 작은 위젯의 글: 가려져 있으면 보여 주고, 보이는 상태면 알았다로 넘긴다
        v.setOnClickPendingIntent(R.id.answers, shown ? knew : show);
        v.setOnClickPendingIntent(R.id.c_text, shown ? knew : show);
        v.setOnClickPendingIntent(R.id.btn_tiny, shown ? knew : show);
        if (shown) {
            v.setTextViewText(R.id.answer, c.optString("a"));
            v.setTextColor(R.id.answer, ctx.getColor(R.color.sign));
            v.setTextViewText(R.id.answer2, natural);
            v.setViewVisibility(R.id.answer2, natural.isEmpty() ? View.GONE : View.VISIBLE);
            v.setViewVisibility(R.id.btn_say, View.VISIBLE);
            v.setTextViewText(R.id.btn_show, "알았다");
            v.setOnClickPendingIntent(R.id.btn_show, knew);
            v.setViewVisibility(R.id.btn_next, View.VISIBLE);
            v.setTextViewText(R.id.btn_next, "막혔다");
            v.setOnClickPendingIntent(R.id.btn_next, stuck);
        } else {
            v.setTextViewText(R.id.answer, "속으로 영어로 말해 보세요. (여기를 눌러도 표현이 보입니다)");
            v.setTextColor(R.id.answer, ctx.getColor(R.color.muted));
            v.setViewVisibility(R.id.answer2, View.GONE);
            v.setViewVisibility(R.id.btn_say, View.GONE);
            v.setTextViewText(R.id.btn_show, "표현 보기");
            v.setOnClickPendingIntent(R.id.btn_show, show);
            v.setViewVisibility(R.id.btn_next, View.GONE);
        }
    }

    private static void fillPick(Context ctx, RemoteViews v, SharedPreferences p) {
        PendingIntent next = broadcast(ctx, NEXT_PICK, 2);
        v.setOnClickPendingIntent(R.id.btn_next, next);
        v.setOnClickPendingIntent(R.id.btn_blind, broadcast(ctx, BLIND, 6));
        if (load(ctx, "picks.json").length() == 0) {
            v.setTextViewText(R.id.situ, "문제를 불러오지 못했습니다. 앱을 다시 설치해 주세요.");
            return;
        }
        boolean blind = p.getBoolean("blind", false);
        v.setTextViewText(R.id.btn_blind, blind ? "글자 보기" : "가리기");
        Item it = current(ctx, p, true);
        if (it == null) {
            // 세트 완료 화면
            int n = setKeys(p, "p").length();
            int ok = p.getInt("setok_p", 0);
            v.setTextViewText(R.id.scene, "세트 완료");
            v.setTextViewText(R.id.count, n + " / " + n);
            v.setTextViewText(R.id.situ, "세트 완료 · " + n + "개 중 " + ok + "개 통함");
            v.setTextViewText(R.id.said, stats(ctx, p, true));
            v.setTextColor(R.id.said, ctx.getColor(R.color.sign));
            v.setViewVisibility(R.id.opts, View.GONE);
            v.setViewVisibility(R.id.btn_say, View.GONE);
            v.setViewVisibility(R.id.btn_blind, View.GONE);
            v.setViewVisibility(R.id.result, View.VISIBLE);
            v.setTextViewText(R.id.verdict, ok < n ? "틀린 " + (n - ok) + "개는 2세트 뒤와 내일 다시 나옵니다." : "모두 통했습니다.");
            v.setTextColor(R.id.verdict, ctx.getColor(R.color.ink));
            v.setTextViewText(R.id.btn_next, "한 세트 더");
            v.setOnClickPendingIntent(R.id.verdict, next);
            return;
        }
        JSONObject q = it.o;
        JSONArray o = q.optJSONArray("o");
        if (o == null) o = new JSONArray();
        int chosen = p.getInt("chosen", -1);
        boolean hide = blind && chosen < 0;
        v.setViewVisibility(R.id.opts, View.VISIBLE);
        v.setViewVisibility(R.id.btn_say, View.VISIBLE);
        v.setViewVisibility(R.id.btn_blind, View.VISIBLE);
        v.setTextViewText(R.id.btn_next, "다음 문제");
        v.setTextViewText(R.id.scene, label(q));
        v.setTextViewText(R.id.count, (it.at + 1) + " / " + it.size);
        v.setTextViewText(R.id.situ, q.optString("q"));
        v.setTextViewText(R.id.said, hide ? "듣기를 눌러 소리로만 들어 보세요." : "“" + q.optString("said") + "”");
        v.setTextColor(R.id.said, ctx.getColor(hide ? R.color.muted : R.color.sign));
        v.setTextViewText(R.id.btn_say, chosen < 0 ? "듣기" : "대답 듣기");

        List<Integer> order = optionOrder(p, it.key);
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
                // 답을 고른 뒤에는 남아 있는 보기 칸을 눌러도 다음 문제로 넘어간다
                v.setOnClickPendingIntent(OPTS[d], next);
            }
        }
        if (chosen < 0) {
            v.setViewVisibility(R.id.result, View.GONE);
        } else {
            v.setViewVisibility(R.id.result, View.VISIBLE);
            v.setOnClickPendingIntent(R.id.verdict, next);
            v.setTextViewText(R.id.verdict, (good ? "통했다 · " : "안 통했다 · ") + why + (good ? "" : " 2세트 뒤와 내일 다시 나옵니다."));
            v.setTextColor(R.id.verdict, ctx.getColor(good ? R.color.ok_text : R.color.no_text));
        }
    }
}
