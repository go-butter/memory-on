package com.example.memory_on;

import android.view.View;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 사람별 전체 요약을 읽기만 하는 화면임. "AI 메모"와 "비밀 메모" 두 칸이고 열 때마다 DB에서 읽어 이어 붙이며(MemoCollectionFormatter) 저장하지 않음.
// 비밀 메모는 worker thread에서만 풀어 비밀 칸에만 보임: Intent extra, 로그, AI, MemoScheduleExtractor, AI 칸에 넣지 않음. 못 푼 글은 안내 글로 바꾸고 지우지 않음.
public class PersonNoteActivity extends AppCompatActivity {

    private static final String EXTRA_PERSON_ID = "extra_person_id";

    public static Intent newIntent(Context context, String personId) {
        Intent intent = new Intent(context, PersonNoteActivity.class);
        intent.putExtra(EXTRA_PERSON_ID, personId);
        return intent;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int requestId = 0;

    private FamilyDirectory.Entry person;

    private TextView aiNoteText;
    private TextView secretNoteText;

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
        setContentView(R.layout.activity_person_note);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        aiNoteText = findViewById(R.id.text_ai_note);
        secretNoteText = findViewById(R.id.text_secret_note);
        FamilyDirectory.bindPhoto(this, person, (ImageView) findViewById(R.id.img_photo));
        ((TextView) findViewById(R.id.text_name)).setText(person.getDisplayName());
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (person != null) {
            load();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }

    private void load() {
        int request = ++requestId;
        MemoRepository repository = MemoRepository.getInstance(this);
        String personId = person.getId();
        String unreadable = getString(R.string.secret_unreadable);
        executor.execute(() -> {
            PersonNote note = repository.getPersonNote(personId);
            List<MemoItem> memos = repository.getForPerson(personId);
            String secretNote = null;
            if (note != null) {
                try {
                    secretNote = repository.revealSecretNote(note);
                } catch (KeystoreCrypto.CryptoException e) {
                    secretNote = unreadable;
                }
            }
            List<MemoItem> shown = new ArrayList<>();
            for (MemoItem memo : memos) {
                String secret;
                try {
                    secret = repository.revealSecret(memo);
                } catch (KeystoreCrypto.CryptoException e) {
                    secret = unreadable;
                }
                shown.add(new MemoItem(memo.getId(), memo.getPersonId(), memo.getYear(),
                        memo.getMonth(), memo.getDay(), memo.getContent(), secret,
                        memo.getCreatedAtMillis(), memo.getUpdatedAtMillis()));
            }
            String revealedNote = secretNote;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed() || request != requestId) {
                    return;
                }
                showNotes(note, revealedNote, shown);
            });
        });
    }

    private void showNotes(PersonNote note, String secretNote, List<MemoItem> memos) {
        int currentYear = Calendar.getInstance().get(Calendar.YEAR);
        String aiNote = note == null ? null : note.getAiNote();
        aiNoteText.setText(MemoCollectionFormatter.join(aiNote, memos, currentYear,
                MemoCollectionFormatter.Field.AI, getString(R.string.memo_list_no_memo)));
        secretNoteText.setText(MemoCollectionFormatter.join(secretNote, memos, currentYear,
                MemoCollectionFormatter.Field.SECRET, getString(R.string.person_note_no_secret)));
    }
}
