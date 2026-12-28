package com.doop.survival;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 위젯에 나오는 내용(문제·카드·녹음).
 * 원본은 저장소의 content 폴더. 설치 파일에 든 것을 기본으로 쓰고,
 * 저장소에서 새로 받아온 것이 있으면 그것을 먼저 쓴다. 받아온 내용이 깨져 있으면 버리고 기존 것을 유지한다.
 */
final class Content {
    static final String BASE = "https://raw.githubusercontent.com/Doop2424/dashboard/survival-widget/content/";
    /** 새 버전 확인용: 저장소의 빌드 설정에 적힌 버전 번호를 읽는다. */
    static final String VERSION_URL = "https://raw.githubusercontent.com/Doop2424/dashboard/survival-widget/app/build.gradle";
    /** 최신 설치 파일. 누르면 브라우저가 내려받는다. */
    static final String APK_URL = "https://github.com/Doop2424/dashboard/releases/download/survival-widget-latest/survival-english.apk";
    private static final String[] FILES = {"cards.json", "picks.json", "talks.json"};
    private static final int MAX_CLIPS_PER_SYNC = 300;
    private static final Map<String, JSONArray> cache = new HashMap<>();
    private static final Map<String, Long> cacheTime = new HashMap<>();
    private static Set<String> assetClips;

    private Content() {
    }

