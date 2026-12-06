package com.example.memory_on;

import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;

// 앱의 모든 Snackbar가 쓰는 모양임 (흰 바탕, 어두운 글자, 둥근 모서리, 그림자). 글자 20sp, 동작 버튼 18sp, 10초 동안 보임.
// Toast는 10초가 안 돼서 Snackbar를 씀. Material 라이브러리만 씀.
public class AppSnackbar {
    private static final int DURATION_MS = 10000;
    private static final int PADDING_DP = 16;
    private static final int ELEVATION_DP = 8;

    private AppSnackbar() {
    }

    public static void show(View anchor, String message, int actionTextRes) {
        show(anchor, message, actionTextRes, null);
    }

    public static void show(View anchor, String message, int actionTextRes, Runnable onAction) {
        Snackbar snackbar = Snackbar.make(anchor, message, Snackbar.LENGTH_INDEFINITE);
        snackbar.setDuration(DURATION_MS);
        snackbar.setAction(actionTextRes,new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                snackbar.dismiss();
                if (onAction != null) {
                    onAction.run();
                }
            }
        });

        float density = anchor.getResources().getDisplayMetrics().density;
        View view = snackbar.getView();
        snackbar.setBackgroundTint(ContextCompat.getColor(anchor.getContext(), R.color.white));
        view.setBackgroundResource(R.drawable.bg_snackbar);
        view.setBackgroundTintList(null);
        view.setElevation(ELEVATION_DP * density);
        int pad = Math.round(PADDING_DP * density);
        if (view instanceof ViewGroup && ((ViewGroup) view).getChildCount() > 0) {
            View content = ((ViewGroup) view).getChildAt(0);
            content.setPadding(pad, pad, pad, pad);
        }

        TextView text = view.findViewById(com.google.android.material.R.id.snackbar_text);
        text.setTextSize(20);
        text.setMaxLines(3);
        text.setEllipsize(null);
        text.setTextColor(ContextCompat.getColor(anchor.getContext(), R.color.text));
        text.setText(boldFirstSentence(message));

        TextView action = view.findViewById(com.google.android.material.R.id.snackbar_action);
        action.setTextSize(18);
        action.setTypeface(action.getTypeface(), Typeface.BOLD);
        snackbar.show();
    }

    private static CharSequence boldFirstSentence(String message) {
        int end = message.indexOf('.');
        if (end < 0) {
            return message;
        }
        SpannableString span = new SpannableString(message);
        span.setSpan(new StyleSpan(Typeface.BOLD), 0, end + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return span;
    }
}
