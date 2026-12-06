package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 한 사람의 지난 메모를 날짜별로 보여 주는 화면임. 보통 모드는 최신 메모 3개, 전체 보기 모드는 전부이고 Intent extra로 구분함.
// 메모를 누르면 수정 화면으로 가고 목록에는 AI 메모만 보임 (비밀 메모만 있으면 안내 글). DB는 background thread 하나에서만 읽음.
// 메모 내용과 이름을 로그에 찍지 않음.
public class MemoDetailActivity extends AppCompatActivity {

    private static final String EXTRA_PERSON_ID = "extra_person_id";
    private static final String EXTRA_SHOW_ALL = "extra_show_all";
    private static final int MAX_MEMOS = 3;

    public static Intent newIntent(Context context, String personId) {
        return newIntent(context, personId, false);
    }

    public static Intent newIntent(Context context, String personId, boolean showAll) {
        Intent intent = new Intent(context, MemoDetailActivity.class);
        intent.putExtra(EXTRA_PERSON_ID, personId);
        intent.putExtra(EXTRA_SHOW_ALL, showAll);
        return intent;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int requestId = 0;

    private FamilyDirectory.Entry person;
    private boolean showAll;
    private LinearLayout memoList;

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
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_memo_detail);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        memoList = findViewById(R.id.list_memos);
        FamilyDirectory.bindPhoto(this, person, (ImageView) findViewById(R.id.img_photo));
        ((TextView) findViewById(R.id.text_name)).setText(person.getDisplayName());
        showAll = getIntent().getBooleanExtra(EXTRA_SHOW_ALL, false);
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.btn_add_memo).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(MemoWriteActivity.newIntent(MemoDetailActivity.this, person.getId()));
            }
        });
        if (showAll) {
            showAllMode();
        } else {
            findViewById(R.id.btn_view_all).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(newIntent(MemoDetailActivity.this, person.getId(), true));
                }
            });
            findViewById(R.id.card_person_note).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(PersonNoteActivity.newIntent(MemoDetailActivity.this, person.getId()));
                }
            });
            View delete = findViewById(R.id.btn_delete_person);
            delete.setVisibility(View.VISIBLE);
            delete.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmDeletePerson();
                }
            });
        }
    }

    private void showAllMode() {
        findViewById(R.id.btn_view_all).setVisibility(View.GONE);
        findViewById(R.id.card_person_note).setVisibility(View.GONE);
        View pastRow = findViewById(R.id.row_past);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) pastRow.getLayoutParams();
        params.topMargin = dpToPx(47);
        pastRow.setLayoutParams(params);
    }

    private void confirmDeletePerson() {
        new AlertDialog.Builder(this)
                .setMessage(getString(R.string.register_delete_msg, person.getDisplayName()))
                .setPositiveButton(R.string.register_btn_delete, (dialog, which) -> deletePerson())
                .setNegativeButton(R.string.register_delete_cancel, null)
                .show();
    }

    private void deletePerson() {
        Context appContext = getApplicationContext();
        String personId = person.getId();
        executor.execute(() -> {
            boolean ok = PeopleRepository.getInstance(appContext)
                    .deletePerson(personId, MemoRepository.getInstance(appContext));
            if (ok) {
                new SummaryCache(appContext).delete(personId);
                SyncManager.requestSync(appContext);
            }
            mainHandler.post(() -> {
                if (ok) {
                    FamilyDirectory.invalidate();
                    finish();
                } else if (!isFinishing() && !isDestroyed()) {
                    Toast.makeText(this, R.string.register_delete_failed, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (person != null) {
            loadMemos();
            SyncManager.addListener(onSynced);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        SyncManager.removeListener(onSynced);
    }

    private final Runnable onSynced = () -> {
        if (!isFinishing() && !isDestroyed()) {
            loadMemos();
        }
    };

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }

    private void loadMemos() {
        int request = ++requestId;
        MemoRepository repository = MemoRepository.getInstance(this);
        String personId = person.getId();
        executor.execute(() -> {
            List<MemoItem> memos = repository.getForPerson(personId);
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed() || request != requestId) {
                    return;
                }
                showMemos(memos);
            });
        });
    }

    private void showMemos(List<MemoItem> memos) {
        memoList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        List<MemoItem> shown = memos;
        if (!showAll) {
            findViewById(R.id.btn_view_all).setVisibility(
                    memos.size() > MAX_MEMOS ? View.VISIBLE : View.GONE);
        }
        if (!showAll && memos.size() > MAX_MEMOS) {
            shown = memos.subList(0, MAX_MEMOS);
        }
        boolean first = true;
        for (List<MemoItem> sameDay : groupByDate(shown).values()) {
            addDateLine(inflater, sameDay.get(0), first);
            for (MemoItem memo : sameDay) {
                addPill(inflater, memo);
            }
            first = false;
        }
    }

    private Map<Integer, List<MemoItem>> groupByDate(List<MemoItem> memos) {
        Map<Integer, List<MemoItem>> groups = new LinkedHashMap<>();
        for (MemoItem memo : memos) {
            int key = memo.getYear() * 10000 + memo.getMonth() * 100 + memo.getDay();
            List<MemoItem> group = groups.get(key);
            if (group == null) {
                group = new ArrayList<>();
                groups.put(key, group);
            }
            group.add(memo);
        }
        return groups;
    }

    private void addDateLine(LayoutInflater inflater, MemoItem memo, boolean first) {
        TextView dateLine = (TextView) inflater.inflate(R.layout.item_memo_date, memoList, false);
        dateLine.setText(formatDate(memo));
        if (first) {
            ((LinearLayout.LayoutParams) dateLine.getLayoutParams()).topMargin = dpToPx(1);
        }
        memoList.addView(dateLine);
    }

    private void addPill(LayoutInflater inflater, MemoItem memo) {
        View pill = inflater.inflate(R.layout.item_memo_entry, memoList, false);
        ((TextView) pill.findViewById(R.id.text_content)).setText(
                memo.isSecretOnly() ? getString(R.string.memo_secret_only) : memo.getContent());
        View.OnClickListener openEdit = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(
                    MemoWriteActivity.newEditIntent(MemoDetailActivity.this, person.getId(), memo.getId()));
            }
        };
        pill.setOnClickListener(openEdit);
        pill.findViewById(R.id.btn_edit).setOnClickListener(openEdit);
        memoList.addView(pill);
    }

    private String formatDate(MemoItem memo) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(memo.getYear(), memo.getMonth() - 1, memo.getDay());
        String[] weekdays = getResources().getStringArray(R.array.weekday_short);
        String weekday = weekdays[calendar.get(Calendar.DAY_OF_WEEK) - 1];
        return getString(R.string.memo_date_format, memo.getYear(), memo.getMonth(), memo.getDay(), weekday);
    }

    private int dpToPx(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