    private static File dir(Context ctx, String name) {
        File d = new File(ctx.getFilesDir(), name);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static synchronized JSONArray load(Context ctx, String name) {
        File f = new File(dir(ctx, "content"), name);
        long stamp = f.exists() ? f.lastModified() : 0L;
        JSONArray a = cache.get(name);
        Long t = cacheTime.get(name);
        if (a != null && t != null && t == stamp) return a;
        a = null;
        if (f.exists()) {
            try (InputStream in = new FileInputStream(f)) {
                JSONArray got = new JSONArray(new String(readAll(in), StandardCharsets.UTF_8));
                if (valid(name, got)) a = got;
            } catch (Exception ignored) {
            }
        }
        if (a == null) {
            try (InputStream in = ctx.getAssets().open(name)) {
                a = new JSONArray(new String(readAll(in), StandardCharsets.UTF_8));
            } catch (Exception ex) {
                a = new JSONArray();
            }
        }
        cache.put(name, a);
        cacheTime.put(name, stamp);
        return a;
    }

    /** 형식이 맞는지 확인. 하나라도 틀리면 파일 전체를 쓰지 않는다. */
    static boolean valid(String name, JSONArray a) {
        if (a == null || a.length() == 0) return false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || o.optString("q").isEmpty()) return false;
            if ("cards.json".equals(name)) {
                if (o.optString("a").isEmpty()) return false;
            } else if ("talks.json".equals(name)) {
                JSONArray turns = o.optJSONArray("turns");
                if (turns == null || turns.length() == 0) return false;
                for (int k = 0; k < turns.length(); k++) if (!validTurn(turns.optJSONObject(k))) return false;
            } else if (!validTurn(o)) {
                return false;
            }
        }
        return true;
    }

    /** 상대의 말 하나와 보기 3개(정답 하나). */
    private static boolean validTurn(JSONObject o) {
        JSONArray opts = o == null ? null : o.optJSONArray("o");
        if (opts == null || o.optString("said").isEmpty() || opts.length() != 3) return false;
        int right = 0;
        for (int k = 0; k < 3; k++) {
            JSONArray one = opts.optJSONArray(k);
            if (one == null || one.optString(0).isEmpty()) return false;
            if (one.optInt(1) == 1) right++;
        }
        return right == 1;
    }

    /** 이어지는 대화에 나오는 영어 문장(상대의 말, 통하는 대답). */
    private static Set<String> talkTexts(Context ctx) {
        Set<String> out = new LinkedHashSet<>();
        JSONArray talks = load(ctx, "talks.json");
        for (int i = 0; i < talks.length(); i++) {
            JSONArray turns = talks.optJSONObject(i).optJSONArray("turns");
            for (int k = 0; turns != null && k < turns.length(); k++) {
                out.add(turns.optJSONObject(k).optString("said"));
                String right = rightAnswer(turns.optJSONObject(k));
                if (!right.isEmpty()) out.add(right);
                String natural = turns.optJSONObject(k).optString("n");
                if (!natural.isEmpty()) out.add(natural);
            }
        }
        return out;
    }

    static String hash(String text) {
        try {
            byte[] d = MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : d) hex.append(String.format("%02x", b));
            return hex.substring(0, 10);
        } catch (Exception e) {
            return "none";
        }
    }

    static synchronized boolean hasAsset(Context ctx, String hash) {
        if (assetClips == null) {
            assetClips = new HashSet<>();
            try {
                String[] names = ctx.getAssets().list("clips");
                if (names != null) assetClips.addAll(Arrays.asList(names));
            } catch (Exception ignored) {
            }
        }
        return assetClips.contains(hash + ".mp3");
    }

    static File clipFile(Context ctx, String hash) {
        return new File(dir(ctx, "clips"), hash + ".mp3");
    }

    static boolean hasClip(Context ctx, String hash) {
        return hasAsset(ctx, hash) || clipFile(ctx, hash).exists();
    }

    /** 녹음 하나를 저장소에서 받아 둔다. 인터넷을 쓰므로 화면을 그리는 흐름에서는 부르지 않는다. */
    static boolean fetchClip(Context ctx, String hash) {
        byte[] b = get(BASE + "clips/" + hash + ".mp3");
        if (b == null || b.length < 200) return false;
        return write(clipFile(ctx, hash), b);
    }

    /** 저장소의 최신 내용을 받아온다. 바뀐 것이 있으면 true. 인터넷을 쓰므로 따로 돌리는 흐름에서만 부른다. */
    static boolean sync(Context ctx) {
        boolean changed = false;
        for (String name : FILES) {
            byte[] b = get(BASE + name);
            if (b == null) continue;
            try {
                if (!valid(name, new JSONArray(new String(b, StandardCharsets.UTF_8)))) continue;
            } catch (Exception e) {
                continue;
            }
            File f = new File(dir(ctx, "content"), name);
            if (f.exists() && f.length() == b.length) {
                try (InputStream in = new FileInputStream(f)) {
                    if (Arrays.equals(readAll(in), b)) continue;
                } catch (Exception ignored) {
                }
            }
            if (write(f, b)) changed = true;
        }
        Set<String> texts = new LinkedHashSet<>();
        JSONArray picks = load(ctx, "picks.json");
        for (int i = 0; i < picks.length(); i++) {
            texts.add(picks.optJSONObject(i).optString("said"));
            String right = rightAnswer(picks.optJSONObject(i));
            if (!right.isEmpty()) texts.add(right);
            String pn = picks.optJSONObject(i).optString("n");
            if (!pn.isEmpty()) texts.add(pn);
        }
        JSONArray cards = load(ctx, "cards.json");
        for (int i = 0; i < cards.length(); i++) {
            texts.add(cards.optJSONObject(i).optString("a"));
            String natural = cards.optJSONObject(i).optString("n");
            if (!natural.isEmpty()) texts.add(natural);
        }
        texts.addAll(talkTexts(ctx));
        int tried = 0;
        for (String t : texts) {
            if (tried >= MAX_CLIPS_PER_SYNC) break;
            String h = hash(t);
            if (hasClip(ctx, h)) continue;
            tried++;
            fetchClip(ctx, h);
        }
        android.content.SharedPreferences.Editor e = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE).edit()
                .putLong("synced", System.currentTimeMillis());
        byte[] gradle = get(VERSION_URL);
        if (gradle != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("versionCode\\s+(\\d+)")
                    .matcher(new String(gradle, StandardCharsets.UTF_8));
            if (m.find()) {
                try {
                    e.putLong("latest", Long.parseLong(m.group(1)));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        e.apply();
        return changed;
    }

    /** 고르기 문제의 통하는 대답(정답). 없으면 빈칸. */
    static String rightAnswer(JSONObject pick) {
        JSONArray o = pick == null ? null : pick.optJSONArray("o");
        if (o == null) return "";
        for (int k = 0; k < o.length(); k++) {
            JSONArray one = o.optJSONArray(k);
            if (one != null && one.optInt(1) == 1) return one.optString(0);
        }
        return "";
    }

    /** 내용에 들어 있는 영어 문장이면 true (녹음이 있거나 받아올 수 있는 문장). */
    static boolean known(Context ctx, String text) {
        JSONArray picks = load(ctx, "picks.json");
        for (int i = 0; i < picks.length(); i++) {
            if (text.equals(picks.optJSONObject(i).optString("said"))) return true;
            if (text.equals(rightAnswer(picks.optJSONObject(i)))) return true;
            if (text.equals(picks.optJSONObject(i).optString("n"))) return true;
        }
        JSONArray cards = load(ctx, "cards.json");
        for (int i = 0; i < cards.length(); i++) {
            JSONObject c = cards.optJSONObject(i);
            if (text.equals(c.optString("a")) || text.equals(c.optString("n"))) return true;
        }
        return talkTexts(ctx).contains(text);
    }

    /** 저장소에 지금 설치된 것보다 새 버전이 있으면 true. 마지막으로 받아온 정보 기준. */
    static boolean updateAvailable(Context ctx) {
        try {
            long mine = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).getLongVersionCode();
            return ctx.getSharedPreferences("widget", Context.MODE_PRIVATE).getLong("latest", 0L) > mine;
        } catch (Exception e) {
            return false;
        }
    }

    /** 6시간마다 받아오도록 예약한다. 처음에는 바로 한 번 받아온다. 여러 번 불러도 한 번만 예약된다. */
    static void schedule(Context ctx) {
        try {
            JobScheduler js = ctx.getSystemService(JobScheduler.class);
            if (js == null) return;
            ComponentName job = new ComponentName(ctx, SyncJob.class);
            if (js.getPendingJob(1) == null) {
                js.schedule(new JobInfo.Builder(1, job)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setPeriodic(6L * 60 * 60 * 1000)
                        .build());
            }
            long synced = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE).getLong("synced", 0L);
            if (synced == 0L && js.getPendingJob(2) == null) {
                js.schedule(new JobInfo.Builder(2, job)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .build());
            }
        } catch (Exception ignored) {
        }
    }

    private static boolean write(File f, byte[] b) {
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(b);
        } catch (Exception e) {
            return false;
        }
        return tmp.renameTo(f);
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > 4 * 1024 * 1024) throw new java.io.IOException("too large");
        }
        return out.toByteArray();
    }

    private static byte[] get(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setUseCaches(false);
            if (c.getResponseCode() != 200) return null;
            try (InputStream in = c.getInputStream()) {
                return readAll(in);
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
