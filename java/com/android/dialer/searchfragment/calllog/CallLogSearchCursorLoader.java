/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.searchfragment.calllog;

import android.content.Context;
import android.database.Cursor;
import android.provider.CallLog.Calls;

import androidx.loader.content.CursorLoader;

/** Loads recent calls for search; the cursor filters them as the query changes. */
public final class CallLogSearchCursorLoader extends CursorLoader {

  private static final int RECENT_CALLS = 500;

  private final String query;

  public CallLogSearchCursorLoader(Context context, String query) {
    super(
        context,
        Calls.CONTENT_URI
            .buildUpon()
            .appendQueryParameter(Calls.LIMIT_PARAM_KEY, String.valueOf(RECENT_CALLS))
            .build(),
        CallLogSearchCursor.PROJECTION,
        null,
        null,
        Calls.DATE + " DESC");
    this.query = query;
  }

  @Override
  public Cursor loadInBackground() {
    try (Cursor calls = super.loadInBackground()) {
      return new CallLogSearchCursor(getContext(), calls, query);
    }
  }
}
