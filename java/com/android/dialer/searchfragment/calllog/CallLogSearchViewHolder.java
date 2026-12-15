/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.searchfragment.calllog;

import android.content.Context;
import android.provider.CallLog.Calls;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.QuickContactBadge;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.android.dialer.R;
import com.android.dialer.contactphoto.ContactPhotoManager;
import com.android.dialer.lettertile.LetterTileDrawable;
import com.android.dialer.searchfragment.common.QueryBoldingUtil;
import com.android.dialer.searchfragment.common.RowClickListener;
import com.android.dialer.searchfragment.common.SearchCursor;

/** A recent call in search results; tapping it calls the number back. */
public final class CallLogSearchViewHolder extends RecyclerView.ViewHolder
    implements View.OnClickListener {

  private final RowClickListener listener;
  private final QuickContactBadge photo;
  private final TextView primary;
  private final TextView secondary;
  private final Context context;
  private String number;
  private int position;

  public CallLogSearchViewHolder(View view, RowClickListener listener) {
    super(view);
    this.listener = listener;
    context = view.getContext();
    view.setOnClickListener(this);
    photo = view.findViewById(R.id.photo);
    primary = view.findViewById(R.id.primary);
    secondary = view.findViewById(R.id.secondary);
    ImageView action = view.findViewById(R.id.call_to_action);
    action.setVisibility(View.GONE);
    View work = view.findViewById(R.id.work_icon);
    if (work != null) {
      work.setVisibility(View.GONE);
    }
  }

  public void bind(SearchCursor cursor, String query) {
    position = cursor.getPosition();
    number = cursor.getString(CallLogSearchCursor.NUMBER);
    String name = cursor.getString(CallLogSearchCursor.NAME);
    int count = cursor.getInt(CallLogSearchCursor.COUNT);
    String title = TextUtils.isEmpty(name) ? number : name;
    if (count > 1) {
      title = context.getString(R.string.search_calls_count, title, count);
    }
    primary.setText(QueryBoldingUtil.getNameWithQueryBolded(query, title, context));
    CharSequence when =
        DateUtils.getRelativeTimeSpanString(
            cursor.getLong(CallLogSearchCursor.DATE),
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE);
    String kind = context.getString(typeLabel(cursor.getInt(CallLogSearchCursor.TYPE)));
    String detail = TextUtils.isEmpty(name) ? kind : kind + " · " + number;
    secondary.setText(
        QueryBoldingUtil.getNumberWithQueryBolded(query, detail + " · " + when));
    ContactPhotoManager.getInstance(context)
        .loadDialerThumbnailOrPhoto(
            photo, null, 0, null, TextUtils.isEmpty(name) ? number : name,
            LetterTileDrawable.TYPE_DEFAULT);
  }

  private static int typeLabel(int type) {
    switch (type) {
      case Calls.OUTGOING_TYPE:
        return R.string.search_calls_outgoing;
      case Calls.MISSED_TYPE:
      case Calls.REJECTED_TYPE:
        return R.string.search_calls_missed;
      default:
        return R.string.search_calls_incoming;
    }
  }

  @Override
  public void onClick(View v) {
    if (!TextUtils.isEmpty(number)) {
      listener.placeVoiceCall(number, position);
    }
  }
}
