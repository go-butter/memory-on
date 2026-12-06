package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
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

// 보호자가 메모를 쓰거나 고치거나 지우는 화면임. 어르신 폰의 메모 화면(activity_memo_write)을 쓰되 비밀 메모 칸, 마이크, "캘린더에 추가"는 숨김: 비밀 메모는 어르신 폰에만 있음.
// 서버에 바로 요청을 보내고 (인터넷이 없으면 안내만 하고 쌓아 두지 않음) 어르신 폰이 앱을 열 때 받아서 반영함.
// 메모 글과 이름을 로그에 찍지 않음: Log 호출이 없음.
public class GuardianMemoEditActivity extends AppCompatActivity {

    private static final String EXTRA_PERSON_ID = "person_id";
    private static final String EXTRA_MEMO_ID = "memo_id";

    public static Intent newIntent(Context context, String linkId, String personId, String memoId) {
        Intent intent = new Intent(context, GuardianMemoEditActivity.class);
        intent.putExtra(GuardianElderActivity.EXTRA_LINK_ID, linkId);
        intent.putExtra(EXTRA_PERSON_ID, personId);
        intent.putExtra(EXTRA_MEMO_ID, memoId);
        return intent;
    }

    private String linkId;
    private String personId;
    private String memoId;
    private EditText contentInput;
    private TextView saveButton;
    private View deleteButton;
    private boolean loaded;
    private boolean busy;
    private String originalContent = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        linkId = getIntent().getStringExtra(GuardianElderActivity.EXTRA_LINK_ID);
        personId = getIntent().getStringExtra(EXTRA_PERSON_ID);
        memoId = getIntent().getStringExtra(EXTRA_MEMO_ID);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_memo_write);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        findViewById(R.id.edit_secret).setVisibility(View.GONE);
        findViewById(R.id.divider_secret).setVisibility(View.GONE);
        findViewById(R.id.row_secret_label).setVisibility(View.GONE);
        findViewById(R.id.btn_mic).setVisibility(View.GONE);
        findViewById(R.id.text_mic_label).setVisibility(View.GONE);
        findViewById(R.id.row_add_cal).setVisibility(View.GONE);
        ((ImageView) findViewById(R.id.img_photo)).setImageResource(R.drawable.ic_person_default);

        contentInput = findViewById(R.id.edit_content);
        saveButton = findViewById(R.id.btn_save);
        deleteButton = findViewById(R.id.btn_delete);
        boolean editing = memoId != null;
        ((TextView) findViewById(R.id.text_title)).setText(editing ? R.string.memo_edit_title : R.string.memo_write_title);
        saveButton.setText(editing ? R.string.memo_edit_done : R.string.memo_write_save);
        deleteButton.setVisibility(editing ? View.VISIBLE : View.GONE);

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

        Calendar today = Calendar.getInstance();
        ((TextView) findViewById(R.id.text_date)).setText(formatDate(this, today.get(Calendar.YEAR),
                today.get(Calendar.MONTH) + 1, today.get(Calendar.DAY_OF_MONTH)));
        load();
    }

    private void load() {
        GuardianCopy.load(this, linkId, new GuardianCopy.Callback() {
            @Override
            public void onLoaded(GuardianCopy copy) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                GuardianCopy.Person person = copy.findPerson(personId);
                GuardianCopy.Memo memo = memoId == null ? null : copy.findMemo(memoId);
                if (person == null || (memoId != null && memo == null)) {
                    finish();
                    return;
                }
                ((TextView) findViewById(R.id.text_name)).setText(person.getDisplayName());
                if (memo != null) {
                    originalContent = memo.content == null ? "" : memo.content;
                    contentInput.setText(memo.content);
                    ((TextView) findViewById(R.id.text_date)).setText(
                            formatDate(GuardianMemoEditActivity.this, memo.year, memo.month, memo.day));
                }
                loaded = true;
                setActionsEnabled(true);
            }

            @Override
            public void onError(String message) {
                if (!isFinishing() && !isDestroyed()) {
                    AppSnackbar.show(findViewById(android.R.id.content), message,
                            R.string.guardian_retry, GuardianMemoEditActivity.this::load);
                }
            }
        });
    }

    private void setActionsEnabled(boolean enabled) {
        contentInput.setEnabled(enabled);
        saveButton.setEnabled(enabled);
        deleteButton.setEnabled(enabled);
    }

    private void onExitRequested() {
        if (busy) {
            return;
        }
        if (!loaded || contentInput.getText().toString().trim().equals(originalContent.trim())) {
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

    private void save() {
        if (busy || !loaded) {
            return;
        }
        String content = contentInput.getText().toString().trim();
        if (content.isEmpty()) {
            AppSnackbar.show(findViewById(android.R.id.content),
                    getString(R.string.guardian_memo_empty), R.string.btn_ok);
            return;
        }
        String json;
        if (memoId == null) {
            Calendar today = Calendar.getInstance();
            json = SyncPayload.changeJson("memo", "add", SyncPayload.memoJson(MemoRepository.newId(),
                    personId, today.get(Calendar.YEAR), today.get(Calendar.MONTH) + 1,
                    today.get(Calendar.DAY_OF_MONTH), content));
        } else {
            json = SyncPayload.changeJson("memo", "edit", SyncPayload.memoEditJson(memoId, content));
        }
        send(json, R.string.guardian_saved);
    }

    private void confirmDelete() {
        if (busy || !loaded) {
            return;
        }
        new AlertDialog.Builder(this)
                .setMessage(R.string.guardian_delete_memo_confirm)
                .setPositiveButton(R.string.memo_popup_delete, (d, which) -> send(
                        SyncPayload.changeJson("memo", "delete", SyncPayload.idJson(memoId)),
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
                Toast.makeText(GuardianMemoEditActivity.this, doneMessage, Toast.LENGTH_LONG).show();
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

    static String formatDate(Context context, int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day);
        String[] weekdays = context.getResources().getStringArray(R.array.weekday_short);
        return context.getString(R.string.memo_date_format, year, month, day,
                weekdays[calendar.get(Calendar.DAY_OF_WEEK) - 1]);
    }
}
