package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 메모 쓰기/수정 화면과 저장, 나가기, 삭제 팝업임. 저장하면 MemoRepository에 넣고, "캘린더에 추가"가 켜져 있으면 규칙(MemoScheduleExtractor)으로 일정을 찾아 확인 팝업을 보임 (수정할 때는 다시 뽑지 않음).
// 메모는 AI 메모와 비밀 메모 두 칸이고 캘린더 추가와 MemoScheduleExtractor는 AI 메모만 씀. 비밀 메모는 worker thread에서만 풀고 Intent extra, 일정 화면, 로그에 넣지 않음.
// 못 푼 비밀 메모는 안내 글만 보이고 저장해도 DB의 값을 그대로 둠. DB는 background thread 하나에서만 씀. 메모 내용과 이름을 로그에 찍지 않음.
public class MemoWriteActivity extends AppCompatActivity {

    private static final String EXTRA_PERSON_ID = "extra_person_id";
    private static final String EXTRA_MEMO_ID = "extra_memo_id";

    private static final boolean ADD_TO_CALENDAR_DEFAULT = true;

    private static final float POPUP_DIM = 0.2f;

    public static Intent newIntent(Context context, String personId) {
        Intent intent = new Intent(context, MemoWriteActivity.class);
        intent.putExtra(EXTRA_PERSON_ID, personId);
        return intent;
    }

