package com.example.memory_on;

import android.content.Context;

import androidx.annotation.StringRes;

import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;

import org.json.JSONException;
import org.json.JSONObject;

// 어르신 계정 만들기, 로그인, 서버에 역할 알리기를 함. Firebase 계정은 이 class에서만 다룸.
// 아이디는 ElderUsername으로 정리해 가짜 주소로 바꾼 뒤 Firebase 이메일/비밀번호 방식에 보냄. 받을 곳이 없어서 인증/재설정 메일은 보내지 않음.
// 아이디, 가짜 주소, 비밀번호를 로그에 찍지 않음.
public class AccountCreator {

    public interface Callback {
        void onDone();

        void onError(String message);
    }

    private AccountCreator() {
    }

    public static void createElder(Context context, String rawUsername, String password, Callback callback) {
        String username = ElderUsername.normalize(rawUsername);
        if (!ElderUsername.isValid(username)) {
            callback.onError(context.getString(R.string.account_error_username));
            return;
        }
        FirebaseAuth.getInstance()
                .createUserWithEmailAndPassword(ElderUsername.toAuthEmail(username), password)
                .addOnSuccessListener(result -> saveElderRole(context, callback))
                .addOnFailureListener(e -> callback.onError(context.getString(signUpMessage(e))));
    }

    public static void signInElder(Context context, String rawUsername, String password, Callback callback) {
        String username = ElderUsername.normalize(rawUsername);
        if (!ElderUsername.isValid(username)) {
            callback.onError(context.getString(R.string.account_error_username));
            return;
        }
        FirebaseAuth.getInstance()
                .signInWithEmailAndPassword(ElderUsername.toAuthEmail(username), password)
                .addOnSuccessListener(result -> callback.onDone())
                .addOnFailureListener(e -> callback.onError(context.getString(loginMessage(e))));
    }

    public static void saveElderRole(Context context, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("role", UserSession.ROLE_ELDER);
        } catch (JSONException e) {
            callback.onError(context.getString(R.string.relay_error_server));
            return;
        }
        Context appContext = context.getApplicationContext();
        RelayApi.call(appContext, "POST", "/api/profile", body, new RelayApi.Callback() {
            @Override
            public void onSuccess(JSONObject result) {
                UserSession.saveRole(appContext, UserSession.ROLE_ELDER);
                callback.onDone();
            }

            @Override
            public void onError(String errorCode, String message) {
                callback.onError(message);
            }
        });
    }

    @StringRes
    static int signUpMessage(Exception e) {
        if (e instanceof FirebaseAuthWeakPasswordException) {
            return R.string.account_error_weak;
        }
        if (e instanceof FirebaseAuthUserCollisionException) {
            return R.string.account_error_username_used;
        }
        if (e instanceof FirebaseAuthInvalidCredentialsException) {
            return R.string.account_error_username;
        }
        if (e instanceof FirebaseAuthException
                && "ERROR_OPERATION_NOT_ALLOWED".equals(((FirebaseAuthException) e).getErrorCode())) {
            return R.string.account_error_signup_disabled;
        }
        if (e instanceof FirebaseNetworkException || e instanceof FirebaseTooManyRequestsException) {
            return commonMessage(e);
        }
        return R.string.account_error_signup_failed;
    }

    // 이 폰에 로그인된 계정이 방금 입력한 아이디의 비-익명 계정인지 봄 (가입 중간에 서버 연결이 끊긴 경우를 다시 이어 가기 위함).
    // 주소는 메모리에서 비교만 하고 어디에도 안 남김.
    public static boolean isSignedInAs(String rawUsername) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || user.isAnonymous()) {
            return false;
        }
        String username = ElderUsername.normalize(rawUsername);
        return ElderUsername.isValid(username)
                && ElderUsername.toAuthEmail(username).equals(user.getEmail());
    }

    @StringRes
    static int loginMessage(Exception e) {
        if (e instanceof FirebaseAuthInvalidUserException
                || e instanceof FirebaseAuthInvalidCredentialsException) {
            return R.string.login_error_wrong;
        }
        return commonMessage(e);
    }

    @StringRes
    static int commonMessage(Exception e) {
        if (e instanceof FirebaseNetworkException) {
            return R.string.account_error_network;
        }
        if (e instanceof FirebaseTooManyRequestsException) {
            return R.string.account_error_too_many_requests;
        }
        return R.string.relay_error_server;
    }
}
