package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.auth.FirebaseAuth;

// 어르신 가입 화면임. 아이디와 비밀번호만 받고 이름과 이메일은 안 물음. 계정 만들기와 서버에 역할 알리기는 AccountCreator가 함.
// "로그인 없이 시작하기"는 어르신 역할만 이 폰에 기억하고 Firebase 계정과 서버 호출은 만들지 않음.
// 계정은 만들어졌는데 서버에 역할을 못 알린 채 다시 누르면, 이 폰에 로그인된 계정이 입력한 아이디와 같을 때만 역할 알리기만 다시 함 (비밀번호는 저장하지 않고 다시 쓰지도 않음). 다른 아이디면 새 가입임.
// 두 비밀번호가 같은지는 입력할 때마다 칸 아래 글로 보임 (첫 비밀번호 8자 이상, 확인 칸이 비지 않았을 때만).
// 아이디와 비밀번호를 로그에 찍지 않음.
public class SignUpActivity extends AppCompatActivity {

    private static final String EXTRA_FROM_MY_INFO = "from_my_info";

    public static Intent newFromMyInfoIntent(Context context) {
        Intent intent = new Intent(context, SignUpActivity.class);
        intent.putExtra(EXTRA_FROM_MY_INFO, true);
        return intent;
    }

    private EditText inputUsername;
    private EditText inputPassword;
    private EditText inputPasswordAgain;
    private TextView textPasswordMatch;
    private View btnSignUp;
    private View progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_sign_up);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        inputUsername = findViewById(R.id.input_username);
        inputPassword = findViewById(R.id.input_password);
        inputPasswordAgain = findViewById(R.id.input_password_again);
        textPasswordMatch = findViewById(R.id.text_password_match);
        btnSignUp = findViewById(R.id.btn_sign_up);
        progress = findViewById(R.id.progress);

        if (getIntent().getBooleanExtra(EXTRA_FROM_MY_INFO, false)) {
            findViewById(R.id.layout_back_row).setVisibility(View.VISIBLE);
            findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finish();
                }
            });
        }
        TextWatcher matchWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateMatchText();
            }
        };
        inputPassword.addTextChangedListener(matchWatcher);
        inputPasswordAgain.addTextChangedListener(matchWatcher);
        btnSignUp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                signUp();
            }
        });
        findViewById(R.id.btn_go_login).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SignUpActivity.this, LoginActivity.class));
                finish();
            }
        });
        findViewById(R.id.btn_no_login).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FirebaseAuth.getInstance().signOut();
                UserSession.saveNoAccountElder(SignUpActivity.this);
                Intent intent = new Intent(SignUpActivity.this, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            }
        });
    }

    private void updateMatchText() {
        int text = PasswordRules.liveMatchFor(inputPassword.getText().toString(),
                inputPasswordAgain.getText().toString());
        if (text == 0) {
            textPasswordMatch.setVisibility(View.GONE);
            return;
        }
        boolean same = text == R.string.password_match_same;
        textPasswordMatch.setText(text);
        textPasswordMatch.setTextColor(ContextCompat.getColor(this, same ? R.color.match_ok : R.color.match_bad));
        textPasswordMatch.setVisibility(View.VISIBLE);
    }

    private void signUp() {
        final String username = inputUsername.getText().toString();
        String password = inputPassword.getText().toString();
        int error = PasswordRules.errorFor(username, password, inputPasswordAgain.getText().toString());
        if (error != 0) {
            AppSnackbar.show(findViewById(android.R.id.content), getString(error), R.string.btn_ok);
            return;
        }
        setBusy(true);
        AccountCreator.Callback callback = new AccountCreator.Callback() {
            @Override
            public void onDone() {
                Intent intent = new Intent(SignUpActivity.this, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusy(false);
                if (AccountCreator.isSignedInAs(username)) {
                    message = getString(R.string.account_error_role_retry);
                }
                AppSnackbar.show(findViewById(android.R.id.content), message, R.string.btn_ok);
            }
        };
        if (AccountCreator.isSignedInAs(username)) {
            AccountCreator.saveElderRole(this, callback);
        } else {
            AccountCreator.createElder(this, username, password, callback);
        }
    }

    private void setBusy(boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        btnSignUp.setEnabled(!busy);
    }
}
