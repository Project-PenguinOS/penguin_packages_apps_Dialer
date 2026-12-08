/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.main.impl.bottomnav;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.Nullable;
import com.android.dialer.R;
import com.android.dialer.util.GlassSettings;

/**
 * The lens under the chosen tab, as in Penguin Laboratory's tab bar: it glides between tabs,
 * swells like a lifted droplet while pressed or travelling far, stretches with speed and can
 * follow a finger.
 */
final class GlassNavigator extends View {

  /** Called each frame the lens moves, with its centre and swell (0-1). */
  interface Listener {
    void onLensFrame(float centerX, float swell);
  }

  /** A damped spring, stepped once per frame. */
  private static final class Spring {
    float value = Float.NaN;
    float velocity;
    float target;
    final float stiffness;
    final float damping;
    final float rest;

    Spring(float stiffness, float ratio, float rest) {
      this.stiffness = stiffness;
      this.damping = 2f * ratio * (float) Math.sqrt(stiffness);
      this.rest = rest;
    }

    boolean moving() {
      return value != target || velocity != 0f;
    }

    void snap(float to) {
      value = to;
      target = to;
      velocity = 0f;
    }

    void step(float seconds) {
      float left = seconds;
      while (left > 0f) {
        float h = Math.min(left, 0.004f);
        float force = -stiffness * (value - target) - damping * velocity;
        velocity += force * h;
        value += velocity * h;
        left -= h;
      }
      if (Math.abs(value - target) < rest && Math.abs(velocity) < rest * 10f) {
        snap(target);
      }
    }
  }

  // Moving between tabs: a ~0.35 s glide that settles without a visible bounce.
  private final Spring position = new Spring(280f, 0.82f, 0.5f);
  private final Spring swellIn = new Spring(520f, 0.8f, 0.002f);
  private final Spring swellOut = new Spring(320f, 0.9f, 0.002f);
  private float swell;
  private float swellVelocity;
  // Under the finger the lens trails by about this long, enough to hide touch jitter.
  private static final float FOLLOW_LAG_MS = 28f;

  private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF rect = new RectF();
  private final float density;

  private float slotWidth;
  private boolean pressed;
  private boolean far;
  private boolean following;
  private float followAim;
  private float followSpeed;
  private long lastFrame;
  private boolean ticking;
  @Nullable private Listener listener;

  private boolean glass = true;
  private float frost = 1f;
  private float tint;
  private float highlight = 1f;
  private int accent;

  public GlassNavigator(Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    density = getResources().getDisplayMetrics().density;
    rim.setStyle(Paint.Style.STROKE);
    accent = context.getColor(R.color.dialer_nav_accent);
    readSettings();
    setWillNotDraw(false);
  }

