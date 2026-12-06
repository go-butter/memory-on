package com.example.memory_on;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.List;

// 보호자가 일정을 더하거나 고치거나 지우는 화면임. 제목, 장소, 날짜, 시간, 사람(어르신 폰에 등록된 사람 또는 글), AI 메모만 있고 비밀 메모 칸은 없음.
// 서버에 바로 요청을 보내고 쌓아 두지 않음. 제목과 이름을 로그에 찍지 않음: Log 호출이 없음.
public class GuardianScheduleEditActivity extends AppCompatActivity {

    private static final String EXTRA_SCHEDULE_ID = "schedule_id";
    private static final String EXTRA_YEAR = "year";
    private static final String EXTRA_MONTH = "month";
    private static final String EXTRA_DAY = "day";

    public static Intent newIntent(Context context, String linkId, String scheduleId) {
        Intent intent = new Intent(context, GuardianScheduleEditActivity.class);
        intent.putExtra(GuardianElderActivity.EXTRA_LINK_ID, linkId);
        intent.putExtra(EXTRA_SCHEDULE_ID, scheduleId);
        return intent;
    }

    public static Intent newIntentForDate(Context context, String linkId, int year, int month, int day) {
        Intent intent = newIntent(context, linkId, null);
        intent.putExtra(EXTRA_YEAR, year);
        intent.putExtra(EXTRA_MONTH, month);
        intent.putExtra(EXTRA_DAY, day);
        return intent;
    }

    private String linkId;
    private String scheduleId;
    private GuardianCopy copy;
    private boolean busy;

    private EditText titleInput;
    private EditText placeInput;
    private EditText personInput;
    private EditText aiMemoInput;
    private TextView dateText;
    private TextView timeText;
    private TextView personText;
    private TextView saveButton;
    private TextView deleteButton;

