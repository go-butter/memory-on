package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.ScaleAnimation;
import android.widget.TextView;
import android.widget.ViewFlipper;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

// 사용법 튜토리얼 화면 10개를 ViewFlipper로 보여 줌: 시작 -> 홈 -> 촬영 -> 결과 -> 메모 -> 일정 -> AI비서 누르기 -> AI비서 설명 -> 끝 (한 갈래뿐). 예시 사진과 글만 쓰고 카메라, DB, 서버는 안 씀.
// 한 화면에 앞으로 가는 길은 하나만 둠: "눌러 보기" 화면(홈, 촬영, AI비서 누르기)은 강조한 버튼만 눌리고 다음 버튼이 없으며, 나머지 화면은 다음 버튼만 있고 예시 화면 그림은 눌리지 않음.
// 끝나면 SharedPreferences에 "봤음"만 저장함. 다시 보기(EXTRA_REPLAY)는 끝나면 finish()만 하고 MainActivity를 새로 안 띄움.
public class TutorialActivity extends AppCompatActivity {

    private static final String PREFS = "tutorial";
    private static final String KEY_DONE = "done";
    private static final String EXTRA_REPLAY = "replay";
    private static final String STATE_STEP = "step";
    private static final long SPLASH_MS = 1500;
    private static final long PULSE_MS = 700;
    private static final float LARGE_FONT_SCALE = 1.15f;

    // 값은 ViewFlipper 자식 순서(activity_tutorial.xml)이고, 지나가는 순서는 아래 PATH가 정함
    private static final int STEP_SPLASH = 0;
    private static final int STEP_INTRO = 1;
    private static final int STEP_HOME = 2;
    private static final int STEP_SCAN = 3;
    private static final int STEP_RESULT = 4;
    private static final int STEP_MEMO = 5;
    private static final int STEP_SCHEDULE = 6;
    private static final int STEP_AI = 7;
    private static final int STEP_DONE = 8;
    private static final int STEP_AI_TRY = 9;

    private static final int[] PATH = {STEP_INTRO, STEP_HOME, STEP_SCAN, STEP_RESULT,
            STEP_MEMO, STEP_SCHEDULE, STEP_AI_TRY, STEP_AI, STEP_DONE};

    private ViewFlipper flipper;
    private View nav;
    private View navBig;
    private View btnPrevSmall;
    private View btnSkip;
    private TextView btnNext;
    private View ringHome;
    private View ringScan;
    private View ringAiTry;
    private boolean replay;
    private final Handler handler = new Handler(Looper.getMainLooper());

