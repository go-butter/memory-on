package com.example.memory_on;

// 어르신 가입 입력 확인임. 아이디 규칙은 ElderUsername이 정하고 비밀번호는 8자 이상 (Firebase는 6자부터 받지만 앱은 8자부터 받음). 글자 종류 규칙은 두지 않음.
// android 객체를 안 써서 JVM test 가능.
public final class PasswordRules {

    public static final int MIN_LENGTH = 8;

    private PasswordRules() {
    }

    public static int errorFor(String username, String password, String again) {
        if (!ElderUsername.isValid(ElderUsername.normalize(username))) {
            return R.string.account_error_username;
        }
        if (password == null || password.length() < MIN_LENGTH) {
            return R.string.account_error_password_short;
        }
        if (!password.equals(again)) {
            return R.string.account_error_password_mismatch;
        }
        return 0;
    }

    // 입력하는 동안 보일 글임. 첫 비밀번호가 8자 이상이고 확인 칸이 비어 있지 않을 때만 글이 있고 아니면 0 (숨김).
    public static int liveMatchFor(String password, String again) {
        if (password == null || password.length() < MIN_LENGTH || again == null || again.isEmpty()) {
            return 0;
        }
        return password.equals(again) ? R.string.password_match_same : R.string.password_match_different;
    }
}
