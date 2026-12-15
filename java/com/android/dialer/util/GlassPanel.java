package com.android.dialer.util;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.WindowManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import java.util.List;
import java.util.function.Consumer;

public final class GlassPanel {

  private final WindowManager windowManager;
  private final View root;
  private final FrameLayout container;
  private final WindowManager.LayoutParams params;
  private final boolean matchWidth;
  private final int marginStart;
  private final int marginEnd;
  private final int marginBottom;
  private final boolean alignEnd;
  private final float translationX;
  private boolean added;

  // Raising the panel above the keyboard while it holds a text field.
  private final int imeGap;
  private boolean followIme;
  private boolean imeShown;
  private int lift;
  private int liftTarget;
  private ValueAnimator liftAnimator;
  private long imeDuration = 250;
  private Interpolator imeInterpolator = new PathInterpolator(0.2f, 0f, 0f, 1f);
  private Consumer<Boolean> imeListener;
  private Runnable moveListener;

  private GlassPanel(Activity activity, View root, View view) {
    this.windowManager = activity.getWindowManager();
    this.root = root;
    RelativeLayout.LayoutParams lp = (RelativeLayout.LayoutParams) view.getLayoutParams();
    matchWidth = lp.width == ViewGroup.LayoutParams.MATCH_PARENT;
    marginStart = lp.getMarginStart();
    marginEnd = lp.getMarginEnd();
    marginBottom = lp.bottomMargin;
    int[] rules = lp.getRules();
    alignEnd =
        rules[RelativeLayout.ALIGN_PARENT_END] != 0
            || rules[RelativeLayout.ALIGN_PARENT_RIGHT] != 0;
    translationX = view.getTranslationX();

    ((ViewGroup) view.getParent()).removeView(view);
    view.setTranslationX(0);
    container = new FrameLayout(activity);
    container.addView(
        view,
        new FrameLayout.LayoutParams(
            matchWidth ? ViewGroup.LayoutParams.MATCH_PARENT : lp.width, lp.height));

    params =
        new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
    params.setFitInsetsTypes(0);
    params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
    imeGap = Math.round(8 * activity.getResources().getDisplayMetrics().density);
    container.setWindowInsetsAnimationCallback(
        new WindowInsetsAnimation.Callback(WindowInsetsAnimation.Callback.DISPATCH_MODE_STOP) {
          @Override
          public void onPrepare(WindowInsetsAnimation animation) {
            if ((animation.getTypeMask() & WindowInsets.Type.ime()) != 0) {
              imeDuration = animation.getDurationMillis();
              if (animation.getInterpolator() != null) {
                imeInterpolator = animation.getInterpolator();
              }
            }
          }

          @Override
          public WindowInsets onProgress(
              WindowInsets insets, List<WindowInsetsAnimation> runningAnimations) {
            return insets;
          }
        });
    container.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          followKeyboard(insets);
          return insets;
        });
    params.gravity = Gravity.BOTTOM | (alignEnd ? Gravity.END : Gravity.START);
    params.setTitle("DialerGlassPanel");

    View decor = activity.getWindow().getDecorView();
    root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> update());
    root.getViewTreeObserver().addOnGlobalLayoutListener(this::updateVisibility);
    Runnable add =
        () -> {
          params.token = decor.getWindowToken();
          update();
          windowManager.addView(container, params);
          added = true;
        };
    decor.addOnAttachStateChangeListener(
        new View.OnAttachStateChangeListener() {
          @Override
          public void onViewAttachedToWindow(View v) {
            if (!added) {
              add.run();
            }
          }

          @Override
          public void onViewDetachedFromWindow(View v) {
            if (added) {
              windowManager.removeViewImmediate(container);
              added = false;
            }
          }
        });
    if (decor.isAttachedToWindow()) {
      add.run();
    }
  }

  public static GlassPanel host(Activity activity, View root, View view) {
    return new GlassPanel(activity, root, view);
  }

  /** Lets the panel take the keyboard focus, for a text field inside it. */
  public void setFocusable(boolean focusable) {
    int flags = focusable ? 0 : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
    if ((params.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == flags) {
      return;
    }
    params.flags = (params.flags & ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) | flags;
    if (added) {
      windowManager.updateViewLayout(container, params);
    }
  }

  /** Keeps the panel shown and sitting just above the keyboard instead of hiding under it. */
  public void setFollowIme(boolean follow) {
    if (followIme == follow) {
      return;
    }
    followIme = follow;
    if (follow) {
      WindowInsets insets = container.getRootWindowInsets();
      if (insets != null) {
        followKeyboard(insets);
      }
    } else {
      animateLift(0);
      setImeShown(false);
    }
    updateVisibility();
  }

  public void setImeListener(Consumer<Boolean> listener) {
    imeListener = listener;
  }

  /** Called while the panel moves, so content under it can keep clear. */
  public void setMoveListener(Runnable listener) {
    moveListener = listener;
  }

  /** Distance from the bottom of the screen to the bottom of the panel. */
  public int getBottomOffset() {
    return params.y;
  }

  private void followKeyboard(WindowInsets insets) {
    if (!followIme) {
      return;
    }
    boolean shown = insets.isVisible(WindowInsets.Type.ime());
    int target = 0;
    if (shown) {
      // The panel's frame is anchored to the bottom of the screen, so the part of the keyboard it
      // overlaps plus its offset is the keyboard's height.
      int overlap = insets.getInsets(WindowInsets.Type.ime()).bottom;
      target = overlap > 0 ? Math.max(0, overlap + params.y + imeGap - baseY()) : liftTarget;
    }
    if (Math.abs(target - liftTarget) > 1) {
      animateLift(target);
    }
    setImeShown(shown);
  }

  private void setImeShown(boolean shown) {
    if (imeShown != shown) {
      imeShown = shown;
      if (imeListener != null) {
        imeListener.accept(shown);
      }
    }
  }

  private void animateLift(int target) {
    liftTarget = target;
    if (liftAnimator != null) {
      liftAnimator.cancel();
    }
    if (lift == target) {
      return;
    }
    ValueAnimator animator = ValueAnimator.ofInt(lift, target);
    animator.setDuration(imeDuration);
    animator.setInterpolator(imeInterpolator);
    animator.addUpdateListener(
        a -> {
          lift = (int) a.getAnimatedValue();
          update();
        });
    liftAnimator = animator;
    animator.start();
  }

  private int baseY() {
    return marginBottom + root.getPaddingBottom();
  }

  private void updateVisibility() {
    WindowInsets insets = root.getRootWindowInsets();
    boolean ime = insets != null && insets.isVisible(WindowInsets.Type.ime());
    container.setVisibility(ime && !followIme ? View.GONE : View.VISIBLE);
  }

  private void update() {
    int shift = Math.round(alignEnd ? -translationX : translationX);
    int width =
        matchWidth
            ? Math.max(0, root.getWidth() - marginStart - marginEnd)
            : WindowManager.LayoutParams.WRAP_CONTENT;
    int x = (alignEnd ? marginEnd : marginStart) + shift;
    int y = baseY() + lift;
    if ((matchWidth && root.getWidth() == 0)
        || (params.width == width && params.x == x && params.y == y)) {
      return;
    }
    params.width = width;
    params.x = x;
    params.y = y;
    if (added) {
      windowManager.updateViewLayout(container, params);
    }
    if (moveListener != null) {
      moveListener.run();
    }
  }
}
