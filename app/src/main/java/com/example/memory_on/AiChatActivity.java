package com.example.memory_on;

import android.content.Context;
import android.graphics.Rect;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.TouchDelegate;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

// AI 채팅 화면임. 답은 RelayChatReplier가 중계 서버에서 받고, 메시지는 화면 회전 때 Bundle에만 담고 저장하지 않음.
// 음성 입력은 VoiceInputHelper(기기 안 인식기만), 소리 읽기는 TtsSpeaker가 하고 스피커 버튼을 눌렀을 때만 읽음.
// 메시지 글을 로그에 찍지 않음.
public class AiChatActivity extends AppCompatActivity {

    private static final String KEY_MESSAGES = "messages";
    private static final String KEY_PENDING = "pending";

    private static final int RECENT_MAX = 10;

    private static final String GREETING_ID = "greeting";

    private ChatReplier replier;
    private final ArrayList<ChatMessage> messages = new ArrayList<>();
    private boolean pending;

    private ScrollView scrollChat;
    private ViewGroup listMessages;
    private EditText editInput;
    private View btnSend;
    private View loadingBubble;

    private TtsSpeaker ttsSpeaker;
    private final HashMap<String, ImageView> speakers = new HashMap<>();

    private VoiceInputHelper voice;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LargeTextMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_ai_chat);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right,
                    Math.max(systemBars.bottom, ime.bottom));
            return insets;
        });

        replier = new RelayChatReplier(this);
        findViews();
        setUpVoice();
        setUpTts();
        showGreetingAndSuggestions();
        setUpInput();
        restoreState(savedInstanceState);
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopSpeech();
        voice.close();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        voice.destroy();
        ttsSpeaker.shutdown();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putSerializable(KEY_MESSAGES, messages);
        outState.putBoolean(KEY_PENDING, pending);
    }

    private void findViews() {
        scrollChat = findViewById(R.id.scroll_chat);
        listMessages = findViewById(R.id.list_messages);
        editInput = findViewById(R.id.edit_input);
        btnSend = findViewById(R.id.btn_send);

        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.btn_mic).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onMicClicked();
            }
        });
        btnSend.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                send();
            }
        });

        scrollChat.addOnLayoutChangeListener((v, left, top, right, bottom,
                                              oldLeft, oldTop, oldRight, oldBottom) -> {
            if (bottom - top < oldBottom - oldTop) {
                scrollToBottom();
            }
        });
    }

    private void showGreetingAndSuggestions() {
        ViewGroup greetingHolder = findViewById(R.id.greeting_holder);
        View greeting = inflateAiBubble(greetingHolder);
        String elderName = ElderProfile.getName(this);
        String greetingText = elderName == null ? getString(R.string.ai_chat_greeting)
                : getString(R.string.ai_chat_greeting_named, elderName);
        ((TextView) greeting.findViewById(R.id.text_message)).setText(greetingText);
        setUpSpeaker(greeting, GREETING_ID, greetingText);
        greetingHolder.addView(greeting);

        ViewGroup listSuggestions = findViewById(R.id.list_suggestions);
        int[] suggestions = {R.string.ai_chat_suggest_1, R.string.ai_chat_suggest_2,
                R.string.ai_chat_suggest_3};
        for (final int resId : suggestions) {
            View chip = LayoutInflater.from(this)
                    .inflate(R.layout.item_chat_suggestion, listSuggestions, false);
            ((TextView) chip.findViewById(R.id.text_suggestion)).setText(resId);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    fillInput(getString(resId));
                }
            });
            listSuggestions.addView(chip);
        }
    }

    private void setUpInput() {
        editInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateSendButton();
            }
        });
        editInput.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                scrollToBottom();
            }
        });
        updateSendButton();
    }

    @SuppressWarnings({"unchecked", "deprecation"})
    private void restoreState(Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            return;
        }
        ArrayList<ChatMessage> saved =
                (ArrayList<ChatMessage>) savedInstanceState.getSerializable(KEY_MESSAGES);
        if (saved != null) {
            messages.addAll(saved);
            for (ChatMessage message : messages) {
                addBubble(message);
            }
        }
        if (savedInstanceState.getBoolean(KEY_PENDING) && !messages.isEmpty()
                && messages.get(messages.size() - 1).role == ChatMessage.Role.USER) {
            pending = true;
            updateSendButton();
            ChatMessage last = messages.get(messages.size() - 1);
            List<ChatMessage> before =
                    ChatMessages.recent(messages.subList(0, messages.size() - 1), RECENT_MAX);
            showLoading();
            requestReply(last.text, before);
        }
        scrollToBottom();
    }

    private void fillInput(String text) {
        editInput.setText(text);
        editInput.setSelection(text.length());
        focusInput();
    }

    private void focusInput() {
        editInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(editInput, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void updateSendButton() {
        btnSend.setEnabled(ChatMessages.canSend(editInput.getText().toString(), pending));
        if (voice != null) {
            voice.refreshConfirm();
        }
    }

    private void send() {
        String text = editInput.getText().toString().trim();
        if (!ChatMessages.canSend(text, pending)) {
            return;
        }
        editInput.setText("");
        submit(text);
    }

    private void submit(String text) {
        pending = true;
        updateSendButton();

        List<ChatMessage> before = ChatMessages.recent(messages, RECENT_MAX);
        ChatMessage userMessage = ChatMessage.user(text);
        messages.add(userMessage);
        addBubble(userMessage);

        showLoading();
        requestReply(text, before);
    }

    private void requestReply(String userText, List<ChatMessage> before) {
        replier.reply(userText, before, new ChatReplier.Callback() {
            @Override
            public void onSuccess(String replyText) {
                runOnUiThread(() -> onReply(replyText));
            }

            @Override
            public void onFailure(int messageResId) {
                runOnUiThread(() -> onReplyFailed(userText, messageResId));
            }
        });
    }

    private void onReply(String replyText) {
        if (isDestroyed()) {
            return;
        }
        removeLoading();
        ChatMessage reply = ChatMessage.ai(replyText);
        messages.add(reply);
        addBubble(reply);
        pending = false;
        updateSendButton();
    }

    private void onReplyFailed(String userText, int messageResId) {
        if (isDestroyed()) {
            return;
        }
        removeLoading();
        pending = false;
        if (editInput.getText().length() == 0) {
            editInput.setText(userText);
            editInput.setSelection(userText.length());
        }
        updateSendButton();
        Toast.makeText(this, messageResId, Toast.LENGTH_LONG).show();
    }

    private void addBubble(ChatMessage message) {
        View bubble;
        if (message.role == ChatMessage.Role.USER) {
            bubble = LayoutInflater.from(this).inflate(R.layout.item_chat_user, listMessages, false);
        } else {
            bubble = inflateAiBubble(listMessages);
        }
        ((TextView) bubble.findViewById(R.id.text_message)).setText(message.text);
        setUpSpeaker(bubble, message.id, message.text);
        listMessages.addView(bubble);
        scrollToBottom();
    }

    private View inflateAiBubble(ViewGroup parent) {
        return LayoutInflater.from(this).inflate(R.layout.item_chat_ai, parent, false);
    }

    private void showLoading() {
        removeLoading();
        loadingBubble = inflateAiBubble(listMessages);
        ((TextView) loadingBubble.findViewById(R.id.text_message)).setText(R.string.ai_chat_loading);
        loadingBubble.findViewById(R.id.btn_speaker).setVisibility(View.GONE);
        listMessages.addView(loadingBubble);
        scrollToBottom();
    }

    private void removeLoading() {
        if (loadingBubble != null) {
            listMessages.removeView(loadingBubble);
            loadingBubble = null;
        }
    }

    private void stopSpeech() {
        ttsSpeaker.stop();
    }

    private void setUpVoice() {
        voice = new VoiceInputHelper(this, R.string.ai_chat_voice_send, new VoiceInputHelper.Callback() {
            @Override
            public void onConfirm(String text) {
                submit(text);
            }

            @Override
            public boolean canConfirm(String text) {
                return ChatMessages.canSend(text, pending);
            }

            @Override
            public void onProblem(int messageResId) {
                focusInput();
            }
        });
    }

    private void onMicClicked() {
        stopSpeech();
        voice.start();
    }

    private void setUpTts() {
        ttsSpeaker = new TtsSpeaker(this, (id, playing) -> showSpeakerState(id, playing));
    }

    private void setUpSpeaker(View bubble, String id, String text) {
        ImageView speaker = bubble.findViewById(R.id.btn_speaker);
        speakers.put(id, speaker);
        speaker.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ttsSpeaker.toggle(id, text);
            }
        });
        expandTouchArea(speaker, bubble);
    }

    private void expandTouchArea(View speaker, View bubble) {
        int min = (int) (48 * getResources().getDisplayMetrics().density);
        bubble.addOnLayoutChangeListener((v, left, top, right, bottom,
                                          oldLeft, oldTop, oldRight, oldBottom) -> {
            Rect area = new Rect();
            speaker.getHitRect(area);
            area.inset(-Math.max(0, (min - area.width()) / 2), -Math.max(0, (min - area.height()) / 2));
            bubble.setTouchDelegate(new TouchDelegate(area, speaker));
        });
    }

    private void showSpeakerState(String id, boolean playing) {
        ImageView speaker = speakers.get(id);
        if (speaker == null) {
            return;
        }
        speaker.setImageResource(playing ? R.drawable.ic_chat_stop : R.drawable.ic_chat_speaker);
        speaker.setContentDescription(getString(
                playing ? R.string.cd_ai_chat_speaker_stop : R.string.cd_ai_chat_speaker));
    }

    private void scrollToBottom() {
        scrollChat.post(() -> scrollChat.scrollTo(0, findViewById(R.id.list_content).getBottom()));
    }
}