    public static Intent newEditIntent(Context context, String personId, String memoId) {
        Intent intent = newIntent(context, personId);
        intent.putExtra(EXTRA_MEMO_ID, memoId);
        return intent;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int requestId = 0;

    private FamilyDirectory.Entry person;
    private int year;
    private int month;
    private int day;

    private String memoId;
    private String originalContent;
    private String originalSecret = "";
    private boolean secretUnreadable = false;

    private EditText contentInput;
    private EditText secretInput;
    private SwitchCompat addCalendarSwitch;
    private View saveButton;
    private View deleteButton;

    private final MemoScheduleExtractor extractor = new MemoScheduleExtractor();

    private static final int AFTER_NONE = 0;
    private static final int AFTER_SAVE_SCHEDULE = 1;
    private static final int AFTER_OPEN_EDITOR = 2;

    private VoiceInputHelper voice;
    private AlertDialog popup;
    private ScheduleSuggestDialog suggest;
    private boolean finding;
    private boolean saving;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LargeTextMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        person = FamilyDirectory.getById(this, getIntent().getStringExtra(EXTRA_PERSON_ID));
        if (person == null) {
            finish();
            return;
        }
        memoId = getIntent().getStringExtra(EXTRA_MEMO_ID);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_memo_write);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right,
                    Math.max(systemBars.bottom, ime.bottom));
            return insets;
        });

        findViews();
        showPerson();
        setUpClicks();
        if (isEditMode()) {
            showEditMode();
            setInputsEnabled(false);
            contentInput.addTextChangedListener(contentBold);
            secretInput.addTextChangedListener(secretBold);
            loadMemo(savedInstanceState == null);
        } else {
            if (savedInstanceState == null) {
                addCalendarSwitch.setChecked(ADD_TO_CALENDAR_DEFAULT);
            }
            showToday();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (voice != null) {
            voice.destroy();
        }
        if (popup != null) {
            popup.dismiss();
        }
        if (suggest != null) {
            suggest.dismiss();
        }
        executor.shutdown();
    }

    private boolean isEditMode() {
        return memoId != null;
    }

    private void findViews() {
        contentInput = findViewById(R.id.edit_content);
        secretInput = findViewById(R.id.edit_secret);
        addCalendarSwitch = findViewById(R.id.switch_add_cal);
        saveButton = findViewById(R.id.btn_save);
        deleteButton = findViewById(R.id.btn_delete);
    }

    private void setUpClicks() {
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onExitRequested();
            }
        });
        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onSaveClicked();
            }
        });
        deleteButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onDeleteClicked();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                onExitRequested();
            }
        });
        setUpVoice();
        View.OnClickListener startVoice = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (contentInput.isEnabled()) {
                    voice.start();
                }
            }
        };
        findViewById(R.id.btn_mic).setOnClickListener(startVoice);
        findViewById(R.id.text_mic_label).setOnClickListener(startVoice);
        findViewById(R.id.row_add_cal).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                addCalendarSwitch.toggle();
            }
        });
    }

    private void setUpVoice() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.voice_overlay), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        voice = new VoiceInputHelper(this, R.string.memo_write_voice_confirm, new VoiceInputHelper.Callback() {
            @Override
            public void onConfirm(String text) {
                String old = contentInput.getText().toString();
                contentInput.setText(old.trim().isEmpty() ? text : old.trim() + " " + text);
                contentInput.setSelection(contentInput.getText().length());
            }

            @Override
            public boolean canConfirm(String text) {
                return !text.trim().isEmpty();
            }

            @Override
            public void onProblem(int messageResId) {
                contentInput.requestFocus();
            }
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (voice != null) {
            voice.close();
        }
    }

    private void showToday() {
        Calendar today = Calendar.getInstance();
        year = today.get(Calendar.YEAR);
        month = today.get(Calendar.MONTH) + 1;
        day = today.get(Calendar.DAY_OF_MONTH);
        ((TextView) findViewById(R.id.text_date)).setText(formatDate(year, month, day));
    }

    private void showPerson() {
        FamilyDirectory.bindPhoto(this, person, (ImageView) findViewById(R.id.img_photo));
        ((TextView) findViewById(R.id.text_name)).setText(person.getDisplayName());
    }

    private String formatDate(int y, int m, int d) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(y, m - 1, d);
        String[] weekdays = getResources().getStringArray(R.array.weekday_short);
        String weekday = weekdays[calendar.get(Calendar.DAY_OF_WEEK) - 1];
        return getString(R.string.memo_date_format, y, m, d, weekday);
    }

    private String contentText() {
        return contentInput.getText().toString().trim();
    }

    private String secretText() {
        return secretInput.getText().toString().trim();
    }

    private void showEditMode() {
        ((TextView) findViewById(R.id.text_title)).setText(R.string.memo_edit_title);
        ((TextView) saveButton).setText(R.string.memo_edit_done);
        findViewById(R.id.text_date).setVisibility(View.GONE);
        findViewById(R.id.row_created).setVisibility(View.VISIBLE);
        findViewById(R.id.row_add_cal).setVisibility(View.GONE);
        deleteButton.setVisibility(View.VISIBLE);

        setTopMargin(findViewById(R.id.box_name_date), 9);
        setTopMargin(findViewById(R.id.btn_mic), 25);
        setTopMargin(saveButton, 37);
    }

    private void setTopMargin(View view, int dp) {
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) view.getLayoutParams();
        params.topMargin = dpToPx(dp);
        view.setLayoutParams(params);
    }

    private void setInputsEnabled(boolean enabled) {
        contentInput.setEnabled(enabled);
        secretInput.setEnabled(enabled && !secretUnreadable);
        saveButton.setEnabled(enabled);
        deleteButton.setEnabled(enabled);
    }

    private void loadMemo(boolean fillInput) {
        int request = ++requestId;
        MemoRepository repository = MemoRepository.getInstance(this);
        String id = memoId;
        executor.execute(() -> {
            MemoItem memo = repository.getById(id);
            String secret = null;
            boolean unreadable = false;
            if (memo != null) {
                try {
                    secret = repository.revealSecret(memo);
                } catch (KeystoreCrypto.CryptoException e) {
                    unreadable = true;
                }
            }
            String revealed = secret;
            boolean secretFailed = unreadable;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed() || request != requestId) {
                    return;
                }
                onMemoLoaded(memo, revealed, secretFailed, fillInput);
            });
        });
    }

    private void onMemoLoaded(MemoItem memo, String secret, boolean unreadable, boolean fillInput) {
        if (memo == null || !memo.getPersonId().equals(person.getId())) {
            Toast.makeText(this, R.string.memo_load_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        originalContent = memo.getContent();
        secretUnreadable = unreadable;
        originalSecret = secret == null ? "" : secret;
        ((TextView) findViewById(R.id.text_created)).setText(
                formatDate(memo.getYear(), memo.getMonth(), memo.getDay()));
        Long updatedAt = memo.getUpdatedAtMillis();
        if (updatedAt != null) {
            Calendar updated = Calendar.getInstance();
            updated.setTimeInMillis(updatedAt);
            ((TextView) findViewById(R.id.text_updated)).setText(formatDate(
                    updated.get(Calendar.YEAR), updated.get(Calendar.MONTH) + 1,
                    updated.get(Calendar.DAY_OF_MONTH)));
            findViewById(R.id.row_updated).setVisibility(View.VISIBLE);
        }
        if (fillInput) {
            contentInput.setText(originalContent);
            contentInput.setSelection(contentInput.length());
            secretInput.setText(unreadable ? getString(R.string.secret_unreadable) : originalSecret);
        }
        contentBold.active = true;
        secretBold.active = true;
        setInputsEnabled(true);
    }

    private static class BoldTypingWatcher implements TextWatcher {
        boolean active;
        private int typedStart;
        private int typedCount;

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
            typedStart = start;
            typedCount = active ? count : 0;
        }

        @Override
        public void afterTextChanged(Editable s) {
            if (typedCount <= 0) {
                return;
            }
            int end = Math.min(typedStart + typedCount, s.length());
            if (typedStart < end) {
                s.setSpan(new StyleSpan(Typeface.BOLD), typedStart, end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            typedCount = 0;
        }
    }

    private final BoldTypingWatcher contentBold = new BoldTypingWatcher();
    private final BoldTypingWatcher secretBold = new BoldTypingWatcher();

    private boolean hasEditChanges() {
        return originalContent != null && (!contentText().equals(originalContent.trim())
                || (!secretUnreadable && !secretText().equals(originalSecret.trim())));
    }

    private void onExitRequested() {
        if (saving) {
            return;
        }
        boolean changed = isEditMode() ? hasEditChanges()
                : !contentText().isEmpty() || !secretText().isEmpty();
        if (!changed) {
            finish();
            return;
        }
        showPopup(getString(R.string.memo_popup_exit_title), getString(R.string.memo_popup_exit_msg),
                getString(R.string.memo_popup_keep), null,
                getString(R.string.memo_popup_exit), this::finish, R.color.dark_pink,
                R.drawable.bg_popup_primary);
    }

    private void onSaveClicked() {
        if (contentText().isEmpty() && secretText().isEmpty()) {
            Toast.makeText(this, R.string.memo_write_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        if (isEditMode()) {
            onEditDoneClicked();
            return;
        }
        boolean addToCalendar = addCalendarSwitch.isChecked() && !contentText().isEmpty();
        if (addToCalendar) {
            findSchedule();
        } else {
            showMemoOnlyPopup();
        }
    }

    private void showMemoOnlyPopup() {
        showPopup(getString(R.string.memo_popup_save_title), getString(R.string.memo_popup_cal_off),
                getString(R.string.memo_popup_save), () -> saveMemo(null, AFTER_NONE),
                getString(R.string.memo_popup_reedit), null, R.color.sub_text,
                R.drawable.bg_popup_primary);
    }

    private void findSchedule() {
        if (saving || finding) {
            return;
        }
        finding = true;
        saveButton.setEnabled(false);
        String content = contentText();
        String memoPersonId = person.getId();
        String memoPersonName = person.getDisplayName();
        int y = year;
        int m = month;
        int d = day;
        PeopleRepository people = PeopleRepository.getInstance(this);
        executor.execute(() -> {
            ScheduleDraft draft = extractor.extract(content, memoPersonId, memoPersonName,
                    people.getAll(), y, m, d);
            mainHandler.post(() -> onScheduleFound(draft));
        });
    }

    private void onScheduleFound(ScheduleDraft draft) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        finding = false;
        saveButton.setEnabled(true);
        switch (draft.getStatus()) {
            case FOUND:
                showSuggestDialog(draft);
                break;
            case PAST:
                showMemoOnlyPopup();
                break;
            default:
                showNothingPopup();
                break;
        }
    }

    private void showSuggestDialog(ScheduleDraft draft) {
        if (suggest != null) {
            return;
        }
        suggest = new ScheduleSuggestDialog(this, draft, new ScheduleSuggestDialog.Listener() {
            @Override
            public void onSave(ScheduleDraft chosen) {
                saveMemo(chosen, AFTER_SAVE_SCHEDULE);
            }

            @Override
            public void onEdit(ScheduleDraft chosen) {
                saveMemo(chosen, AFTER_OPEN_EDITOR);
            }

            @Override
            public void onMemoOnly() {
                saveMemo(null, AFTER_NONE);
            }
        });
        suggest.show(() -> suggest = null);
    }

    private void showNothingPopup() {
        ScheduleDraft blank = ScheduleDraft.blank(person.getId(),
                person.getDisplayName());
        showPopup(getString(R.string.memo_nothing_title), getString(R.string.memo_nothing_message),
                getString(R.string.memo_nothing_memo_only), () -> saveMemo(null, AFTER_NONE),
                getString(R.string.memo_nothing_add), () -> saveMemo(blank, AFTER_OPEN_EDITOR),
                R.color.sub_text, R.drawable.bg_popup_primary);
    }

    private void saveMemo(ScheduleDraft draft, int after) {
        if (saving) {
            return;
        }
        saving = true;
        saveButton.setEnabled(false);
        String content = contentText();
        String secret = secretText();
        MemoItem item = new MemoItem(MemoRepository.newId(), person.getId(), year, month, day,
                content, secret.isEmpty() ? null : secret, System.currentTimeMillis(), null);
        MemoRepository repository = MemoRepository.getInstance(this);
        ScheduleRepository schedules = ScheduleRepository.getInstance(this);
        executor.execute(() -> {
            boolean saved = repository.insert(item);
            boolean scheduleSaved = false;
            if (saved && after == AFTER_SAVE_SCHEDULE) {
                scheduleSaved = schedules.insert(toScheduleItem(draft, content));
            }
            boolean finalScheduleSaved = scheduleSaved;
            mainHandler.post(() -> onSaveFinished(saved, draft, after, content, finalScheduleSaved));
        });
    }

    private ScheduleItem toScheduleItem(ScheduleDraft draft, String aiMemo) {
        return new ScheduleItem(ScheduleRepository.newId(), draft.getYear(), draft.getMonth(),
                draft.getDay(), draft.getHour(), draft.getMinute(), draft.getTitle(), draft.getPlace(),
                draft.getPersonName(), aiMemo, null, draft.getPersonId(), 0L, 0L);
    }

    private void onSaveFinished(boolean saved, ScheduleDraft draft, int after, String content,
                                boolean scheduleSaved) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (!saved) {
            saving = false;
            saveButton.setEnabled(true);
            Toast.makeText(this, R.string.memo_write_save_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        if (after == AFTER_OPEN_EDITOR) {
            startActivity(AddScheduleActivity.newIntent(this, draft, content));
        } else if (after == AFTER_SAVE_SCHEDULE) {
            Toast.makeText(this, scheduleSaved
                    ? R.string.memo_write_schedule_saved : R.string.memo_write_schedule_failed,
                    Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    private void onEditDoneClicked() {
        if (saving || originalContent == null) {
            return;
        }
        if (!hasEditChanges()) {
            finish();
            return;
        }
        saving = true;
        setInputsEnabled(false);
        String content = contentText();
        String secret = secretText();
        MemoRepository repository = MemoRepository.getInstance(this);
        String id = memoId;
        boolean keepSecret = secretUnreadable;
        executor.execute(() -> {
            boolean updated = keepSecret ? repository.updateContentOnly(id, content)
                    : repository.update(id, content, secret);
            mainHandler.post(() -> onEditFinished(updated, R.string.memo_edit_save_failed));
        });
    }

    private void onDeleteClicked() {
        if (saving || originalContent == null) {
            return;
        }
        showPopup(getString(R.string.memo_popup_delete_title), getString(R.string.memo_popup_delete_msg),
                getString(R.string.memo_popup_delete), this::deleteMemo,
                getString(R.string.memo_popup_cancel), null, R.color.sub_text,
                R.drawable.bg_popup_primary_mint);
    }

    private void deleteMemo() {
        if (saving) {
            return;
        }
        saving = true;
        setInputsEnabled(false);
        MemoRepository repository = MemoRepository.getInstance(this);
        String id = memoId;
        executor.execute(() -> {
            boolean deleted = repository.delete(id);
            mainHandler.post(() -> onEditFinished(deleted, R.string.memo_delete_failed));
        });
    }

    private void onEditFinished(boolean done, int failedMessageResId) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (done) {
            finish();
            return;
        }
        saving = false;
        setInputsEnabled(true);
        Toast.makeText(this, failedMessageResId, Toast.LENGTH_SHORT).show();
    }

    private void showPopup(String title, String message,
                           String primaryText, Runnable primaryAction,
                           String secondaryText, Runnable secondaryAction, int secondaryTextColor,
                           int primaryBgResId) {
        if (popup != null) {
            return;
        }
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_memo_confirm, null);
        ((TextView) content.findViewById(R.id.text_popup_title)).setText(title);
        ((TextView) content.findViewById(R.id.text_popup_message)).setText(message);
        TextView primary = content.findViewById(R.id.btn_popup_primary);
        TextView secondary = content.findViewById(R.id.btn_popup_secondary);
        primary.setText(primaryText);
        primary.setBackgroundResource(primaryBgResId);
        secondary.setText(secondaryText);
        secondary.setTextColor(ContextCompat.getColor(this, secondaryTextColor));

        AlertDialog dialog = new AlertDialog.Builder(this).setView(content).create();
        primary.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closePopupAndRun(dialog, primaryAction);
            }
        });
        secondary.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closePopupAndRun(dialog, secondaryAction);
            }
        });
        dialog.setOnDismissListener(d -> popup = null);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(POPUP_DIM);
        }
        popup = dialog;
        dialog.show();
    }

    private void closePopupAndRun(AlertDialog dialog, Runnable action) {
        dialog.dismiss();
        if (action != null) {
            action.run();
        }
    }

    private int dpToPx(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
