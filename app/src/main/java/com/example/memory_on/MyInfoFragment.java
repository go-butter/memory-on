package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

// 내 정보 탭임. 성함 고치기, 계정(아이디/로그아웃 또는 "계정 없이 사용 중"), 보호자 연결하기, 사용법 다시 보기가 있음.
// 로그아웃은 Firebase 로그인과 저장한 역할만 지우고 이 폰의 메모/얼굴/성함은 그대로 둠.
public class MyInfoFragment extends Fragment {

    @Override
    public void onResume() {
        super.onResume();
        View root = getView();
        if (root != null) {
            ((TextView) root.findViewById(R.id.text_my_name)).setText(
                    ElderProfile.getName(requireContext()));
            showAccount(root);
        }
    }

    private void showAccount(View root) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        boolean hasAccount = user != null;
        TextView label = root.findViewById(R.id.text_account_label);
        TextView value = root.findViewById(R.id.text_my_account);
        label.setVisibility(hasAccount ? View.VISIBLE : View.GONE);
        if (hasAccount) {
            String id = ElderUsername.fromAuthEmail(user.getEmail());
            value.setText(id == null ? "" : id);
        } else {
            value.setText(R.string.my_info_no_account);
        }
        root.findViewById(R.id.btn_create_account).setVisibility(hasAccount ? View.GONE : View.VISIBLE);
        root.findViewById(R.id.btn_logout).setVisibility(hasAccount ? View.VISIBLE : View.GONE);
    }

    private void confirmLogout(Context context) {
        new AlertDialog.Builder(context)
                .setMessage(R.string.my_info_logout_message)
                .setPositiveButton(R.string.my_info_logout_yes, (d, which) -> {
                    UserSession.clear(context);
                    Intent intent = new Intent(context, OnboardingActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                })
                .setNegativeButton(R.string.btn_dialog_cancel, null)
                .show();
    }

    private void showNeedsAccountDialog(Context context) {
        new AlertDialog.Builder(context)
                .setMessage(R.string.invite_needs_account_message)
                .setPositiveButton(R.string.invite_needs_account_signup, (d, which) ->
                        startActivity(SignUpActivity.newFromMyInfoIntent(context)))
                .setNegativeButton(R.string.invite_needs_account_later, null)
                .show();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_my_info, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Context context = requireContext();
        view.findViewById(R.id.btn_edit_name).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(ElderNameActivity.newEditIntent(context));
            }
        });
        view.findViewById(R.id.btn_create_account).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(SignUpActivity.newFromMyInfoIntent(context));
            }
        });
        view.findViewById(R.id.btn_logout).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmLogout(context);
            }
        });
        view.findViewById(R.id.btn_guardian_invite).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (FirebaseAuth.getInstance().getCurrentUser() == null) {
                    showNeedsAccountDialog(context);
                    return;
                }
                startActivity(new Intent(context, GuardianInviteActivity.class));
            }
        });
        view.findViewById(R.id.btn_tutorial_replay).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TutorialActivity.reset(context);
                startActivity(TutorialActivity.newReplayIntent(context));
            }
        });
    }
}
