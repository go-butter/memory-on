package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

// 어르신 성함을 쓰거나 말해서 받는 화면임. 이 폰에 저장한 이름이 없으면 홈보다 먼저 뜨고, 내 정보에서 고칠 때는 EXTRA_EDIT로 같은 화면을 엶.
// 말한 글은 칸에 채우기만 하고 "다음"을 눌러야 저장함. 이름은 이 폰 안에만 있고 서버에는 보호자와 처음 연결된 뒤의 snapshot(SyncManager)으로만 올라감.
// 이름을 로그에 찍지 않음.
public class ElderNameActivity extends AppCompatActivity {

    private static final String EXTRA_EDIT = "edit";

    public static Intent newEditIntent(Context context) {
        Intent intent = new Intent(context, ElderNameActivity.class);
        intent.putExtra(EXTRA_EDIT, true);
        return intent;
    }

    private EditText editName;
    private VoiceInputHelper voice;
    private boolean editing;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LargeTextMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_elder_name);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            findViewById(R.id.scroll_root).setPadding(bars.left, bars.top, bars.right, bars.bottom);
            findViewById(R.id.voice_overlay).setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        editing = getIntent().getBooleanExtra(EXTRA_EDIT, false);
        editName = findViewById(R.id.edit_name);
        TextView btnNext = findViewById(R.id.btn_next);
        if (editing) {
            View back = findViewById(R.id.btn_back);
            back.setVisibility(View.VISIBLE);
            back.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finish();
                }
            });
            ((TextView) findViewById(R.id.text_title)).setText(R.string.elder_name_edit_title);
            btnNext.setText(R.string.elder_name_edit_save);
            String current = ElderProfile.getName(this);
            if (current != null) {
                editName.setText(current);
                editName.setSelection(editName.getText().length());
            }
        }

        voice = new VoiceInputHelper(this, R.string.elder_name_voice_confirm, new VoiceInputHelper.Callback() {
            @Override
            public void onConfirm(String text) {
                editName.setText(text.trim());
                editName.setSelection(editName.getText().length());
            }

            @Override
            public boolean canConfirm(String text) {
                return !text.trim().isEmpty();
            }

            @Override
            public void onProblem(int messageResId) {
                editName.requestFocus();
            }
        });

        findViewById(R.id.btn_mic).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                voice.start();
            }
        });
        btnNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        editName.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                save();
                return true;
            }
            return false;
        });
    }

    private void save() {
        if (ElderProfile.save(this, editName.getText().toString()) == null) {
            AppSnackbar.show(findViewById(android.R.id.content), getString(R.string.elder_name_error),
                    R.string.btn_ok);
            return;
        }
        SyncManager.requestSync(getApplicationContext());
        if (editing) {
            finish();
            return;
        }
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onStop() {
        super.onStop();
        voice.close();
    }

    @Override
    protected void onDestroy() {
        voice.destroy();
        super.onDestroy();
    }
}
