/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.util;

import android.os.Bundle;
import android.provider.CallLog.Calls;
import android.telephony.TelephonyManager;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.android.dialer.R;

/** Labels for the voice bearer reported by Telecom. */
public final class CallTransport {
  // TelecomManager.EXTRA_CALL_NETWORK_TYPE is hidden from the SDK used to build Dialer.
  private static final String EXTRA_CALL_NETWORK_TYPE = "android.telecom.extra.CALL_NETWORK_TYPE";

  private CallTransport() {}

  @StringRes
  public static int liveLabel(boolean wifi, @Nullable Bundle extras) {
    int network = extras == null
        ? TelephonyManager.NETWORK_TYPE_UNKNOWN
        : extras.getInt(EXTRA_CALL_NETWORK_TYPE, TelephonyManager.NETWORK_TYPE_UNKNOWN);
    if (wifi || network == TelephonyManager.NETWORK_TYPE_IWLAN) {
      return R.string.call_transport_wifi;
    }
    if (network == TelephonyManager.NETWORK_TYPE_NR) {
      return R.string.call_transport_nr;
    }
    if (network == TelephonyManager.NETWORK_TYPE_LTE) {
      return R.string.call_transport_lte;
    }
    return 0;
  }

  @StringRes
  public static int historyLabel(int features) {
    if ((features & Calls.FEATURES_WIFI) != 0) {
      return R.string.call_transport_wifi;
    }
    if ((features & Calls.FEATURES_VONR) != 0) {
      return R.string.call_transport_nr;
    }
    if ((features & Calls.FEATURES_VOLTE) != 0) {
      return R.string.call_transport_lte;
    }
    return 0;
  }
}
