/*
 * Copyright (C) 2018 The Android Open Source Project
 * Copyright (C) 2023 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License
 */

package com.android.dialer.main.impl.bottomnav;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.IntDef;
import androidx.annotation.Nullable;

import com.android.dialer.R;
import com.android.dialer.common.Assert;
import com.android.dialer.common.LogUtil;
import com.android.dialer.main.impl.MainActivity;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.List;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.Shader;
import android.graphics.RenderEffect;

/** Dialer Bottom Nav Bar for {@link MainActivity}. */
public final class BottomNavBar extends FrameLayout {

  /** Index for each tab in the bottom nav. */
  @Retention(RetentionPolicy.SOURCE)
  @IntDef({
    TabIndex.NONE,
    TabIndex.SPEED_DIAL,
    TabIndex.CALL_LOG,
    TabIndex.CONTACTS,
    TabIndex.VOICEMAIL,
  })
  public @interface TabIndex {
    int NONE = -1;
    int SPEED_DIAL = 0;
    int CALL_LOG = 1;
    int CONTACTS = 2;
    int VOICEMAIL = 3;
  }

  private final List<OnBottomNavTabSelectedListener> listeners = new ArrayList<>();

  private BottomNavItem speedDial;
  private BottomNavItem callLog;
  private BottomNavItem contacts;
  private BottomNavItem voicemail;
  private @TabIndex int selectedTab;

  private View keypadTab;
  private View keypadContent;
  private ImageView keypadIcon;
  private TextView keypadLabel;
  private boolean keypadActive;
  @Nullable private Runnable onLeaveKeypad;

  // The lens under the chosen tab, as in Penguin Laboratory's tab bar.
  private GlassNavigator navigator;
  private LinearLayout row;
  @Nullable private View lensView;
  private int touchSlop;
  private float downX;
  private boolean sliding;
  private int overSlot = -1;

  // As Penguin Laboratory's bar, scrolling a list shrinks the bar to the current tab.
  // 0 shows every tab; 1 shows only the current one, in a pill one tab wide. The tabs keep their
  // full-width layout throughout and slide under the pill's edge, so nothing jumps.
  private float collapse;
  private int fullWidth;
  @Nullable private Runnable onExpandRequested;

  public BottomNavBar(Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
  }

  @Override
  protected void onFinishInflate() {
    super.onFinishInflate();
    speedDial = findViewById(R.id.speed_dial_tab);
    callLog = findViewById(R.id.call_log_tab);
    contacts = findViewById(R.id.contacts_tab);
    voicemail = findViewById(R.id.voicemail_tab);

    speedDial.setup(R.string.tab_title_speed_dial, R.drawable.quantum_ic_star_outline_vd_theme_24,
            R.drawable.quantum_ic_star_vd_theme_24);
    callLog.setup(R.string.dialer_title, R.drawable.quantum_ic_access_time_vd_theme_24,
            R.drawable.quantum_ic_access_time_vd_theme_24);
    contacts.setup(R.string.contacts_title, R.drawable.quantum_ic_people_vd_theme_24,
            R.drawable.quantum_ic_people_vd_theme_24);
    voicemail.setup(R.string.tab_title_voicemail, R.drawable.quantum_ic_voicemail_vd_theme_24,
            R.drawable.quantum_ic_voicemail_vd_theme_24);



    speedDial.setOnClickListener(v -> onTabClicked(TabIndex.SPEED_DIAL));
    callLog.setOnClickListener(v -> onTabClicked(TabIndex.CALL_LOG));
    contacts.setOnClickListener(v -> onTabClicked(TabIndex.CONTACTS));
    voicemail.setOnClickListener(v -> onTabClicked(TabIndex.VOICEMAIL));

    keypadTab = findViewById(R.id.keypad_tab);
    keypadContent = findViewById(R.id.keypad_tab_content);
    keypadIcon = findViewById(R.id.fab);
    keypadLabel = findViewById(R.id.fab_label);

    navigator = findViewById(R.id.bottom_nav_navigator);
    row = findViewById(R.id.bottom_nav_row);
    touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
    navigator.setListener(this::onLensFrame);
  }

  /** The tabs the lens can rest on, left to right. */
  private List<View> slots() {
    List<View> slots = new ArrayList<>();
    for (int i = 0; i < row.getChildCount(); i++) {
      View child = row.getChildAt(i);
      if (child.getVisibility() == View.VISIBLE) {
        slots.add(child);
      }
    }
    return slots;
  }

