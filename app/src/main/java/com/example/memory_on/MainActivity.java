package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.auth.FirebaseAuth;

// 탭 4개(홈/캘린더/메모/내 정보)를 보여 주는 shell임. 시작할 때 역할을 보고 온보딩, 보호자 홈, 로그인, 어르신 성함 화면으로 보내거나 탭 화면을 엶.
// 어르신이 성함까지 마친 뒤 처음 열면 사용법 튜토리얼을 먼저 보여 줌 (보호자는 거기까지 안 옴).
// 옛 평문 얼굴 파일을 지우고, 남은 평문 비밀 메모를 암호화하고(SecretMigration), 보호자 요청을 받아 서버 사본을 올림(SyncManager).
public class MainActivity extends AppCompatActivity {

    private static final String STATE_TAB = "current_tab";

    private int currentTabId = -1;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LargeTextMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Class<?> gate = gateFor(UserSession.getRole(this), UserSession.isNoAccountElder(this),
                ElderProfile.hasName(this));
        if (gate != null) {
            startActivity(new Intent(this, gate));
            finish();
            return;
        }
        if (!TutorialActivity.isDone(this)) {
            startActivity(new Intent(this, TutorialActivity.class));
            finish();
            return;
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        PeopleRepository.deleteLegacyTestFile(this);
        Context appContext = getApplicationContext();
        new Thread(() -> SecretMigration.run(appContext)).start();
        SyncManager.requestSync(appContext);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setOnItemSelectedListener(item -> {
            showTab(item.getItemId());
            return true;
        });

        if (savedInstanceState == null) {
            showTab(R.id.nav_home);
        } else {
            currentTabId = savedInstanceState.getInt(STATE_TAB, R.id.nav_home);
            FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
            for (int id : TAB_IDS) {
                Fragment f = getSupportFragmentManager().findFragmentByTag(tagOf(id));
                if (f == null) {
                    continue;
                }
                if (id == currentTabId) {
                    transaction.show(f);
                } else {
                    transaction.hide(f);
                }
            }
            transaction.commit();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, currentTabId);
    }

    private static final int[] TAB_IDS = {
            R.id.nav_home, R.id.nav_calendar, R.id.nav_memo, R.id.nav_myinfo};

    private static String tagOf(int tabId) {
        return "tab_" + tabId;
    }

    private static Class<?> gateFor(String role, boolean noAccountElder, boolean hasName) {
        if (role == null) {
            return OnboardingActivity.class;
        }
        if (UserSession.ROLE_GUARDIAN.equals(role)) {
            return GuardianHomeActivity.class;
        }
        if (!noAccountElder && FirebaseAuth.getInstance().getCurrentUser() == null) {
            return LoginActivity.class;
        }
        if (!hasName) {
            return ElderNameActivity.class;
        }
        return null;
    }

    private void showTab(int tabId) {
        if (tabId == currentTabId) {
            return;
        }
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction transaction = fm.beginTransaction();

        Fragment current = fm.findFragmentByTag(tagOf(currentTabId));
        if (current != null) {
            transaction.hide(current);
        }

        Fragment target = fm.findFragmentByTag(tagOf(tabId));
        if (target == null) {
            target = createFragment(tabId);
            transaction.add(R.id.fragment_container, target, tagOf(tabId));
        } else {
            transaction.show(target);
        }

        transaction.commitNow();
        currentTabId = tabId;
    }

    private Fragment createFragment(int tabId) {
        if (tabId == R.id.nav_calendar) {
            return new CalendarFragment();
        } else if (tabId == R.id.nav_memo) {
            return new MemoListFragment();
        } else if (tabId == R.id.nav_myinfo) {
            return new MyInfoFragment();
        }
        return new HomeFragment();
    }
}
