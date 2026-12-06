package com.example.memory_on;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.auth.FirebaseAuth;

import org.json.JSONObject;

// 어르신 로그인 화면임. 아이디와 비밀번호로 로그인하고 Firebase가 로그인 상태를 기억해서 앱을 다시 켜도 그대로임.
// 비밀번호 재설정은 없음 (받을 메일이 없음): 잊으면 새 계정을 만듦. 아이디와 비밀번호를 로그에 찍지 않음.
public class LoginActivity extends AppCompatActivity {

    private EditText inputUsername;
    private EditText inputPassword;
    private View btnLogin;
    private View progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_login);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        inputUsername = findViewById(R.id.input_username);
        inputPassword = findViewById(R.id.input_password);
        btnLogin = findViewById(R.id.btn_login);
        progress = findViewById(R.id.progress);

        btnLogin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                login();
            }
        });
        findViewById(R.id.btn_go_sign_up).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(LoginActivity.this, SignUpActivity.class));
                finish();
            }
        });
    }

    private void login() {
        String username = inputUsername.getText().toString();
        String password = inputPassword.getText().toString();
        if (ElderUsername.normalize(username).isEmpty() || password.isEmpty()) {
            showMessage(getString(R.string.login_error_empty));
            return;
        }
        setBusy(true);
        AccountCreator.signInElder(this, username, password, new AccountCreator.Callback() {
            @Override
            public void onDone() {
                loadRole();
            }

            @Override
            public void onError(String message) {
                fail(message);
            }
        });
    }

    private void loadRole() {
        RelayApi.call(this, "GET", "/api/me", null, new RelayApi.Callback() {
            @Override
            public void onSuccess(JSONObject result) {
                if (UserSession.ROLE_ELDER.equals(result.optString("role"))) {
                    UserSession.saveRole(LoginActivity.this, UserSession.ROLE_ELDER);
                    goMain();
                } else {
                    FirebaseAuth.getInstance().signOut();
                    fail(getString(R.string.login_error_guardian_account));
                }
            }

            @Override
            public void onError(String errorCode, String message) {
                if ("no_profile".equals(errorCode)) {
                    saveRoleThenGo();
                } else {
                    fail(message);
                }
            }
        });
    }

    private void saveRoleThenGo() {
        AccountCreator.saveElderRole(this, new AccountCreator.Callback() {
            @Override
            public void onDone() {
                goMain();
            }

            @Override
            public void onError(String message) {
                fail(message);
            }
        });
    }

    private void goMain() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void fail(String message) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        setBusy(false);
        showMessage(message);
    }

    private void showMessage(String message) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        AppSnackbar.show(findViewById(android.R.id.content), message, R.string.btn_ok);
    }

    private void setBusy(boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        btnLogin.setEnabled(!busy);
    }
}