    public static boolean isDone(Context context) {
        return context.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_DONE, false);
    }

    public static void reset(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_DONE, false).apply();
    }

    public static Intent newReplayIntent(Context context) {
        Intent intent = new Intent(context, TutorialActivity.class);
        intent.putExtra(EXTRA_REPLAY, true);
        return intent;
    }

    private static void markDone(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_DONE, true).apply();
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LargeTextMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tutorial);
        replay = getIntent().getBooleanExtra(EXTRA_REPLAY, false);
        flipper = findViewById(R.id.tutFlipper);

        TextView ageSimilarity = findViewById(R.id.tutResultAgeSimilarity);
        ageSimilarity.setText(getString(R.string.scan_result_age_similarity, 35, 72));
        TextView schedule = findViewById(R.id.tutResultSchedule);
        String sampleSchedule = getString(R.string.scan_card_schedule, 12, 5, "토",
                getString(R.string.home_recent_scan_pm), 2, 0, getString(R.string.tut_sample_schedule_title));
        schedule.setText(sampleSchedule);
        ((TextView) findViewById(R.id.tutScheduleSample)).setText(sampleSchedule);

        // 글자가 크면 사진 위에 겹친 안내 글이 얼굴을 가려서 사진 바로 아래로 내림
        boolean largeFont = getResources().getConfiguration().fontScale > LARGE_FONT_SCALE;
        findViewById(R.id.tutScanOverlay).setVisibility(largeFont ? View.GONE : View.VISIBLE);
        findViewById(R.id.tutScanBelow).setVisibility(largeFont ? View.VISIBLE : View.GONE);
        findViewById(R.id.tutResultOverlay).setVisibility(largeFont ? View.GONE : View.VISIBLE);
        findViewById(R.id.tutResultBelow).setVisibility(largeFont ? View.VISIBLE : View.GONE);

        nav = findViewById(R.id.tutNav);
        navBig = findViewById(R.id.tutNavBig);
        btnNext = findViewById(R.id.btnTutNext);
        btnPrevSmall = findViewById(R.id.btnTutPrevSmall);
        btnSkip = findViewById(R.id.btnTutSkip);
        ringHome = findViewById(R.id.tutRingHome);
        ringScan = findViewById(R.id.tutRingScan);
        ringAiTry = findViewById(R.id.tutRingAiTry);
        underline((TextView) btnPrevSmall);
        underline((TextView) btnSkip);

        View.OnClickListener prevListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                previous();
            }
        };
        findViewById(R.id.btnTutPrev).setOnClickListener(prevListener);
        btnPrevSmall.setOnClickListener(prevListener);
        btnNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                next();
            }
        });
        btnSkip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishTutorial();
            }
        });

        findViewById(R.id.btnTutStart).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                show(STEP_HOME);
            }
        });
        TextView startSkip = findViewById(R.id.btnTutStartSkip);
        underline(startSkip);
        startSkip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishTutorial();
            }
        });
        // 눌러 보기 화면에서 강조한 버튼이 그 화면의 다음 버튼임
        View.OnClickListener nextListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                next();
            }
        };
        findViewById(R.id.btnTutWho).setOnClickListener(nextListener);
        findViewById(R.id.btnTutShoot).setOnClickListener(nextListener);
        findViewById(R.id.btnTutAiTry).setOnClickListener(nextListener);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (flipper.getDisplayedChild() > STEP_INTRO) {
                    previous();
                } else {
                    finishTutorial();
                }
            }
        });
        updateNav(flipper.getDisplayedChild());

        if (savedInstanceState != null) {
            show(savedInstanceState.getInt(STATE_STEP, STEP_INTRO));
        } else if (replay) {
            show(STEP_INTRO);
        } else {
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    show(STEP_INTRO);
                }
            }, SPLASH_MS);
        }
    }

    private void underline(TextView view) {
        view.setPaintFlags(view.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
    }

    private void show(int step) {
        if (flipper.getDisplayedChild() != step) {
            flipper.setDisplayedChild(step);
        }
        updateNav(step);
        updatePulse(step);
    }

    private int indexIn(int step) {
        for (int i = 0; i < PATH.length; i++) {
            if (PATH[i] == step) {
                return i;
            }
        }
        return 0;
    }

    private void next() {
        int step = flipper.getDisplayedChild();
        int index = indexIn(step);
        if (index >= PATH.length - 1) {
            finishTutorial();
        } else {
            show(PATH[index + 1]);
        }
    }

    private void previous() {
        int step = flipper.getDisplayedChild();
        int index = indexIn(step);
        if (index <= 0) {
            finishTutorial();
        } else {
            show(PATH[index - 1]);
        }
    }

    private boolean isTryStep(int step) {
        return step == STEP_HOME || step == STEP_SCAN || step == STEP_AI_TRY;
    }

    // 눌러 보기 화면은 다음 버튼 없이 작은 이전/건너뛰기만 보임. 마지막 화면은 "홈으로 가기"가 끝내기 버튼임
    private void updateNav(int step) {
        if (step == STEP_SPLASH || step == STEP_INTRO) {
            nav.setVisibility(View.GONE);
            return;
        }
        nav.setVisibility(View.VISIBLE);
        boolean tryStep = isTryStep(step);
        boolean last = step == STEP_DONE;
        navBig.setVisibility(tryStep ? View.GONE : View.VISIBLE);
        btnPrevSmall.setVisibility(tryStep ? View.VISIBLE : View.GONE);
        btnNext.setText(last ? R.string.tut_btn_home : R.string.tut_btn_next);
        btnSkip.setVisibility(last ? View.INVISIBLE : View.VISIBLE);
    }

    // 강조 테두리는 항상 보이고, 시스템 애니메이션이 꺼져 있으면(배율 0) 커졌다 작아지지 않음
    private void updatePulse(int step) {
        ringHome.clearAnimation();
        ringScan.clearAnimation();
        ringAiTry.clearAnimation();
        float scale = Settings.Global.getFloat(getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        if (scale == 0f) {
            return;
        }
        View ring = null;
        if (step == STEP_HOME) {
            ring = ringHome;
        } else if (step == STEP_SCAN) {
            ring = ringScan;
        } else if (step == STEP_AI_TRY) {
            ring = ringAiTry;
        }
        if (ring != null) {
            ScaleAnimation pulse = new ScaleAnimation(1f, 1.06f, 1f, 1.06f,
                    Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
            pulse.setDuration(PULSE_MS);
            pulse.setRepeatCount(Animation.INFINITE);
            pulse.setRepeatMode(Animation.REVERSE);
            ring.startAnimation(pulse);
        }
    }

    private void finishTutorial() {
        markDone(this);
        if (!replay) {
            startActivity(new Intent(this, MainActivity.class));
        }
        finish();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_STEP, Math.max(STEP_INTRO, flipper.getDisplayedChild()));
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
