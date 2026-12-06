package com.example.memory_on;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import org.json.JSONException;
import org.json.JSONObject;

// 처음 켜면 "어르신이 쓸게요" / "보호자예요"를 고르는 화면임. 어르신은 아이디 가입(SignUpActivity), 보호자는 가입 없이 익명 로그인 뒤 연결 화면으로 감.
// 역할은 서버에 저장된 뒤에만 이 폰에 기억함 (서버와 어긋나지 않게). 보호자 홈에서 뒤로 가기로 다시 올 수도 있고 그때는 역할과 계정이 그대로 남아 있음.
public class OnboardingActivity extends AppCompatActivity {

    private View progress;
    private View btnElder;
    private View btnGuardian;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_onboarding);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        progress = findViewById(R.id.progress);
        btnElder = findViewById(R.id.btn_elder);
        btnGuardian = findViewById(R.id.btn_guardian);
        btnElder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onElderClicked();
            }
        });
        btnGuardian.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startGuardian();
            }
        });
    }

    private void onElderClicked() {
        if (!UserSession.ROLE_GUARDIAN.equals(UserSession.getRole(this))) {
            startActivity(new Intent(this, SignUpActivity.class));
            return;
        }
        new AlertDialog.Builder(this)
                .setMessage(R.string.role_switch_confirm_message)
                .setPositiveButton(R.string.role_switch_continue, (d, which) ->
                        startActivity(new Intent(this, SignUpActivity.class)))
                .setNegativeButton(R.string.btn_dialog_cancel, null)
                .show();
    }

    private void startGuardian() {
        if (UserSession.ROLE_GUARDIAN.equals(UserSession.getRole(this))
                && FirebaseAuth.getInstance().getCurrentUser() != null) {
            Intent intent = new Intent(this, GuardianHomeActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        setBusy(true);
        FirebaseAuth auth = FirebaseAuth.getInstance();
        FirebaseUser current = auth.getCurrentUser();
        if (current != null && current.isAnonymous()) {
            saveGuardianRole();
            return;
        }
        if (current != null) {
            auth.signOut();
        }
        auth.signInAnonymously()
                .addOnSuccessListener(result -> saveGuardianRole())
                .addOnFailureListener(e -> fail(getString(AccountCreator.commonMessage(e))));
    }

    private void saveGuardianRole() {
        JSONObject body = new JSONObject();
        try {
            body.put("role", UserSession.ROLE_GUARDIAN);
        } catch (JSONException e) {
            fail(getString(R.string.relay_error_server));
            return;
        }
        RelayApi.call(this, "POST", "/api/profile", body, new RelayApi.Callback() {
            @Override
            public void onSuccess(JSONObject result) {
                UserSession.saveRole(OnboardingActivity.this, UserSession.ROLE_GUARDIAN);
                Intent intent = new Intent(OnboardingActivity.this, GuardianLinkActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            }

            @Override
            public void onError(String errorCode, String message) {
                fail(message);
            }
        });
    }

    private void fail(String message) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        setBusy(false);
        AppSnackbar.show(findViewById(android.R.id.content), message, R.string.btn_ok);
    }

    private void setBusy(boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        btnElder.setEnabled(!busy);
        btnGuardian.setEnabled(!busy);
    }
}
