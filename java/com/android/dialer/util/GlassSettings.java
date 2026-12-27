/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.util;

import android.content.Context;
import android.os.UserManager;
import android.provider.Settings;

import androidx.preference.PreferenceManager;

import com.android.dialer.R;

/**
 * Penguin Laboratory's Liquid Glass settings for the Phone app: its own switch, and the look
 * shared with the system and the other apps.
 */
public final class GlassSettings {

  private static final String PLACE = "penguin_liquid_glass_place_dialer";

  private GlassSettings() {}

  /** Whether the Phone app draws Liquid Glass, apart from the system's switch. */
  public static boolean isOn(Context context) {
    return Settings.Secure.getInt(context.getContentResolver(), PLACE, 1) != 0;
  }

  public static boolean isCallBackgroundBlurOn(Context context) {
    return context.getSystemService(UserManager.class).isUserUnlocked()
        && PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(context.getString(R.string.incall_background_blur_key), false);
  }

  /** Whether the caller screen shows only the name for saved contacts, without the number. */
  public static boolean hideSavedContactNumbers(Context context) {
    return context.getSystemService(UserManager.class).isUserUnlocked()
        && PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(context.getString(R.string.hide_saved_contact_numbers_key), false);
  }

  private static float percent(Context context, String name, int def, int min, int max) {
    int value =
        Settings.Secure.getInt(context.getContentResolver(), "penguin_liquid_glass_" + name, def);
    return Math.max(min, Math.min(max, value)) / 100f;
  }

  /** Blur strength, 0-2 of the default. */
  public static float blur(Context context) {
    return percent(context, "blur", 100, 0, 200);
  }

  /** -1 darkest to 1 lightest. */
  public static float tint(Context context) {
    return percent(context, "tint", 0, -100, 100);
  }

  /** How milky the glass is, 0-2 of the default. */
  public static float frost(Context context) {
    return percent(context, "frost", 100, 0, 200);
  }

  /** Rim and sheen brightness, 0-2 of the default. */
  public static float highlight(Context context) {
    return percent(context, "highlight", 100, 0, 200);
  }

  /** Lens bend, 1 at the default 60%. */
  public static float refraction(Context context) {
    return percent(context, "refraction", 60, 0, 100) / 0.6f;
  }

  /** Penguin Laboratory's Liquid lens, with its values mapped as in SurfaceFlinger. */
  public static boolean lens(Context context) {
    return Settings.Secure.getInt(context.getContentResolver(), "penguin_liquid_glass_lens", 0) != 0;
  }

  /** Depth of the lens rim, in dp. */
  public static float lensDepthDp(Context context) {
    return 3f + percent(context, "lens_depth", 50, 0, 100) * 13f;
  }

  /** How far the rim shifts what is behind it, in dp. */
  public static float lensBendDp(Context context) {
    return percent(context, "lens_bend", 60, 0, 100) * 32f;
  }

  public static float lensChroma(Context context) {
    return percent(context, "lens_chroma", 12, 0, 100) * 1.2f;
  }

  /** How frosted the middle of the lens is, 0 clear to 1. */
  public static float lensFrost(Context context) {
    return percent(context, "lens_frost", 0, 0, 100);
  }

  /** Every glass value, so a screen can tell whether they changed since it was built. */
  public static String signature(Context context) {
    return isOn(context) + "," + blur(context) + "," + tint(context) + "," + frost(context) + ","
        + highlight(context) + "," + refraction(context) + "," + lens(context) + ","
        + lensDepthDp(context) + "," + lensBendDp(context) + "," + lensChroma(context) + ","
        + lensFrost(context);
  }

  /** [color] with its alpha scaled by frost, then moved towards white or black by tint. */
  public static int tinted(Context context, int color) {
    float frost = frost(context);
    float tint = tint(context);
    int a = Math.round(Math.min(255f, (color >>> 24) * frost + 64f * Math.abs(tint)));
    int target = tint >= 0 ? 255 : 0;
    float mix = Math.abs(tint) * 0.6f;
    int r = Math.round(((color >> 16) & 0xff) * (1 - mix) + target * mix);
    int g = Math.round(((color >> 8) & 0xff) * (1 - mix) + target * mix);
    int b = Math.round((color & 0xff) * (1 - mix) + target * mix);
    return (a << 24) | (r << 16) | (g << 8) | b;
  }
}
