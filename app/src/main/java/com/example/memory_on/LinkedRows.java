package com.example.memory_on;

import android.app.Activity;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

// 연결된 사람 목록 줄 만들기와 연결 끊기임 (어르신 화면과 보호자 화면이 같이 씀).
// 서버는 uid를 안 주고 연결 id와 연결한 시각만 줌. 어르신 이름은 연결된 뒤 snapshot이 올라온 다음에만 있음.
public final class LinkedRows {

    private LinkedRows() {
    }

    public static String formatDate(long ms) {
        return new SimpleDateFormat("M월 d일", Locale.KOREA).format(new Date(ms));
    }

    public static void show(Activity activity, LinearLayout list, View emptyText, JSONArray links,
                            int labelRes, OnUnlink onUnlink) {
        show(activity, list, emptyText, links, labelRes, onUnlink, null);
    }

    public static void show(Activity activity, LinearLayout list, View emptyText, JSONArray links,
                            int labelRes, OnUnlink onUnlink, OnOpen onOpen) {
        show(activity, list, emptyText, links, labelRes, 0, onUnlink, onOpen);
    }

    public static void show(Activity activity, LinearLayout list, View emptyText, JSONArray links,
                            int labelRes, int namedLabelRes, OnUnlink onUnlink, OnOpen onOpen) {
        list.removeAllViews();
        emptyText.setVisibility(links.length() == 0 ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(activity);
        for (int i = 0; i < links.length(); i++) {
            JSONObject link = links.optJSONObject(i);
            if (link == null) {
                continue;
            }
            final String linkId = link.optString("linkId");
            View row = inflater.inflate(R.layout.item_linked_person, list, false);
            String date = formatDate(link.optLong("createdAtMs"));
            String elderName = namedLabelRes == 0 || link.isNull("elderName")
                    ? "" : link.optString("elderName", "").trim();
            ((TextView) row.findViewById(R.id.tv_linked_label)).setText(elderName.isEmpty()
                    ? activity.getString(labelRes, date)
                    : activity.getString(namedLabelRes, elderName, date));
            row.findViewById(R.id.btn_unlink).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onUnlink.onUnlink(linkId);
                }
            });
            if (onOpen != null) {
                row.setClickable(true);
                row.setFocusable(true);
                row.setForeground(ContextCompat.getDrawable(activity, selectableBackground(activity)));
                row.findViewById(R.id.img_linked_chevron).setVisibility(View.VISIBLE);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        onOpen.onOpen(linkId);
                    }
                });
            }
            list.addView(row);
        }
    }

    private static int selectableBackground(Activity activity) {
        TypedValue value = new TypedValue();
        activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }

    public interface OnUnlink {
        void onUnlink(String linkId);
    }

    public interface OnOpen {
        void onOpen(String linkId);
    }

    public static void confirmUnlink(Activity activity, String linkId, Runnable onDone) {
        new AlertDialog.Builder(activity)
                .setMessage(R.string.unlink_confirm)
                .setPositiveButton(R.string.btn_unlink, (d, which) ->
                        RelayApi.call(activity, "DELETE", "/api/links/" + linkId, null, new RelayApi.Callback() {
                            @Override
                            public void onSuccess(JSONObject result) {
                                onDone.run();
                            }

                            @Override
                            public void onError(String errorCode, String message) {
                                if (!activity.isFinishing() && !activity.isDestroyed()) {
                                    AppSnackbar.show(activity.findViewById(android.R.id.content), message, R.string.btn_ok);
                                }
                                onDone.run();
                            }
                        }))
                .setNegativeButton(R.string.btn_dialog_cancel, null)
                .show();
    }
}
