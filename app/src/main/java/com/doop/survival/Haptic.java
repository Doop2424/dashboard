package com.doop.survival;

import android.content.Context;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** 맞히면 가볍게 톡톡, 틀리면 묵직하게 두 번 울린다. */
final class Haptic {
    private Haptic() {
    }

    static void play(Context ctx, boolean right) {
        try {
            Vibrator v = ctx.getSystemService(Vibrator.class);
            if (v == null || !v.hasVibrator()) return;
            VibrationEffect e = right
                    ? VibrationEffect.createWaveform(new long[]{0, 18, 55, 30}, new int[]{0, 110, 0, 230}, -1)
                    : VibrationEffect.createWaveform(new long[]{0, 110, 80, 110}, new int[]{0, 200, 0, 200}, -1);
            v.vibrate(e);
        } catch (Exception ignored) {
        }
    }
}