    private int year;
    private int month;
    private int day;
    private int hour = 9;
    private int minute = 0;
    private String personId;
    private boolean freeText;
    private String loadedSignature;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        linkId = getIntent().getStringExtra(GuardianElderActivity.EXTRA_LINK_ID);
        scheduleId = getIntent().getStringExtra(EXTRA_SCHEDULE_ID);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_guardian_schedule_edit);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        titleInput = findViewById(R.id.edit_title);
        placeInput = findViewById(R.id.edit_place);
        personInput = findViewById(R.id.edit_person);
        aiMemoInput = findViewById(R.id.edit_ai_memo);
        dateText = findViewById(R.id.text_date);
        timeText = findViewById(R.id.text_time);
        personText = findViewById(R.id.text_person);
        saveButton = findViewById(R.id.btn_save);
        deleteButton = findViewById(R.id.btn_delete);

        boolean editing = scheduleId != null;
        ((TextView) findViewById(R.id.text_title)).setText(editing
                ? R.string.guardian_schedule_edit_title : R.string.guardian_schedule_new_title);
        deleteButton.setVisibility(editing ? View.VISIBLE : View.GONE);

        Calendar today = Calendar.getInstance();
        year = today.get(Calendar.YEAR);
        month = today.get(Calendar.MONTH) + 1;
        day = today.get(Calendar.DAY_OF_MONTH);
        if (getIntent().hasExtra(EXTRA_YEAR)) {
            year = getIntent().getIntExtra(EXTRA_YEAR, year);
            month = getIntent().getIntExtra(EXTRA_MONTH, month);
            day = getIntent().getIntExtra(EXTRA_DAY, day);
        }
        showDateTime();
        personText.setText(R.string.guardian_schedule_person_pick);

        setActionsEnabled(false);
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onExitRequested();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                onExitRequested();
            }
        });
        dateText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new DatePickerDialog(GuardianScheduleEditActivity.this, (picker, y, m, d) -> {
                year = y;
                month = m + 1;
                day = d;
                showDateTime();
            }, year, month - 1, day).show();
            }
        });
        timeText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new TimePickerDialog(GuardianScheduleEditActivity.this, (picker, h, min) -> {
                hour = h;
                minute = min;
                showDateTime();
            }, hour, minute, true).show();
            }
        });
        personText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPerson();
            }
        });
        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        deleteButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmDelete();
            }
        });
        loadCopy();
    }

    private void loadCopy() {
        GuardianCopy.load(this, linkId, new GuardianCopy.Callback() {
            @Override
            public void onLoaded(GuardianCopy loadedCopy) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                copy = loadedCopy;
                if (scheduleId != null) {
                    GuardianCopy.Schedule schedule = copy.findSchedule(scheduleId);
                    if (schedule == null) {
                        finish();
                        return;
                    }
                    fill(schedule);
                }
                loadedSignature = signature();
                setActionsEnabled(true);
            }

            @Override
            public void onError(String message) {
                if (!isFinishing() && !isDestroyed()) {
                    AppSnackbar.show(findViewById(android.R.id.content), message,
                            R.string.guardian_retry, GuardianScheduleEditActivity.this::loadCopy);
                }
            }
        });
    }

    private void setActionsEnabled(boolean enabled) {
        titleInput.setEnabled(enabled);
        placeInput.setEnabled(enabled);
        personInput.setEnabled(enabled);
        aiMemoInput.setEnabled(enabled);
        dateText.setEnabled(enabled);
        timeText.setEnabled(enabled);
        personText.setEnabled(enabled);
        saveButton.setEnabled(enabled);
        deleteButton.setEnabled(enabled);
    }

    private String signature() {
        return titleInput.getText().toString().trim() + "|" + placeInput.getText().toString().trim()
                + "|" + aiMemoInput.getText().toString().trim() + "|" + year + "-" + month + "-" + day
                + "|" + hour + ":" + minute + "|" + personId + "|" + freeText
                + "|" + personInput.getText().toString().trim();
    }

    private void onExitRequested() {
        if (busy) {
            return;
        }
        if (loadedSignature == null || signature().equals(loadedSignature)) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.memo_popup_exit_title)
                .setMessage(R.string.memo_popup_exit_msg)
                .setPositiveButton(R.string.memo_popup_exit, (d, which) -> finish())
                .setNegativeButton(R.string.memo_popup_keep, null)
                .show();
    }

    private void fill(GuardianCopy.Schedule schedule) {
        titleInput.setText(schedule.title);
        placeInput.setText(schedule.place);
        aiMemoInput.setText(schedule.aiMemo);
        year = schedule.year;
        month = schedule.month;
        day = schedule.day;
        hour = schedule.hour;
        minute = schedule.minute;
        showDateTime();
        GuardianCopy.Person person = copy.findPerson(schedule.personId);
        if (person != null) {
            personId = person.id;
            personText.setText(person.getDisplayName());
        } else if (schedule.personName != null && !schedule.personName.isEmpty()) {
            setFreeText(schedule.personName);
        }
    }

    private void showDateTime() {
        dateText.setText(getString(R.string.guardian_schedule_date_time, year, month, day));
        timeText.setText(getString(R.string.guardian_schedule_clock, hour, minute));
    }

    private void setFreeText(String text) {
        freeText = true;
        personId = null;
        personText.setText(R.string.guardian_schedule_person_free);
        personInput.setVisibility(View.VISIBLE);
        personInput.setText(text);
    }

    private void pickPerson() {
        if (copy == null) {
            return;
        }
        List<GuardianCopy.Person> people = copy.people;
        String[] names = new String[people.size() + 1];
        for (int i = 0; i < people.size(); i++) {
            names[i] = people.get(i).getDisplayName();
        }
        names[people.size()] = getString(R.string.guardian_schedule_person_free);
        new AlertDialog.Builder(this)
                .setItems(names, (dialog, which) -> {
                    if (which == people.size()) {
                        setFreeText("");
                        return;
                    }
                    freeText = false;
                    personId = people.get(which).id;
                    personText.setText(names[which]);
                    personInput.setVisibility(View.GONE);
                })
                .show();
    }

    private void save() {
        if (busy || copy == null) {
            return;
        }
        String title = titleInput.getText().toString().trim();
        if (title.isEmpty()) {
            AppSnackbar.show(findViewById(android.R.id.content),
                    getString(R.string.add_schedule_title_required), R.string.btn_ok);
            return;
        }
        String personName = null;
        String chosenPersonId = null;
        if (personId != null) {
            GuardianCopy.Person person = copy.findPerson(personId);
            if (person != null) {
                chosenPersonId = person.id;
                personName = person.getDisplayName();
            }
        } else if (freeText) {
            personName = personInput.getText().toString().trim();
        }
        ScheduleItem item = new ScheduleItem(scheduleId != null ? scheduleId : ScheduleRepository.newId(),
                year, month, day, hour, minute, title, placeInput.getText().toString().trim(),
                personName, aiMemoInput.getText().toString().trim(), null, chosenPersonId, 0L, 0L);
        send(SyncPayload.changeJson("schedule", scheduleId == null ? "add" : "edit",
                SyncPayload.scheduleJson(item)), R.string.guardian_saved);
    }

    private void confirmDelete() {
        if (busy || copy == null) {
            return;
        }
        new AlertDialog.Builder(this)
                .setMessage(R.string.guardian_delete_schedule_confirm)
                .setPositiveButton(R.string.memo_popup_delete, (d, which) -> send(
                        SyncPayload.changeJson("schedule", "delete", SyncPayload.idJson(scheduleId)),
                        R.string.guardian_deleted))
                .setNegativeButton(R.string.btn_dialog_cancel, null)
                .show();
    }

    private void send(String changeJson, int doneMessage) {
        busy = true;
        setActionsEnabled(false);
        GuardianCopy.sendChange(this, linkId, changeJson, new RelayApi.Callback() {
            @Override
            public void onSuccess(JSONObject result) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Toast.makeText(GuardianScheduleEditActivity.this, doneMessage, Toast.LENGTH_LONG).show();
                finish();
            }

            @Override
            public void onError(String errorCode, String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                busy = false;
                setActionsEnabled(true);
                AppSnackbar.show(findViewById(android.R.id.content), message, R.string.btn_ok);
            }
        });
    }
}
