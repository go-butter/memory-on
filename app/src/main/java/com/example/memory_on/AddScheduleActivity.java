package com.example.memory_on;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.imageview.ShapeableImageView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 일정 추가/수정 화면과 사람 선택 bottom sheet임. 저장하면 ScheduleRepository에 넣음. 사람 칸은 등록한 사람(person_id + "관계 이름") 또는 쓴 글(person_name)임.
// 비밀 메모는 이 폰의 이 화면에서만 보이고 worker thread에서만 풂. 못 푼 비밀 메모는 안내 글만 보이고 저장해도 DB의 값을 그대로 둠.
// DB는 background thread 하나에서만 씀. 제목, 장소, 메모, 이름을 로그에 찍지 않음.
public class AddScheduleActivity extends AppCompatActivity {

    private static final String EXTRA_YEAR = "extra_year";
    private static final String EXTRA_MONTH = "extra_month";
    private static final String EXTRA_DAY = "extra_day";

    private static final String EXTRA_DRAFT = "extra_draft";
    private static final String EXTRA_HOUR = "extra_hour";
    private static final String EXTRA_MINUTE = "extra_minute";
    private static final String EXTRA_TITLE = "extra_title";
    private static final String EXTRA_PLACE = "extra_place";
    private static final String EXTRA_PERSON_ID = "extra_person_id";
    private static final String EXTRA_PERSON_NAME = "extra_person_name";
    private static final String EXTRA_AI_MEMO = "extra_ai_memo";
    private static final String EXTRA_SCHEDULE_ID = "extra_schedule_id";

    private static final String KEY_YEAR = "year";
    private static final String KEY_MONTH = "month";
    private static final String KEY_DAY = "day";
    private static final String KEY_HOUR = "hour";
    private static final String KEY_MINUTE = "minute";
    private static final String KEY_PERSON_ID = "person_id";
    private static final String KEY_PERSON_NAME = "person_name";

    public static Intent newIntent(Context context, int year, int month, int day) {
        Intent intent = new Intent(context, AddScheduleActivity.class);
        intent.putExtra(EXTRA_YEAR, year);
        intent.putExtra(EXTRA_MONTH, month);
        intent.putExtra(EXTRA_DAY, day);
        return intent;
    }

    public static Intent newEditIntent(Context context, String scheduleId) {
        Intent intent = new Intent(context, AddScheduleActivity.class);
        intent.putExtra(EXTRA_SCHEDULE_ID, scheduleId);
        return intent;
    }