  private float centerOf(View view) {
    return row.getLeft() + view.getLeft() + view.getWidth() / 2f;
  }

  private void moveLens(boolean animate) {
    if (lensView == null || lensView.getWidth() == 0) {
      return;
    }
    if (animate) {
      navigator.glideTo(centerOf(lensView));
    } else {
      navigator.snapTo(centerOf(lensView));
    }
  }

  @Override
  protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
    super.onLayout(changed, left, top, right, bottom);
    List<View> slots = slots();
    if (!slots.isEmpty()) {
      navigator.setSlotWidth(slots.get(0).getWidth());
    }
    // First layout, rotation or a tab shown or hidden: keep the lens on its tab.
    moveLens(false);
  }

  /** Magnifies the tabs under the lens while it is swollen. */
  private void onLensFrame(float centerX, float swell) {
    float zoom = navigator.isGlass() ? 0.14f : 0.06f;
    for (View slot : slots()) {
      float width = Math.max(slot.getWidth(), 1);
      float near = Math.max(0f, 1f - Math.abs(centerOf(slot) - centerX) / width);
      float scale = 1f + zoom * swell * near;
      slot.setScaleX(scale);
      slot.setScaleY(scale);
    }
  }

  /** Called when the shrunk bar is tapped, or a tab is chosen while it is shrunk. */
  public void setOnExpandRequestedListener(@Nullable Runnable listener) {
    onExpandRequested = listener;
  }

  public boolean isCollapsed() {
    return collapse > 0f;
  }

  /** Width of the bar holding only the current tab: one tab slot. */
  public int collapsedWidth() {
    View current = lensView;
    int width = current != null ? current.getWidth() + 2 * row.getLeft() : 0;
    return Math.max(getHeight(), width);
  }

  /** Moves between every tab (0) and only the current tab (1). */
  public void setCollapseProgress(float progress) {
    if (collapse == progress) {
      return;
    }
    boolean wasExpanded = collapse == 0f;
    collapse = progress;
    if (wasExpanded) {
      sliding = false;
      navigator.setLensPressed(false);
    }
    float shift = lensView != null ? -lensView.getLeft() * progress : 0f;
    row.setTranslationX(shift);
    navigator.setTranslationX(shift);
    navigator.setAlpha(1f - progress);
    for (int i = 0; i < row.getChildCount(); i++) {
      View child = row.getChildAt(i);
      child.setAlpha(child == lensView ? 1f : 1f - progress);
    }
    if (progress == 0f) {
      requestLayout();
    }
    invalidate();
  }

  @Override
  protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    if (collapse > 0f && fullWidth > 0) {
      // Keep the tabs laid out across the full bar while the pill around them narrows.
      super.onMeasure(
          MeasureSpec.makeMeasureSpec(fullWidth, MeasureSpec.EXACTLY), heightMeasureSpec);
      return;
    }
    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    fullWidth = getMeasuredWidth();
  }

  @Override
  protected void dispatchDraw(android.graphics.Canvas canvas) {
    if (collapse > 0f && getParent() instanceof View) {
      int save = canvas.save();
      canvas.clipRect(0, 0, ((View) getParent()).getWidth() - getLeft(), getHeight());
      super.dispatchDraw(canvas);
      canvas.restoreToCount(save);
      return;
    }
    super.dispatchDraw(canvas);
  }

  private int slotAt(float x) {
    List<View> slots = slots();
    for (int i = 0; i < slots.size(); i++) {
      if (x < row.getLeft() + slots.get(i).getRight()) {
        return i;
      }
    }
    return slots.size() - 1;
  }

  /** Where the lens aims for a finger at [x]: a little past the end tabs at most. */
  private float aimFor(float x) {
    List<View> slots = slots();
    if (slots.isEmpty()) {
      return x;
    }
    float slack = slots.get(0).getWidth() * 0.2f;
    float first = centerOf(slots.get(0)) - slack;
    float last = centerOf(slots.get(slots.size() - 1)) + slack;
    return Math.max(first, Math.min(last, x));
  }

  private void startSliding(float x) {
    sliding = true;
    getParent().requestDisallowInterceptTouchEvent(true);
    navigator.follow(aimFor(x));
  }

  /** The tab under a released finger. */
  private void choose(int index) {
    List<View> slots = slots();
    if (index < 0 || index >= slots.size()) {
      moveLens(true);
      return;
    }
    View view = slots.get(index);
    if (view != lensView) {
      performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
      if (view == keypadTab) {
        keypadTab.performClick();
      } else if (view == speedDial) {
        onTabClicked(TabIndex.SPEED_DIAL);
      } else if (view == callLog) {
        onTabClicked(TabIndex.CALL_LOG);
      } else if (view == contacts) {
        onTabClicked(TabIndex.CONTACTS);
      } else if (view == voicemail) {
        onTabClicked(TabIndex.VOICEMAIL);
      }
    }
    // Back onto the chosen tab, or onto the old one if nothing changed.
    moveLens(true);
  }

  @Override
  public boolean onInterceptTouchEvent(MotionEvent event) {
    if (collapse > 0f) {
      return true;
    }
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        downX = event.getX();
        sliding = false;
        overSlot = slotAt(downX);
        navigator.setLensPressed(true);
        break;
      case MotionEvent.ACTION_MOVE:
        if (!sliding && Math.abs(event.getX() - downX) > touchSlop) {
          startSliding(event.getX());
          return true;
        }
        break;
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL:
        if (!sliding) {
          navigator.setLensPressed(false);
        }
        break;
      default:
        break;
    }
    return false;
  }

  @Override
  public boolean onTouchEvent(MotionEvent event) {
    float x = event.getX();
    if (collapse > 0f) {
      if (event.getActionMasked() == MotionEvent.ACTION_UP && onExpandRequested != null) {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        onExpandRequested.run();
      }
      return true;
    }
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        downX = x;
        sliding = false;
        overSlot = slotAt(x);
        navigator.setLensPressed(true);
        return true;
      case MotionEvent.ACTION_MOVE:
        if (!sliding && Math.abs(x - downX) > touchSlop) {
          startSliding(x);
        }
        if (sliding) {
          navigator.follow(aimFor(x));
          int now = slotAt(x);
          if (now != overSlot) {
            overSlot = now;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
          }
        }
        return true;
      case MotionEvent.ACTION_UP:
        navigator.setLensPressed(false);
        sliding = false;
        choose(slotAt(x));
        return true;
      case MotionEvent.ACTION_CANCEL:
        navigator.setLensPressed(false);
        sliding = false;
        moveLens(true);
        return true;
      default:
        return super.onTouchEvent(event);
    }
  }

  private void onTabClicked(@TabIndex int tab) {
    if (keypadActive && onLeaveKeypad != null) {
      onLeaveKeypad.run();
    }
    selectTab(tab);
  }

  public void setOnLeaveKeypadListener(@Nullable Runnable listener) {
    onLeaveKeypad = listener;
  }

  public void setKeypadActive(boolean active) {
    if (keypadActive == active) {
      return;
    }
    keypadActive = active;
    if (active) {
      setSelected(keypadTab);
    } else {
      setSelected(viewForTab(selectedTab));
    }
    int color = getContext().getColor(
        active ? R.color.dialer_nav_accent : R.color.dialer_label_secondary);
    keypadIcon.setImageTintList(ColorStateList.valueOf(color));
    keypadLabel.setTextColor(color);
  }

  @Nullable
  private View viewForTab(@TabIndex int tab) {
    switch (tab) {
      case TabIndex.SPEED_DIAL:
        return speedDial;
      case TabIndex.CALL_LOG:
        return callLog;
      case TabIndex.CONTACTS:
        return contacts;
      case TabIndex.VOICEMAIL:
        return voicemail;
      default:
        return null;
    }
  }





  private void setSelected(View view) {
    if (keypadActive && view != keypadTab) {
      return;
    }
    speedDial.setSelected(view == speedDial);
    callLog.setSelected(view == callLog);
    contacts.setSelected(view == contacts);
    voicemail.setSelected(view == voicemail);
    lensView = view;
    moveLens(true);
  }

  /**
   * Select tab for uesr and non-user click.
   *
   * @param tab {@link TabIndex}
   */
  public void selectTab(@TabIndex int tab) {
    if (tab == TabIndex.SPEED_DIAL) {
      selectedTab = TabIndex.SPEED_DIAL;
      setSelected(speedDial);
    } else if (tab == TabIndex.CALL_LOG) {
      selectedTab = TabIndex.CALL_LOG;
      setSelected(callLog);
    } else if (tab == TabIndex.CONTACTS) {
      selectedTab = TabIndex.CONTACTS;
      setSelected(contacts);
    } else if (tab == TabIndex.VOICEMAIL) {
      selectedTab = TabIndex.VOICEMAIL;
      setSelected(voicemail);
    } else {
      throw new IllegalStateException("Invalid tab: " + tab);
    }

    updateListeners(selectedTab);
    if (collapse > 0f && onExpandRequested != null) {
      onExpandRequested.run();
    }
  }

  /**
   * Displays or hides the voicemail tab.
   *
   * <p>In the event that the voicemail tab was earlier visible but is now no longer visible, we
   * move to the speed dial tab.
   *
   * @param showTab whether to hide or show the voicemail
   */
  public void showVoicemail(boolean showTab) {
    LogUtil.i("OldMainActivityPeer.showVoicemail", "showing Tab:%b", showTab);
    int voicemailpreviousVisibility = voicemail.getVisibility();
    voicemail.setVisibility(View.GONE);
    int voicemailcurrentVisibility = voicemail.getVisibility();

    if (voicemailpreviousVisibility != voicemailcurrentVisibility
        && voicemailpreviousVisibility == View.VISIBLE
        && getSelectedTab() == TabIndex.VOICEMAIL) {
      LogUtil.i("OldMainActivityPeer.showVoicemail", "hid VM tab and moved to speed dial tab");
      selectTab(TabIndex.CALL_LOG);
    }
  }

  public void showSpeedDial(boolean showTab) {
    LogUtil.i("OldMainActivityPeer.showSpeedDial", "showing Tab:%b", showTab);
    int speedDialPreviousVisibility = speedDial.getVisibility();
    speedDial.setVisibility(showTab ? View.VISIBLE : View.GONE);
    int speedDialCurrentVisibility = speedDial.getVisibility();

    if (speedDialPreviousVisibility != speedDialCurrentVisibility
        && speedDialPreviousVisibility == View.VISIBLE
        && getSelectedTab() == TabIndex.SPEED_DIAL) {
      LogUtil.i("OldMainActivityPeer.showSpeedDial", "hid SD tab and moved to call log tab");
      selectTab(TabIndex.CALL_LOG);  // or any fallback tab
    }
}


  public void setNotificationCount(@TabIndex int tab, int count) {
    if (tab == TabIndex.SPEED_DIAL) {
      speedDial.setNotificationCount(count);
    } else if (tab == TabIndex.CALL_LOG) {
      callLog.setNotificationCount(count);
    } else if (tab == TabIndex.CONTACTS) {
      contacts.setNotificationCount(count);
    } else if (tab == TabIndex.VOICEMAIL) {
      voicemail.setNotificationCount(count);
    } else {
      throw new IllegalStateException("Invalid tab: " + tab);
    }
  }

  public void addOnTabSelectedListener(OnBottomNavTabSelectedListener listener) {
    listeners.add(listener);
  }

  private void updateListeners(@TabIndex int tabIndex) {
    for (OnBottomNavTabSelectedListener listener : listeners) {
      switch (tabIndex) {
        case TabIndex.SPEED_DIAL:
          listener.onSpeedDialSelected();
          break;
        case TabIndex.CALL_LOG:
          listener.onCallLogSelected();
          break;
        case TabIndex.CONTACTS:
          listener.onContactsSelected();
          break;
        case TabIndex.VOICEMAIL:
          listener.onVoicemailSelected();
          break;
        default:
          throw Assert.createIllegalStateFailException("Invalid tab: " + tabIndex);
      }
    }
  }

  @TabIndex
  public int getSelectedTab() {
    return selectedTab;
  }

  /** Listener for bottom nav tab's on click events. */
  public interface OnBottomNavTabSelectedListener {

    /** Speed dial tab was clicked. */
    void onSpeedDialSelected();

    /** Call Log tab was clicked. */
    void onCallLogSelected();

    /** Contacts tab was clicked. */
    void onContactsSelected();

    /** Voicemail tab was clicked. */
    void onVoicemailSelected();
  }
}
