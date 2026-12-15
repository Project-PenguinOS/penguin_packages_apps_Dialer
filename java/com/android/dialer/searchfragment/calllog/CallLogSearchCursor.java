/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.searchfragment.calllog;

import android.content.Context;
import android.database.AbstractCursor;
import android.database.Cursor;
import android.provider.CallLog.Calls;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.android.dialer.R;
import com.android.dialer.searchfragment.common.SearchCursor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Recent calls matching the search query, newest first, one row per number with how many of its
 * recent calls matched, under a "Calls" header.
 */
public final class CallLogSearchCursor extends AbstractCursor implements SearchCursor {

  static final String[] PROJECTION = {Calls.NUMBER, Calls.CACHED_NAME, Calls.TYPE, Calls.DATE};

  public static final int NAME = 1;
  public static final int NUMBER = 2;
  public static final int TYPE = 3;
  public static final int DATE = 4;
  public static final int COUNT = 5;

  private static final String[] COLUMNS = {
    HEADER_PROJECTION[0], "name", "number", "type", "date", "count"
  };
  private static final int MAX_ROWS = 8;

  private static final class Entry {
    final String name;
    final String number;
    final int type;
    final long date;
    int count = 1;

    Entry(String name, String number, int type, long date) {
      this.name = name;
      this.number = number;
      this.type = type;
      this.date = date;
    }
  }

  private final String header;
  private final List<Entry> calls = new ArrayList<>();
  private final List<Entry> shown = new ArrayList<>();
  private String query = "";

  CallLogSearchCursor(Context context, Cursor cursor, String query) {
    header = context.getString(R.string.search_calls_header);
    if (cursor != null) {
      while (cursor.moveToNext()) {
        String number = cursor.getString(0);
        if (TextUtils.isEmpty(number)) {
          continue;
        }
        calls.add(new Entry(cursor.getString(1), number, cursor.getInt(2), cursor.getLong(3)));
      }
    }
    filter(query == null ? "" : query);
  }

  private static String digits(String text) {
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (Character.isDigit(c)) {
        out.append(c);
      }
    }
    return out.toString();
  }

  private void filter(String newQuery) {
    query = newQuery;
    shown.clear();
    String text = newQuery.trim().toLowerCase(Locale.getDefault());
    if (text.isEmpty()) {
      return;
    }
    String queryDigits = digits(text);
    boolean numeric = queryDigits.length() == text.replace(" ", "").replace("+", "").length();
    Map<String, Entry> byNumber = new LinkedHashMap<>();
    for (Entry call : calls) {
      boolean match =
          (!TextUtils.isEmpty(call.name)
                  && call.name.toLowerCase(Locale.getDefault()).contains(text))
              || (numeric && !queryDigits.isEmpty() && digits(call.number).contains(queryDigits));
      if (!match) {
        continue;
      }
      Entry first = byNumber.get(call.number);
      if (first != null) {
        first.count++;
      } else if (byNumber.size() < MAX_ROWS) {
        Entry row = new Entry(call.name, call.number, call.type, call.date);
        byNumber.put(call.number, row);
      }
    }
    shown.addAll(byNumber.values());
  }

  @Override
  public boolean updateQuery(@NonNull String newQuery) {
    if (newQuery.equals(query)) {
      return false;
    }
    int before = getCount();
    filter(newQuery);
    onChange(false);
    return before != 0 || getCount() != 0;
  }

  @Override
  public boolean isHeader() {
    return getPosition() == 0;
  }

  @Override
  public long getDirectoryId() {
    return 0;
  }

  @Override
  public int getCount() {
    return shown.isEmpty() ? 0 : shown.size() + 1;
  }

  @Override
  public String[] getColumnNames() {
    return COLUMNS;
  }

  private Entry row() {
    return shown.get(getPosition() - 1);
  }

  @Override
  public String getString(int column) {
    if (isHeader()) {
      return column == HEADER_TEXT_POSITION ? header : null;
    }
    Entry row = row();
    switch (column) {
      case NAME:
        return row.name;
      case NUMBER:
        return row.number;
      default:
        return String.valueOf(getLong(column));
    }
  }

  @Override
  public long getLong(int column) {
    if (isHeader()) {
      return 0;
    }
    Entry row = row();
    switch (column) {
      case TYPE:
        return row.type;
      case DATE:
        return row.date;
      case COUNT:
        return row.count;
      default:
        return 0;
    }
  }

  @Override
  public short getShort(int column) {
    return (short) getLong(column);
  }

  @Override
  public int getInt(int column) {
    return (int) getLong(column);
  }

  @Override
  public float getFloat(int column) {
    return getLong(column);
  }

  @Override
  public double getDouble(int column) {
    return getLong(column);
  }

  @Override
  public boolean isNull(int column) {
    return getString(column) == null;
  }
}
