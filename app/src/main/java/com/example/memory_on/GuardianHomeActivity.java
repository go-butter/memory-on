package com.example.memory_on;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONArray;
import org.json.JSONObject;

// 보호자 홈임: 연결된 어르신 목록, 연결 끊기, 다른 어르신 연결하기가 있고 어르신을 누르면 GuardianElderActivity로 감.
// 보호자는 MainActivity의 탭 화면으로 들어오지 않아서 누구예요/AI 채팅/가족 등록이 없음. ←와 뒤로 가기는 역할 고르는 화면으로 돌아갈 뿐 로그아웃이나 연결 끊기를 하지 않음.
public class GuardianHomeActivity extends AppCompatActivity {

    public static final String EXTRA_JUST_LINKED = "just_linked";

    private LinearLayout listLinked;
    private View tvLinkedEmpty;
    private View progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_guardian_home);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        listLinked = findViewById(R.id.list_linked);
        tvLinkedEmpty = findViewById(R.id.tv_linked_empty);
        progress = findViewById(R.id.progress);

        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                backToRoleSelection();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                backToRoleSelection();
            }
        });
        findViewById(R.id.btn_add).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(GuardianHomeActivity.this, GuardianLinkActivity.class));
            }
        });

        if (getIntent().getBooleanExtra(EXTRA_JUST_LINKED, false)) {
            AppSnackbar.show(findViewById(android.R.id.content),
                    getString(R.string.guardian_link_done), R.string.btn_ok);
        }
    }

    private void backToRoleSelection() {
        startActivity(new Intent(this, OnboardingActivity.class));
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadLinks();
    }

    private void loadLinks() {
        progress.setVisibility(View.VISIBLE);
        RelayApi.call(this, "GET", "/api/links", null, new RelayApi.Callback() {
            @Override
            public void onSuccess(JSONObject result) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                progress.setVisibility(View.GONE);
                JSONArray links = result.optJSONArray("links");
                LinkedRows.show(GuardianHomeActivity.this, listLinked, tvLinkedEmpty,
                        links != null ? links : new JSONArray(), R.string.guardian_home_row,
                        R.string.guardian_home_row_named,
                        linkId -> LinkedRows.confirmUnlink(GuardianHomeActivity.this, linkId,
                                GuardianHomeActivity.this::loadLinks),
                        linkId -> startActivity(GuardianElderActivity.newIntent(
                                GuardianHomeActivity.this, linkId)));
            }

            @Override
            public void onError(String errorCode, String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                progress.setVisibility(View.GONE);
                AppSnackbar.show(findViewById(android.R.id.content), message, R.string.btn_ok);
            }
        });
    }
}
