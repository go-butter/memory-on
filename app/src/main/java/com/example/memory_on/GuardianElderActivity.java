package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.List;

// 보호자가 본 어르신 한 명의 기록임: 어르신 폰에 등록된 사람 목록(관계와 이름만)과 일정 버튼이 있음.
// 서버에서 받은 사본을 열 때마다 새로 읽고 폰에 저장하지 않음. 얼굴 사진은 어르신 폰에만 있어서 사진은 없음.
public class GuardianElderActivity extends AppCompatActivity {

    static final String EXTRA_LINK_ID = "link_id";

    public static Intent newIntent(Context context, String linkId) {
        Intent intent = new Intent(context, GuardianElderActivity.class);
        intent.putExtra(EXTRA_LINK_ID, linkId);
        return intent;
    }

    private String linkId;
    private LinearLayout listPeople;
    private TextView tvEmpty;
    private View progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        linkId = getIntent().getStringExtra(EXTRA_LINK_ID);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_guardian_elder);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
        listPeople = findViewById(R.id.list_people);
        tvEmpty = findViewById(R.id.tv_empty);
        progress = findViewById(R.id.progress);
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.btn_schedules).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(GuardianCalendarActivity.newIntent(GuardianElderActivity.this, linkId));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        progress.setVisibility(View.VISIBLE);
        findViewById(R.id.btn_schedules).setEnabled(false);
        GuardianCopy.load(this, linkId, new GuardianCopy.Callback() {
            @Override
            public void onLoaded(GuardianCopy copy) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                progress.setVisibility(View.GONE);
                findViewById(R.id.btn_schedules).setEnabled(true);
                showPeople(copy);
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                progress.setVisibility(View.GONE);
                AppSnackbar.show(findViewById(android.R.id.content), message,
                        R.string.guardian_retry, GuardianElderActivity.this::load);
            }
        });
    }

    private void showPeople(GuardianCopy copy) {
        listPeople.removeAllViews();
        if (copy.snapshotAtMs == 0) {
            tvEmpty.setText(R.string.guardian_elder_not_uploaded);
            tvEmpty.setVisibility(View.VISIBLE);
            return;
        }
        tvEmpty.setText(R.string.guardian_elder_no_people);
        tvEmpty.setVisibility(copy.people.isEmpty() ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(this);
        List<GuardianCopy.Person> people = copy.people;
        for (int i = 0; i < people.size(); i++) {
            if (i > 0) {
                inflater.inflate(R.layout.view_memo_divider, listPeople, true);
            }
            final GuardianCopy.Person person = people.get(i);
            View row = inflater.inflate(R.layout.item_memo_person, listPeople, false);
            ((ImageView) row.findViewById(R.id.img_photo)).setImageResource(R.drawable.ic_person_default);
            ((TextView) row.findViewById(R.id.text_name)).setText(person.getDisplayName());
            List<GuardianCopy.Memo> memos = copy.memosOf(person.id);
            ((TextView) row.findViewById(R.id.text_latest_memo)).setText(
                    memos.isEmpty() ? getString(R.string.guardian_memo_none) : memos.get(0).content);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(
                        GuardianPersonActivity.newIntent(GuardianElderActivity.this, linkId, person.id));
                }
            });
            listPeople.addView(row);
        }
    }
}
