package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 보호자가 본 한 사람의 메모 화면임. 어르신 폰의 memo_detail 화면(activity_memo_detail)을 쓰되 사진과 "전체 보기"는 숨기고 메모를 날짜별로 모두 보임.
// 사람은 이름/호칭 고치기와 지우기만 요청함 (얼굴 사진이 필요한 추가는 보호자에게 없음). 어르신 폰이 앱을 열 때 반영됨.
public class GuardianPersonActivity extends AppCompatActivity {

    private static final String EXTRA_PERSON_ID = "person_id";

    public static Intent newIntent(Context context, String linkId, String personId) {
        Intent intent = new Intent(context, GuardianPersonActivity.class);
        intent.putExtra(GuardianElderActivity.EXTRA_LINK_ID, linkId);
        intent.putExtra(EXTRA_PERSON_ID, personId);
        return intent;
    }

    private String linkId;
    private String personId;
    private LinearLayout memoList;
    private TextView nameText;
    private View noteCard;
    private GuardianCopy lastCopy;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        linkId = getIntent().getStringExtra(GuardianElderActivity.EXTRA_LINK_ID);
        personId = getIntent().getStringExtra(EXTRA_PERSON_ID);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_memo_detail);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
        memoList = findViewById(R.id.list_memos);
        nameText = findViewById(R.id.text_name);
        noteCard = findViewById(R.id.card_person_note);
        findViewById(R.id.img_photo).setVisibility(View.GONE);
        findViewById(R.id.btn_view_all).setVisibility(View.GONE);
        noteCard.setVisibility(View.GONE);
        TextView editButton = findViewById(R.id.btn_edit_person);
        editButton.setVisibility(View.VISIBLE);
        editButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showEditDialog();
            }
        });
        TextView deleteButton = findViewById(R.id.btn_delete_person);
        deleteButton.setText(R.string.guardian_person_delete_button);
        deleteButton.setVisibility(View.VISIBLE);
        deleteButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmDelete();
            }
        });
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.btn_add_memo).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(GuardianMemoEditActivity.newIntent(GuardianPersonActivity.this, linkId, personId, null));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        setActionsEnabled(false);
        GuardianCopy.load(this, linkId, new GuardianCopy.Callback() {
            @Override
            public void onLoaded(GuardianCopy copy) {
                if (!isFinishing() && !isDestroyed()) {
                    show(copy);
                    setActionsEnabled(true);
                }
            }

            @Override
            public void onError(String message) {
                if (!isFinishing() && !isDestroyed()) {
                    AppSnackbar.show(findViewById(android.R.id.content), message,
                            R.string.guardian_retry, GuardianPersonActivity.this::load);
                }
            }
        });
    }

    private void setActionsEnabled(boolean enabled) {
        findViewById(R.id.btn_edit_person).setEnabled(enabled);
        findViewById(R.id.btn_delete_person).setEnabled(enabled);
        findViewById(R.id.btn_add_memo).setEnabled(enabled);
    }

    private void show(GuardianCopy copy) {
        GuardianCopy.Person person = copy.findPerson(personId);
        if (person == null) {
            finish();
            return;
        }
        lastCopy = copy;
        nameText.setText(person.getDisplayName());
        if (person.aiNote != null && !person.aiNote.trim().isEmpty()) {
            noteCard.setVisibility(View.VISIBLE);
            noteCard.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    new AlertDialog.Builder(GuardianPersonActivity.this)
                        .setTitle(R.string.person_note_title)
                        .setMessage(person.aiNote)
                        .setPositiveButton(R.string.btn_ok, null)
                        .show();
                }
            });
        } else {
            noteCard.setVisibility(View.GONE);
        }

        memoList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        boolean first = true;
        for (List<GuardianCopy.Memo> sameDay : groupByDate(copy.memosOf(personId)).values()) {
            TextView dateLine = (TextView) inflater.inflate(R.layout.item_memo_date, memoList, false);
            dateLine.setText(formatDate(sameDay.get(0)));
            dateLine.getLayoutParams().height = LinearLayout.LayoutParams.WRAP_CONTENT;
            if (first) {
                ((LinearLayout.LayoutParams) dateLine.getLayoutParams()).topMargin = dpToPx(1);
            }
            memoList.addView(dateLine);
            for (final GuardianCopy.Memo memo : sameDay) {
                View pill = inflater.inflate(R.layout.item_memo_entry, memoList, false);
                ((TextView) pill.findViewById(R.id.text_content)).setText(memo.content);
                View.OnClickListener openEdit = new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(
                            GuardianMemoEditActivity.newIntent(GuardianPersonActivity.this, linkId, personId, memo.id));
                    }
                };
                pill.setOnClickListener(openEdit);
                pill.findViewById(R.id.btn_edit).setOnClickListener(openEdit);
                memoList.addView(pill);
            }
            first = false;
        }
    }

    private void showEditDialog() {
        GuardianCopy.Person person = lastCopy == null ? null : lastCopy.findPerson(personId);
        if (person == null || busy) {
            return;
        }
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = dpToPx(20);
        form.setPadding(pad, dpToPx(8), pad, 0);
        EditText relationInput = new EditText(this);
        relationInput.setHint(R.string.guardian_person_relation_hint);
        relationInput.setInputType(InputType.TYPE_CLASS_TEXT);
        relationInput.setText(person.relation);
        EditText nameInput = new EditText(this);
        nameInput.setHint(R.string.guardian_person_name_hint);
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT);
        nameInput.setText(person.name);
        form.addView(relationInput);
        form.addView(nameInput);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.guardian_person_edit_title)
                .setMessage(R.string.guardian_person_edit_note)
                .setView(form)
                .setPositiveButton(R.string.guardian_person_edit_save, null)
                .setNegativeButton(R.string.btn_dialog_cancel, null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String relation = PersonRules.buildHonorific("", relationInput.getText().toString());
                String name = nameInput.getText().toString().trim();
                if (relation.isEmpty() || name.isEmpty()) {
                    AppSnackbar.show(findViewById(android.R.id.content), getString(
                            name.isEmpty() ? R.string.register_need_name : R.string.register_need_relation),
                            R.string.btn_ok);
                    return;
                }
                List<String> others = new ArrayList<>();
                for (GuardianCopy.Person other : lastCopy.people) {
                    if (!other.id.equals(personId)) {
                        others.add(other.relation);
                    }
                }
                if (PersonRules.isHonorificTaken(relation, others)) {
                    AppSnackbar.show(findViewById(android.R.id.content),
                            getString(R.string.guardian_error_honorific_taken), R.string.btn_ok);
                    return;
                }
                dialog.dismiss();
                send(SyncPayload.changeJson("person", "edit",
                        SyncPayload.personEditJson(personId, name, relation)), R.string.guardian_saved, false);
            }
        });
    }

    private void confirmDelete() {
        GuardianCopy.Person person = lastCopy == null ? null : lastCopy.findPerson(personId);
        if (person == null || busy) {
            return;
        }
        new AlertDialog.Builder(this)
                .setMessage(getString(R.string.guardian_person_delete_confirm, person.getDisplayName()))
                .setPositiveButton(R.string.register_btn_delete, (d, w) -> send(SyncPayload.changeJson(
                        "person", "delete", SyncPayload.idJson(personId)), R.string.guardian_deleted, true))
                .setNegativeButton(R.string.btn_dialog_cancel, null)
                .show();
    }

    private void send(String changeJson, int doneMessage, boolean finishAfter) {
        busy = true;
        GuardianCopy.sendChange(this, linkId, changeJson, new RelayApi.Callback() {
            @Override
            public void onSuccess(JSONObject result) {
                busy = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Toast.makeText(GuardianPersonActivity.this, doneMessage, Toast.LENGTH_LONG).show();
                if (finishAfter) {
                    finish();
                } else {
                    onResume();
                }
            }

            @Override
            public void onError(String errorCode, String message) {
                busy = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                AppSnackbar.show(findViewById(android.R.id.content), message, R.string.btn_ok);
            }
        });
    }

    private Map<Integer, List<GuardianCopy.Memo>> groupByDate(List<GuardianCopy.Memo> memos) {
        Map<Integer, List<GuardianCopy.Memo>> groups = new LinkedHashMap<>();
        for (GuardianCopy.Memo memo : memos) {
            int key = GuardianCopy.dateKey(memo.year, memo.month, memo.day);
            List<GuardianCopy.Memo> group = groups.get(key);
            if (group == null) {
                group = new ArrayList<>();
                groups.put(key, group);
            }
            group.add(memo);
        }
        return groups;
    }

    private String formatDate(GuardianCopy.Memo memo) {
        return GuardianMemoEditActivity.formatDate(this, memo.year, memo.month, memo.day);
    }

    private int dpToPx(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