    public static Intent newIntent(Context context, ScheduleDraft draft, String aiMemo) {
        Intent intent = new Intent(context, AddScheduleActivity.class);
        intent.putExtra(EXTRA_DRAFT, true);
        if (draft.hasDate()) {
            intent.putExtra(EXTRA_YEAR, draft.getYear());
            intent.putExtra(EXTRA_MONTH, draft.getMonth());
            intent.putExtra(EXTRA_DAY, draft.getDay());
        }
        if (draft.getTimeState() == ScheduleDraft.TIME_OK) {
            intent.putExtra(EXTRA_HOUR, draft.getHour());
            intent.putExtra(EXTRA_MINUTE, draft.getMinute());
        }
        intent.putExtra(EXTRA_TITLE, draft.getTitle());
        intent.putExtra(EXTRA_PLACE, draft.getPlace());
        intent.putExtra(EXTRA_PERSON_ID, draft.getPersonId());
        intent.putExtra(EXTRA_PERSON_NAME, draft.getPersonName());
        intent.putExtra(EXTRA_AI_MEMO, aiMemo);
        return intent;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private int year;
    private int month;
    private int day;
    private int hour;
    private int minute;
    private String personId;
    private String personName;

    private EditText titleInput;
    private EditText placeInput;
    private EditText aiMemoInput;
    private EditText secretMemoInput;
    private TextView dateText;
    private TextView timeText;
    private EditText peopleInput;
    private View saveButton;
    private boolean settingPerson;
    private VoiceInputHelper voice;

    private String scheduleId;
    private ScheduleItem original;
    private String originalSecret = "";
    private boolean secretUnreadable = false;
    private View deleteButton;
    private boolean saving;

    private BottomSheetDialog peopleSheet;
    private AlertDialog discardDialog;
    private AlertDialog deleteDialog;
    private String pendingMemberId;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LargeTextMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_add_schedule);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right,
                    Math.max(systemBars.bottom, ime.bottom));
            return insets;
        });

        findViews();
        restoreOrInitState(savedInstanceState);
        setUpClicks();
        setUpVoice();
        showDate();
        showTime();
        showPerson();
        scheduleId = getIntent().getStringExtra(EXTRA_SCHEDULE_ID);
        if (isEditMode()) {
            ((TextView) findViewById(R.id.text_title)).setText(R.string.schedule_edit_title);
            deleteButton.setVisibility(View.VISIBLE);
            setInputsEnabled(false);
            loadSchedule(savedInstanceState == null);
        }
        peopleInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                onPeopleTextChanged(s.toString());
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_YEAR, year);
        outState.putInt(KEY_MONTH, month);
        outState.putInt(KEY_DAY, day);
        outState.putInt(KEY_HOUR, hour);
        outState.putInt(KEY_MINUTE, minute);
        outState.putString(KEY_PERSON_ID, personId);
        outState.putString(KEY_PERSON_NAME, personName);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (peopleSheet != null) {
            peopleSheet.dismiss();
        }
        if (discardDialog != null) {
            discardDialog.dismiss();
        }
        if (deleteDialog != null) {
            deleteDialog.dismiss();
        }
        voice.destroy();
        executor.shutdown();
    }

    private void findViews() {
        titleInput = findViewById(R.id.edit_title);
        placeInput = findViewById(R.id.edit_place);
        aiMemoInput = findViewById(R.id.edit_ai_memo);
        secretMemoInput = findViewById(R.id.edit_secret_memo);
        dateText = findViewById(R.id.text_date);
        timeText = findViewById(R.id.text_time);
        peopleInput = findViewById(R.id.edit_people);
        saveButton = findViewById(R.id.btn_save);
        deleteButton = findViewById(R.id.btn_delete);
    }

    private boolean isEditMode() {
        return scheduleId != null;
    }

    private void setInputsEnabled(boolean enabled) {
        titleInput.setEnabled(enabled);
        placeInput.setEnabled(enabled);
        aiMemoInput.setEnabled(enabled);
        secretMemoInput.setEnabled(enabled && !secretUnreadable);
        peopleInput.setEnabled(enabled);
        findViewById(R.id.row_date).setEnabled(enabled);
        findViewById(R.id.row_time).setEnabled(enabled);
        saveButton.setEnabled(enabled);
        deleteButton.setEnabled(enabled);
    }

    private void loadSchedule(boolean fillInput) {
        ScheduleRepository repository = ScheduleRepository.getInstance(this);
        String id = scheduleId;
        executor.execute(() -> {
            ScheduleItem item = repository.getById(id);
            String secret = null;
            boolean unreadable = false;
            if (item != null) {
                try {
                    secret = repository.revealSecret(item);
                } catch (KeystoreCrypto.CryptoException e) {
                    unreadable = true;
                }
            }
            String revealed = secret;
            boolean secretFailed = unreadable;
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    onScheduleLoaded(item, revealed, secretFailed, fillInput);
                }
            });
        });
    }

    private void onScheduleLoaded(ScheduleItem item, String secret, boolean unreadable, boolean fillInput) {
        if (item == null) {
            Toast.makeText(this, R.string.schedule_edit_load_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        original = item;
        secretUnreadable = unreadable;
        originalSecret = secret == null ? "" : secret;
        if (fillInput) {
            year = item.getYear();
            month = item.getMonth();
            day = item.getDay();
            hour = item.getStartHour();
            minute = item.getStartMinute();
            personId = item.getPersonId();
            personName = item.getPersonName();
            titleInput.setText(item.getTitle());
            placeInput.setText(item.getPlace());
            aiMemoInput.setText(item.getAiMemo());
            secretMemoInput.setText(unreadable ? getString(R.string.secret_unreadable) : originalSecret);
            showDate();
            showTime();
            showPerson();
        }
        setInputsEnabled(true);
    }

    private boolean hasEditChanges() {
        if (original == null) {
            return false;
        }
        return !titleInput.getText().toString().trim().equals(original.getTitle().trim())
                || !nullToEmpty(blankToNull(placeInput)).equals(nullToEmpty(original.getPlace()).trim())
                || !nullToEmpty(blankToNull(aiMemoInput)).equals(nullToEmpty(original.getAiMemo()).trim())
                || (!secretUnreadable && !nullToEmpty(blankToNull(secretMemoInput)).equals(originalSecret.trim()))
                || year != original.getYear() || month != original.getMonth() || day != original.getDay()
                || hour != original.getStartHour() || minute != original.getStartMinute()
                || !nullToEmpty(personName).equals(nullToEmpty(original.getPersonName()))
                || !nullToEmpty(personId).equals(nullToEmpty(original.getPersonId()));
    }

    private String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private void setUpClicks() {
        deleteButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onDeleteClicked();
            }
        });
        findViewById(R.id.btn_cancel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onCancelRequested();
            }
        });
        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onSaveClicked();
            }
        });
        findViewById(R.id.row_date).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDatePicker();
            }
        });
        findViewById(R.id.row_time).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showTimePicker();
            }
        });
        findViewById(R.id.btn_people_list).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPeopleSheet();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                onCancelRequested();
            }
        });
    }

    private void restoreOrInitState(Bundle saved) {
        if (saved != null) {
            year = saved.getInt(KEY_YEAR);
            month = saved.getInt(KEY_MONTH);
            day = saved.getInt(KEY_DAY);
            hour = saved.getInt(KEY_HOUR);
            minute = saved.getInt(KEY_MINUTE);
            personId = saved.getString(KEY_PERSON_ID);
            personName = saved.getString(KEY_PERSON_NAME);
            return;
        }
        Calendar today = Calendar.getInstance();
        Intent intent = getIntent();
        year = intent.getIntExtra(EXTRA_YEAR, today.get(Calendar.YEAR));
        month = intent.getIntExtra(EXTRA_MONTH, today.get(Calendar.MONTH) + 1);
        day = intent.getIntExtra(EXTRA_DAY, today.get(Calendar.DAY_OF_MONTH));
        if (intent.hasExtra(EXTRA_HOUR)) {
            hour = intent.getIntExtra(EXTRA_HOUR, 9);
            minute = intent.getIntExtra(EXTRA_MINUTE, 0);
        } else {
            setDefaultTime(today);
        }
        if (intent.getBooleanExtra(EXTRA_DRAFT, false)) {
            applyDraftExtras(intent);
        }
    }

    private void applyDraftExtras(Intent intent) {
        personId = intent.getStringExtra(EXTRA_PERSON_ID);
        personName = intent.getStringExtra(EXTRA_PERSON_NAME);
        String title = intent.getStringExtra(EXTRA_TITLE);
        if (title != null) {
            titleInput.setText(title);
        }
        String place = intent.getStringExtra(EXTRA_PLACE);
        if (place != null) {
            placeInput.setText(place);
        }
        String aiMemo = intent.getStringExtra(EXTRA_AI_MEMO);
        if (aiMemo != null) {
            aiMemoInput.setText(aiMemo);
        }
    }

    private void setDefaultTime(Calendar now) {
        boolean isToday = year == now.get(Calendar.YEAR)
                && month == now.get(Calendar.MONTH) + 1
                && day == now.get(Calendar.DAY_OF_MONTH);
        if (!isToday) {
            hour = 9;
            minute = 0;
            return;
        }
        int nextHour = now.get(Calendar.HOUR_OF_DAY) + 1;
        if (nextHour > 23) {
            hour = 23;
            minute = 59;
        } else {
            hour = nextHour;
            minute = 0;
        }
    }

    private void showDatePicker() {
        new DatePickerDialog(this, (view, pickedYear, pickedMonth, pickedDay) -> {
            year = pickedYear;
            month = pickedMonth + 1;
            day = pickedDay;
            showDate();
        }, year, month - 1, day).show();
    }

    private void showTimePicker() {
        new TimePickerDialog(this, (view, pickedHour, pickedMinute) -> {
            hour = pickedHour;
            minute = pickedMinute;
            showTime();
        }, hour, minute, false).show();
    }

    private void showDate() {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day);
        String[] weekdays = getResources().getStringArray(R.array.weekday_short);
        String weekday = weekdays[calendar.get(Calendar.DAY_OF_WEEK) - 1];
        dateText.setText(getString(R.string.add_schedule_date_format, year, month, day, weekday));
    }

    private void showTime() {
        int hour12 = hour % 12 == 0 ? 12 : hour % 12;
        String period = getString(hour < 12 ? R.string.calendar_period_am : R.string.calendar_period_pm);
        timeText.setText(getString(R.string.add_schedule_time_format, period, hour12, minute));
    }

    private void showPerson() {
        settingPerson = true;
        peopleInput.setText(personName == null ? "" : personName);
        settingPerson = false;
    }

    private void onPeopleTextChanged(String text) {
        if (settingPerson) {
            return;
        }
        String trimmed = text.trim();
        if (personId != null && !trimmed.equals(personName)) {
            personId = null;
        }
        personName = trimmed.isEmpty() ? null : trimmed;
    }

    private void showPeopleSheet() {
        pendingMemberId = personId;
        View content = getLayoutInflater().inflate(R.layout.dialog_select_people, null);
        List<FamilyDirectory.Entry> members = FamilyDirectory.getRegistered(this);
        List<ShapeableImageView> photos = new ArrayList<>();
        fillPeopleGrid(content.findViewById(R.id.grid_people), members, photos);
        limitSheetHeight(content);

        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(content);
        content.findViewById(R.id.btn_sheet_cancel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        content.findViewById(R.id.btn_sheet_done).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                applyPendingMember(members);
                dialog.dismiss();
            }
        });
        content.findViewById(R.id.btn_sheet_custom).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                focusPeopleInput();
            }
        });
        content.findViewById(R.id.btn_sheet_voice).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                voice.start();
            }
        });
        dialog.setOnDismissListener(d -> peopleSheet = null);
        setUpSheetWindow(dialog);
        refreshSelection(members, photos);
        peopleSheet = dialog;
        dialog.show();
    }

    private void limitSheetHeight(View content) {
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int maxHeight = Math.round(getResources().getDisplayMetrics().heightPixels * 0.55f);
        View box = content.findViewById(R.id.box_people);
        box.measure(View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        if (box.getMeasuredHeight() > maxHeight) {
            content.findViewById(R.id.scroll_people).getLayoutParams().height = maxHeight;
        }
    }

    private void focusPeopleInput() {
        peopleInput.requestFocus();
        peopleInput.setSelection(peopleInput.getText().length());
        peopleInput.postDelayed(() -> {
            if (!isFinishing() && !isDestroyed()) {
                WindowCompat.getInsetsController(getWindow(), peopleInput).show(WindowInsetsCompat.Type.ime());
            }
        }, 200);
    }

    private void setUpVoice() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.voice_overlay), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        voice = new VoiceInputHelper(this, R.string.add_schedule_voice_confirm, new VoiceInputHelper.Callback() {
            @Override
            public void onConfirm(String text) {
                peopleInput.setText(text);
                peopleInput.setSelection(peopleInput.getText().length());
            }

            @Override
            public boolean canConfirm(String text) {
                return !text.trim().isEmpty();
            }

            @Override
            public void onProblem(int messageResId) {
                focusPeopleInput();
            }
        });
    }

    private void fillPeopleGrid(GridLayout grid, List<FamilyDirectory.Entry> members,
                                List<ShapeableImageView> photos) {
        for (int i = 0; i < members.size(); i++) {
            final FamilyDirectory.Entry member = members.get(i);
            View cell = getLayoutInflater().inflate(R.layout.item_family_member, grid, false);
            ShapeableImageView photo = cell.findViewById(R.id.img_photo);
            FamilyDirectory.bindPhoto(this, member, photo);
            ((TextView) cell.findViewById(R.id.text_name)).setText(member.getLabel());
            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pendingMemberId = member.getId();
                    refreshSelection(members, photos);
                }
            });
            photos.add(photo);
            grid.addView(cell, gridParams(i));
        }
    }

    private GridLayout.LayoutParams gridParams(int index) {
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = dpToPx(86);
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        int right = index % 3 < 2 ? dpToPx(28.5f) : 0;
        params.setMargins(0, 0, right, dpToPx(9.5f));
        return params;
    }

    private void refreshSelection(List<FamilyDirectory.Entry> members, List<ShapeableImageView> photos) {
        for (int i = 0; i < photos.size(); i++) {
            boolean selected = members.get(i).getId().equals(pendingMemberId);
            photos.get(i).setStrokeColorResource(
                    selected ? R.color.dark_mint : android.R.color.transparent);
        }
    }

    private void applyPendingMember(List<FamilyDirectory.Entry> members) {
        for (FamilyDirectory.Entry member : members) {
            if (member.getId().equals(pendingMemberId)) {
                personId = member.getId();
                personName = member.getDisplayName();
                showPerson();
                return;
            }
        }
    }

    private void setUpSheetWindow(BottomSheetDialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setDimAmount(0.2f);
        }
        View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            sheet.setBackgroundColor(Color.TRANSPARENT);
        }
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private int dpToPx(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void onSaveClicked() {
        String title = titleInput.getText().toString().trim();
        if (title.isEmpty()) {
            Toast.makeText(this, R.string.add_schedule_title_required, Toast.LENGTH_SHORT).show();
            titleInput.requestFocus();
            return;
        }
        if (saving || (isEditMode() && original == null)) {
            return;
        }
        saving = true;
        saveButton.setEnabled(false);
        ScheduleItem item = new ScheduleItem(isEditMode() ? scheduleId : ScheduleRepository.newId(),
                year, month, day, hour, minute, title, blankToNull(placeInput), personName,
                blankToNull(aiMemoInput), blankToNull(secretMemoInput), personId, 0L, 0L);
        ScheduleRepository repository = ScheduleRepository.getInstance(this);
        boolean editing = isEditMode();
        boolean keepSecret = secretUnreadable;
        executor.execute(() -> {
            boolean saved = editing ? repository.update(item, keepSecret) : repository.insert(item);
            runOnUiThread(() -> onSaveFinished(saved));
        });
    }

    private void onDeleteClicked() {
        if (saving || original == null) {
            return;
        }
        deleteDialog = new AlertDialog.Builder(this)
                .setMessage(R.string.schedule_edit_delete_msg)
                .setPositiveButton(R.string.schedule_edit_delete_yes, (d, which) -> deleteSchedule())
                .setNegativeButton(R.string.btn_dialog_cancel, null)
                .setOnDismissListener(d -> deleteDialog = null)
                .show();
    }

    private void deleteSchedule() {
        if (saving) {
            return;
        }
        saving = true;
        setInputsEnabled(false);
        ScheduleRepository repository = ScheduleRepository.getInstance(this);
        String id = scheduleId;
        executor.execute(() -> {
            boolean deleted = repository.delete(id);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (deleted) {
                    finish();
                    return;
                }
                saving = false;
                setInputsEnabled(true);
                Toast.makeText(this, R.string.schedule_edit_delete_failed, Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void onSaveFinished(boolean saved) {
        if (saved) {
            finish();
            return;
        }
        saving = false;
        saveButton.setEnabled(true);
        Toast.makeText(this, R.string.add_schedule_save_failed, Toast.LENGTH_SHORT).show();
    }

    private String blankToNull(EditText input) {
        String text = input.getText().toString().trim();
        return text.isEmpty() ? null : text;
    }

    private void onCancelRequested() {
        if (saving) {
            return;
        }
        boolean changed = isEditMode() ? hasEditChanges() : hasTypedContent();
        if (!changed) {
            finish();
            return;
        }
        discardDialog = new AlertDialog.Builder(this)
                .setMessage(R.string.add_schedule_discard_message)
                .setPositiveButton(R.string.add_schedule_discard_yes, (d, which) -> finish())
                .setNegativeButton(R.string.add_schedule_discard_no, null)
                .setOnDismissListener(d -> discardDialog = null)
                .show();
    }

    private boolean hasTypedContent() {
        return blankToNull(titleInput) != null
                || blankToNull(placeInput) != null
                || blankToNull(aiMemoInput) != null
                || blankToNull(secretMemoInput) != null
                || personName != null;
    }
}
