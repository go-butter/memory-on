package com.example.memory_on;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;

// 전체 화면 음성 입력임 (layout_ai_chat_voice). AI 채팅과 가족 등록 관계 칸이 같이 씀. 기기 안 인식기(createOnDeviceSpeechRecognizer)만 쓰고 기본 인식기나 RecognizerIntent 화면으로 넘어가지 않음.
// 인식한 글은 로그에 찍지 않음. callback이 main thread가 아닐 수 있어서 runOnUiThread로 옮김. 이 객체는 Activity의 onCreate에서 만들어야 함 (권한 launcher 등록 때문).
public class VoiceInputHelper {

    public interface Callback {
        void onConfirm(String text);

        boolean canConfirm(String text);

        void onProblem(int messageResId);
    }

    private static final int VOICE_IDLE = 0;
    private static final int VOICE_LISTENING = 1;
    private static final int VOICE_HEARD = 2;

    private final AppCompatActivity activity;
    private final Callback callback;
    private final View overlay;
    private final TextView textTitle;
    private final TextView textLabel;
    private final TextView textRecog;
    private final TextView btnConfirm;
    private final OnBackPressedCallback backCallback;
    private final ActivityResultLauncher<String> micPermissionLauncher;

    private int state = VOICE_IDLE;
    private SpeechRecognizer recognizer;
    private VoiceListener listener;
    private AlertDialog micDialog;

    public VoiceInputHelper(AppCompatActivity activity, int confirmLabelResId, Callback callback) {
        this.activity = activity;
        this.callback = callback;
        overlay = activity.findViewById(R.id.voice_overlay);
        textTitle = activity.findViewById(R.id.text_voice_title);
        textLabel = activity.findViewById(R.id.text_voice_label);
        textRecog = activity.findViewById(R.id.text_voice_recog);
        btnConfirm = activity.findViewById(R.id.btn_voice_send);
        btnConfirm.setText(confirmLabelResId);

        activity.findViewById(R.id.btn_voice_cancel).setOnClickListener(v -> close());
        activity.findViewById(R.id.btn_voice_again).setOnClickListener(v -> startListening());
        btnConfirm.setOnClickListener(v -> confirm());

        backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                close();
            }
        };
        activity.getOnBackPressedDispatcher().addCallback(activity, backCallback);

        micPermissionLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), this::onMicPermissionResult);
    }

    private boolean onDeviceVoiceAvailable() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && SpeechRecognizer.isOnDeviceRecognitionAvailable(activity);
    }

    public void start() {
        if (!onDeviceVoiceAvailable()) {
            showProblem(R.string.ai_chat_voice_unavailable);
            return;
        }
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening();
        } else if (activity.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            showMicRationale();
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
        }
    }

    private void showMicRationale() {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (micDialog != null) {
            micDialog.dismiss();
        }
        micDialog = new AlertDialog.Builder(activity)
                .setMessage(R.string.ai_chat_mic_rationale)
                .setPositiveButton(R.string.ai_chat_mic_rationale_continue,
                        (dialog, which) -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO))
                .setNegativeButton(R.string.btn_dialog_cancel,
                        (dialog, which) -> showProblem(R.string.ai_chat_voice_denied))
                .show();
    }

    private void onMicPermissionResult(boolean granted) {
        if (granted) {
            startListening();
        } else {
            showProblem(R.string.ai_chat_voice_denied);
        }
    }

    private void startListening() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            showProblem(R.string.ai_chat_voice_unavailable);
            return;
        }
        destroyRecognizer();
        try {
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);
        } catch (UnsupportedOperationException e) {
            showProblem(R.string.ai_chat_voice_unavailable);
            return;
        }
        listener = new VoiceListener();
        recognizer.setRecognitionListener(listener);
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR");
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);

        InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(overlay.getWindowToken(), 0);
        }
        showUi(VOICE_LISTENING, "");
        recognizer.startListening(intent);
    }

    private void showUi(int newState, String recogText) {
        state = newState;
        overlay.setVisibility(View.VISIBLE);
        backCallback.setEnabled(true);
        textTitle.setText(newState == VOICE_LISTENING
                ? R.string.ai_chat_voice_listening : R.string.ai_chat_voice_heard);
        textLabel.setVisibility(newState == VOICE_LISTENING ? View.VISIBLE : View.INVISIBLE);
        textRecog.setText(recogText);
        refreshConfirm();
    }

    public void close() {
        destroyRecognizer();
        state = VOICE_IDLE;
        overlay.setVisibility(View.GONE);
        backCallback.setEnabled(false);
    }

    public void destroy() {
        destroyRecognizer();
        if (micDialog != null) {
            micDialog.dismiss();
        }
    }

    private void destroyRecognizer() {
        listener = null;
        if (recognizer != null) {
            recognizer.cancel();
            recognizer.destroy();
            recognizer = null;
        }
    }

    private void confirm() {
        String text = textRecog.getText().toString().trim();
        if (!callback.canConfirm(text)) {
            return;
        }
        close();
        callback.onConfirm(text);
    }

    public void refreshConfirm() {
        boolean can = state != VOICE_IDLE && callback.canConfirm(textRecog.getText().toString());
        btnConfirm.setEnabled(can);
        btnConfirm.setAlpha(can ? 1f : 0.4f);
    }

    private void showProblem(int messageResId) {
        close();
        Toast.makeText(activity, messageResId, Toast.LENGTH_LONG).show();
        callback.onProblem(messageResId);
    }

    private void onVoiceError(int errorCode) {
        switch (VoiceInputErrors.kindOf(errorCode)) {
            case NOT_HEARD:
                showProblem(R.string.ai_chat_voice_not_heard);
                break;
            case LANGUAGE_UNSUPPORTED:
                showProblem(R.string.ai_chat_voice_lang_unsupported);
                break;
            case LANGUAGE_MISSING:
                showProblem(R.string.ai_chat_voice_lang_missing);
                break;
            case PERMISSION:
                showProblem(R.string.ai_chat_voice_denied);
                break;
            default:
                showProblem(R.string.ai_chat_voice_error);
                break;
        }
    }

    private class VoiceListener implements RecognitionListener {
        private String firstResult(Bundle bundle) {
            ArrayList<String> list = bundle == null
                    ? null : bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            return list == null || list.isEmpty() ? "" : list.get(0);
        }

        private boolean stale() {
            return activity.isDestroyed() || listener != this;
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            activity.runOnUiThread(() -> {
                String text = firstResult(partialResults);
                if (!stale() && state == VOICE_LISTENING && !text.isEmpty()) {
                    textRecog.setText(text);
                    refreshConfirm();
                }
            });
        }

        @Override
        public void onResults(Bundle results) {
            activity.runOnUiThread(() -> {
                if (stale()) {
                    return;
                }
                String text = firstResult(results).trim();
                if (text.isEmpty()) {
                    onVoiceError(SpeechRecognizer.ERROR_NO_MATCH);
                    return;
                }
                destroyRecognizer();
                showUi(VOICE_HEARD, text);
            });
        }

        @Override
        public void onError(int error) {
            activity.runOnUiThread(() -> {
                if (!stale()) {
                    onVoiceError(error);
                }
            });
        }

        @Override
        public void onReadyForSpeech(Bundle params) {
        }

        @Override
        public void onBeginningOfSpeech() {
        }

        @Override
        public void onRmsChanged(float rmsdB) {
        }

        @Override
        public void onBufferReceived(byte[] buffer) {
        }

        @Override
        public void onEndOfSpeech() {
        }

        @Override
        public void onEvent(int eventType, Bundle params) {
        }
    }
}