  @Override
  protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    // Fill the bar without sizing it: in a wrap_content bar a plain View would take the whole
    // height it is offered and stretch the bar over the screen. The tab row sets the height.
    setMeasuredDimension(
        getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec),
        MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
            ? MeasureSpec.getSize(heightMeasureSpec)
            : 0);
  }

  /** Re-reads the Phone app's glass switch and the shared look. */
  void readSettings() {
    Context context = getContext();
    glass = GlassSettings.isOn(context);
    frost = GlassSettings.frost(context);
    tint = GlassSettings.tint(context);
    highlight = GlassSettings.highlight(context);
    invalidate();
  }

  boolean isGlass() {
    return glass;
  }

  void setListener(@Nullable Listener listener) {
    this.listener = listener;
  }

  void setSlotWidth(float width) {
    if (slotWidth != width) {
      slotWidth = width;
      invalidate();
    }
  }

  float center() {
    return position.value;
  }

  /** Puts the lens on [x] at once, as on the first layout or after rotating. */
  void snapTo(float x) {
    if (!following && (Float.isNaN(position.value) || !position.moving())) {
      position.snap(x);
      frame();
    }
  }

  /** Glides the lens to [x], swelling it on the way when it has far to go. */
  void glideTo(float x) {
    if (Float.isNaN(position.value)) {
      position.snap(x);
      frame();
      return;
    }
    following = false;
    far = Math.abs(position.value - x) > slotWidth * 0.5f;
    position.velocity = followSpeed != 0f ? followSpeed : position.velocity;
    followSpeed = 0f;
    position.target = x;
    start();
  }

  /** Swells the droplet while a finger is down. */
  void setLensPressed(boolean down) {
    pressed = down;
    start();
  }

  /** Starts or moves the finger the lens trails behind. */
  void follow(float x) {
    following = true;
    followAim = x;
    start();
  }

  boolean isFollowing() {
    return following;
  }

  private void start() {
    if (!ticking) {
      ticking = true;
      lastFrame = 0L;
      postOnAnimation(this::tick);
    }
  }

  private void tick() {
    long now = System.nanoTime();
    float dtMs = lastFrame == 0L ? 8f : Math.min((now - lastFrame) / 1_000_000f, 48f);
    lastFrame = now;
    if (Float.isNaN(position.value)) {
      position.snap(followAim);
    }
    if (following) {
      float from = position.value;
      float next = from + (followAim - from) * (1f - (float) Math.exp(-dtMs / FOLLOW_LAG_MS));
      position.snap(next);
      followSpeed = (next - from) / dtMs * 1000f;
    } else {
      position.step(dtMs / 1000f);
      if (!position.moving()) {
        far = false;
      }
    }
    // Swollen while pressed or while gliding far; otherwise it settles back into the bar.
    boolean up = pressed || (far && position.moving());
    Spring spring = up ? swellIn : swellOut;
    spring.value = swell;
    spring.velocity = swellVelocity;
    spring.target = up ? 1f : 0f;
    spring.step(dtMs / 1000f);
    swell = Math.max(0f, Math.min(1.2f, spring.value));
    swellVelocity = spring.velocity;
    frame();
    if (following || position.moving() || spring.moving()) {
      postOnAnimation(this::tick);
    } else {
      ticking = false;
    }
  }

  private void frame() {
    invalidate();
    if (listener != null && !Float.isNaN(position.value)) {
      listener.onLensFrame(position.value, glass ? swell : swell * 0.4f);
    }
  }

  private boolean dark() {
    return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
        == Configuration.UI_MODE_NIGHT_YES;
  }

  private static int withAlpha(int color, float alpha) {
    int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
    return (a << 24) | (color & 0xFFFFFF);
  }

  @Override
  protected void onDraw(Canvas canvas) {
    if (Float.isNaN(position.value) || slotWidth <= 0f) {
      return;
    }
    float s = glass ? swell : swell * 0.4f;
    float speed = Math.max(Math.abs(position.velocity), Math.abs(followSpeed));
    float stretch = Math.min(speed / 6000f, 0.22f);
    float inset = 4f * density;
    float rowHeight = getHeight() - 2f * inset;
    float w = (slotWidth - inset) * (1f + 0.30f * s) * (1f + stretch);
    float h = rowHeight * (1f + 0.38f * s) * (1f - stretch * 0.35f);
    float cx = position.value;
    float cy = getHeight() / 2f;
    rect.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
    float radius = h / 2f;
    boolean dark = dark();

    if (!glass) {
      // A flat capsule, as in a Material navigation bar.
      fill.clearShadowLayer();
      fill.setShader(null);
      fill.setColor(withAlpha(accent, dark ? 0.24f : 0.16f));
      canvas.drawRoundRect(rect, radius, radius, fill);
      return;
    }

    // The frost and the accent tint fade as the droplet clears.
    float frostAlpha = ((dark ? 0.5f : 0.55f) * (1f - s) + 0.22f * s) * frost;
    int frostColor = dark ? 0x3A3A3C : 0xFFFFFF;
    fill.setShader(null);
    if (s > 0.01f) {
      fill.setShadowLayer(10f * density * s, 0f, 2f * density * s, withAlpha(0, 0.28f * s));
    } else {
      fill.clearShadowLayer();
    }
    fill.setColor(withAlpha(frostColor, frostAlpha));
    canvas.drawRoundRect(rect, radius, radius, fill);
    fill.clearShadowLayer();
    fill.setColor(withAlpha(accent, 0.10f * (1f - s)));
    canvas.drawRoundRect(rect, radius, radius, fill);
    if (tint != 0f) {
      fill.setColor(tint > 0f ? withAlpha(0xFFFFFF, 0.35f * tint) : withAlpha(0, 0.45f * -tint));
      canvas.drawRoundRect(rect, radius, radius, fill);
    }

    // The rim: brightest along the top where the light falls.
    rim.setStrokeWidth((1f + 0.6f * s) * density);
    rim.setShader(
        new LinearGradient(
            0f,
            rect.top,
            0f,
            rect.bottom,
            new int[] {
              withAlpha(0xFFFFFF, (dark ? 0.5f : 0.95f) * highlight),
              withAlpha(0xFFFFFF, (0.15f + 0.2f * s) * highlight),
              withAlpha(0xFFFFFF, (dark ? 0.3f : 0.6f) * highlight),
            },
            new float[] {0f, 0.5f, 1f},
            Shader.TileMode.CLAMP));
    float half = rim.getStrokeWidth() / 2f;
    rect.inset(half, half);
    canvas.drawRoundRect(rect, radius - half, radius - half, rim);
  }
}
