package com.example.memory_on;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;
import java.util.Locale;

// 기기에 있는 TextToSpeech로 글을 읽음. AI 채팅과 누구예요 결과 화면이 같이 씀. 버튼을 눌렀을 때만 읽고 자동으로 읽지 않음.
// 화면의 onStop에서 stop(), onDestroy에서 shutdown()을 불러 줘야 함. callback이 main thread가 아닐 수 있어서 runOnUiThread로 옮김. 읽을 글을 로그에 찍지 않음.
public class TtsSpeaker {

    public interface Listener {
        void onPlayingChanged(String id, boolean playing);
    }

    private static final int TTS_INIT = 0;
    private static final int TTS_READY = 1;
    private static final int TTS_NO_VOICE = 2;
    private static final int TTS_ERROR = 3;

    private final AppCompatActivity activity;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private TextToSpeech tts;
    private int ttsStatus = TTS_INIT;
    private String speakingId;
    private String lastUtteranceId;
    private String pendingSpeakId;
    private String pendingSpeakText;
    private AlertDialog ttsDialog;

    public TtsSpeaker(AppCompatActivity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        tts = new TextToSpeech(activity, status -> {
            handler.post(() -> onInit(status));
        });
    }

    public void toggle(String id, String text) {
        if (ttsStatus == TTS_NO_VOICE) {
            showDialog(R.string.ai_chat_tts_no_voice, true);
        } else if (ttsStatus == TTS_ERROR) {
            showDialog(R.string.ai_chat_tts_error, false);
        } else if (ttsStatus == TTS_INIT) {
            pendingSpeakId = id;
            pendingSpeakText = text;
        } else if (id.equals(speakingId)) {
            tts.stop();
            clearSpeaking();
        } else {
            speak(id, text);
        }
    }

    public void stop() {
        pendingSpeakId = null;
        pendingSpeakText = null;
        if (tts != null) {
            tts.stop();
        }
        clearSpeaking();
    }

    public void shutdown() {
        handler.removeCallbacksAndMessages(null);
        if (ttsDialog != null) {
            ttsDialog.dismiss();
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
    }

    private void onInit(int status) {
        if (activity.isDestroyed() || tts == null) {
            return;
        }
        if (status != TextToSpeech.SUCCESS) {
            ttsStatus = TTS_ERROR;
        } else {
            int result = tts.setLanguage(Locale.KOREA);
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                ttsStatus = TTS_NO_VOICE;
            } else {
                ttsStatus = TTS_READY;
                tts.setOnUtteranceProgressListener(new SpeechListener());
            }
        }
        if (pendingSpeakId != null) {
            String id = pendingSpeakId;
            String text = pendingSpeakText;
            pendingSpeakId = null;
            pendingSpeakText = null;
            toggle(id, text);
        }
    }

    private void speak(String id, String text) {
        List<String> parts = SpeechText.split(SpeechText.forSpeech(text),
                TextToSpeech.getMaxSpeechInputLength());
        if (parts.isEmpty()) {
            return;
        }
        clearSpeaking();
        speakingId = id;
        lastUtteranceId = id + "/" + (parts.size() - 1);
        listener.onPlayingChanged(id, true);
        for (int i = 0; i < parts.size(); i++) {
            int queueMode = i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
            if (tts.speak(parts.get(i), queueMode, null, id + "/" + i) != TextToSpeech.SUCCESS) {
                tts.stop();
                clearSpeaking();
                showDialog(R.string.ai_chat_tts_error, false);
                return;
            }
        }
    }

    private void clearSpeaking() {
        String id = speakingId;
        speakingId = null;
        lastUtteranceId = null;
        if (id != null) {
            listener.onPlayingChanged(id, false);
        }
    }

    private String itemIdOf(String utteranceId) {
        int slash = utteranceId.lastIndexOf('/');
        return slash < 0 ? utteranceId : utteranceId.substring(0, slash);
    }

    private void showDialog(int messageResId, boolean withInstall) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (ttsDialog != null) {
            ttsDialog.dismiss();
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setMessage(messageResId)
                .setNegativeButton(R.string.btn_ok, null);
        if (withInstall) {
            builder.setPositiveButton(R.string.ai_chat_tts_install, (dialog, which) -> openVoiceInstall());
        }
        ttsDialog = builder.show();
    }

    private void openVoiceInstall() {
        try {
            activity.startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.ai_chat_tts_install_fail, Toast.LENGTH_SHORT).show();
        }
    }

    private class SpeechListener extends UtteranceProgressListener {
        @Override
        public void onStart(String utteranceId) {
        }

        @Override
        public void onDone(String utteranceId) {
            activity.runOnUiThread(() -> {
                if (!activity.isDestroyed() && utteranceId.equals(lastUtteranceId)) {
                    clearSpeaking();
                }
            });
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onError(String utteranceId) {
            // API 21부터 아래 onError(String, int)가 불려서 여기는 안 씀
        }

        @Override
        public void onError(String utteranceId, int errorCode) {
            activity.runOnUiThread(() -> {
                if (!activity.isDestroyed() && itemIdOf(utteranceId).equals(speakingId)) {
                    clearSpeaking();
                    showDialog(R.string.ai_chat_tts_error, false);
                }
            });
        }

        @Override
        public void onStop(String utteranceId, boolean interrupted) {
            activity.runOnUiThread(() -> {
                if (!activity.isDestroyed() && itemIdOf(utteranceId).equals(speakingId)) {
                    clearSpeaking();
                }
            });
        }
    }
}