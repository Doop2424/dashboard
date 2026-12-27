package com.doop.survival;

import android.content.Context;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** 정답은 고른 진동(연습 화면의 "정답 진동 고르기"), 오답은 묵직하게 두 번 울린다. */
final class Haptic {
    /** 순서는 연습 화면(index.html)의 HAP 목록과 같아야 한다. 마지막은 진동 없음. */
    private static final long[][] T = {
            {0, 18, 55, 30}, {0, 35, 60, 45}, {0, 15}, {0, 15, 45, 20, 45, 30}, {0, 80}, {0, 10, 28, 10, 28, 10, 28, 18}, {}};
    private static final int[][] A = {
            {0, 110, 0, 230}, {0, 255, 0, 255}, {0, 160}, {0, 90, 0, 170, 0, 255}, {0, 110}, {0, 140, 0, 170, 0, 200, 0, 255}, {}};

    private Haptic() {
    }

    static void play(Context ctx, boolean right) {
        if (right) {
            ok(ctx, ctx.getSharedPreferences("widget", Context.MODE_PRIVATE).getInt("hap_ok", 0));
        } else {
            run(ctx, new long[]{0, 110, 80, 110}, new int[]{0, 200, 0, 200});
        }
    }

    static void ok(Context ctx, int id) {
        if (id < 0 || id >= T.length || T[id].length == 0) return;
        run(ctx, T[id], A[id]);
    }

    static void choose(Context ctx, int id) {
        if (id < 0 || id >= T.length) return;
        ctx.getSharedPreferences("widget", Context.MODE_PRIVATE).edit().putInt("hap_ok", id).apply();
        ok(ctx, id);
    }

    private static void run(Context ctx, long[] t, int[] a) {
        try {
            Vibrator v = ctx.getSystemService(Vibrator.class);
            if (v == null || !v.hasVibrator()) return;
            v.vibrate(VibrationEffect.createWaveform(t, a, -1));
        } catch (Exception ignored) {
        }
    }
}
