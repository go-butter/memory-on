package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.Html;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 누구예요 결과 화면임 (이름을 말하는 결과, "다시 비춰 주세요", 경고 상태). 인식 코드는 부르지 않음.
// 일정/메모 카드는 그 사람의 일정과 메모를 기기 안 DB에서 worker thread로 읽고, 긴 메모만 중계 서버에 요약을 물음 (실패하면 조용히 가장 최근 메모를 그대로 둠).
// 임시 사진은 getCacheDir 안에 있을 때만 화면이 닫히면 지움. 점수(유사도)와 메모 글을 로그에 찍거나 저장하지 않음.
public class ScanResultActivity extends AppCompatActivity {
    public static final String EXTRA_RESULT = "com.example.memory_on.extra.SCAN_RESULT";

    private static final int PAST_SCHEDULE_DAYS = 14;
    private static final String SPEECH_ID = "result";

    private ScanResult result;
    private TtsSpeaker ttsSpeaker;
    private ExecutorService executor;

    public static Intent newIntent(Context context, ScanResult result) {
        Intent intent = new Intent(context, ScanResultActivity.class);
        intent.putExtra(EXTRA_RESULT, result);
        return intent;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LargeTextMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_scan_result);
        View topBar = findViewById(R.id.top_bar);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            topBar.setPadding(0, systemBars.top, 0, topBar.getPaddingBottom());
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
            return insets;
        });

        result = IntentCompat.getSerializableExtra(getIntent(), EXTRA_RESULT, ScanResult.class);
        if (result == null) {
            finish();
            return;
        }
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        if (result.getStatus() == ScanResult.Status.RECOGNIZED) {
            ttsSpeaker = new TtsSpeaker(this, (id, playing) -> {
                ImageView sound = findViewById(R.id.btn_sound_complete);
                sound.setContentDescription(getString(playing ? R.string.cd_btn_sound_stop : R.string.cd_btn_sound));
            });
            executor = Executors.newSingleThreadExecutor();
            showComplete();
        } else {
            ttsSpeaker = new TtsSpeaker(this, (id, playing) -> {
                ImageView sound = findViewById(R.id.btn_sound_warning);
                sound.setContentDescription(getString(playing ? R.string.cd_btn_sound_stop : R.string.cd_btn_sound));
            });
            showWarning();
        }
    }

    private void showComplete() {
        findViewById(R.id.group_complete).setVisibility(View.VISIBLE);
        findViewById(R.id.group_warning).setVisibility(View.GONE);

        ((TextView) findViewById(R.id.txt_name)).setText(result.getDisplayName());
        showPhoto((ImageView) findViewById(R.id.img_person));

        findViewById(R.id.btn_sound_complete).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ttsSpeaker.toggle(SPEECH_ID, buildSpeechText());
            }
        });
        findViewById(R.id.btn_memo_leave).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String personId = result.getPersonId();
                if (FamilyDirectory.getById(ScanResultActivity.this, personId) != null) {
                    startActivity(MemoWriteActivity.newIntent(ScanResultActivity.this, personId));
                } else {
                    Toast.makeText(ScanResultActivity.this, R.string.scan_result_person_gone, Toast.LENGTH_SHORT).show();
                    finish();
                }
            }
        });
        findViewById(R.id.btn_retake_complete).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        TextView age = findViewById(R.id.txt_age_similarity);
        int similarity = result.getSimilarityPercent();
        if (result.getAge() > 0 && similarity > 0) {
            age.setText(getString(R.string.scan_result_age_similarity, result.getAge(), similarity));
        } else if (similarity > 0) {
            age.setText(getString(R.string.scan_result_similarity_only, similarity));
        } else if (result.getAge() > 0) {
            age.setText(getString(R.string.scan_result_age_only, result.getAge()));
        } else {
            age.setVisibility(View.GONE);
        }
        findViewById(R.id.card_calendar).setVisibility(View.GONE);
        findViewById(R.id.card_memo).setVisibility(View.GONE);
        loadRealCards();
    }

    private void loadRealCards() {
        Context appContext = getApplicationContext();
        String personId = result.getPersonId();
        executor.execute(() -> {
            Calendar now = Calendar.getInstance();
            int year = now.get(Calendar.YEAR);
            int month = now.get(Calendar.MONTH) + 1;
            int day = now.get(Calendar.DAY_OF_MONTH);
            int nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);

            ScheduleRepository schedules = ScheduleRepository.getInstance(appContext);
            ScanCardText.Pick pick = ScanCardText.pick(
                    schedules.getUpcomingForPerson(personId, year, month, day),
                    schedules.getRecentPastForPerson(personId, year, month, day, PAST_SCHEDULE_DAYS),
                    year, month, day, nowMinutes);
            String scheduleText = pick == null ? null : scheduleLine(pick);

            MemoRepository memoRepo = MemoRepository.getInstance(appContext);
            List<MemoItem> mine = RelayPayloadBuilder.personMemos(personId,
                    memoRepo.getAllForAi(), memoRepo.getAiNotesForAi());
            String newest = mine.isEmpty() ? null : mine.get(0).getContent().trim();
            String memoText = newest;
            boolean isSummary = false;
            String summaryBody = null;
            String fingerprint = null;
            SummaryCache cache = new SummaryCache(appContext);

            if (newest != null && !ScanCardText.memoFitsTwoLines(newest)) {
                RelayPayload payload = RelayPayloadBuilder.buildSummary(personId, mine,
                        PeopleRepository.getInstance(appContext).getAll(),
                        ElderProfile.getName(appContext));
                fingerprint = SummaryCache.fingerprint(mine.size(),
                        mine.get(0).getCreatedAtMillis(), payload.memos);
                String cached = cache.read(personId, fingerprint);
                if (cached != null) {
                    memoText = cached;
                    isSummary = true;
                } else if (!payload.memos.isEmpty()) {
                    summaryBody = payload.toSummaryJson();
                }
            }

            String finalMemoText = memoText;
            boolean finalIsSummary = isSummary;
            runOnUiThread(() -> {
                if (isDestroyed()) {
                    return;
                }
                showScheduleCard(scheduleText);
                showMemoCard(finalMemoText, finalIsSummary);
            });

            RelaySummarizer summarizer = new RelaySummarizer();
            if (summaryBody != null && summarizer.isConfigured()) {
                String finalFingerprint = fingerprint;
                summarizer.summarize(summaryBody, new RelaySummarizer.Callback() {
                    @Override
                    public void onSuccess(String summary) {
                        cache.write(personId, finalFingerprint, summary);
                        runOnUiThread(() -> {
                            if (!isDestroyed()) {
                                showMemoCard(summary, true);
                            }
                        });
                    }

                    @Override
                    public void onFailure() {
                        // 조용히 가장 최근 메모를 그대로 둠 (안내 창 없음)
                    }
                });
            }
        });
    }

    private String scheduleLine(ScanCardText.Pick pick) {
        ScheduleItem s = pick.item;
        String[] weekdays = getResources().getStringArray(R.array.weekday_short);
        String weekday = weekdays[ScanCardText.weekdayIndex(s.getYear(), s.getMonth(), s.getDay())];
        String period = getString(s.getStartHour() < 12
                ? R.string.calendar_period_am : R.string.calendar_period_pm);
        return getString(pick.past ? R.string.scan_card_schedule_past : R.string.scan_card_schedule,
                s.getMonth(), s.getDay(), weekday, period, ScanCardText.hour12(s.getStartHour()),
                s.getStartMinute(), ScanCardText.titleWithPlace(s.getTitle(), s.getPlace()));
    }

    private void showScheduleCard(String text) {
        if (text == null) {
            return;
        }
        ((TextView) findViewById(R.id.txt_calendar)).setText(text);
        findViewById(R.id.card_calendar).setVisibility(View.VISIBLE);
    }

    private void showMemoCard(String text, boolean summary) {
        if (text == null) {
            return;
        }
        TextView memo = findViewById(R.id.txt_memo);
        memo.setMaxLines(summary ? 3 : 2);
        memo.setText(text);
        findViewById(R.id.card_memo).setVisibility(View.VISIBLE);
    }

    private String buildSpeechText() {
        StringBuilder sb = new StringBuilder(result.getDisplayName());
        appendCardText(sb, R.id.card_calendar, R.id.txt_calendar);
        appendCardText(sb, R.id.card_memo, R.id.txt_memo);
        return sb.toString();
    }

    private void appendCardText(StringBuilder sb, int cardId, int textId) {
        if (findViewById(cardId).getVisibility() != View.VISIBLE) {
            return;
        }
        String text = ((TextView) findViewById(textId)).getText().toString();
        if (text.isEmpty() || text.equals(getString(R.string.scan_card_loading))
                || text.equals(getString(R.string.scan_card_error))) {
            return;
        }
        sb.append(". ").append(text);
    }

    private void showWarning() {
        findViewById(R.id.group_complete).setVisibility(View.GONE);
        findViewById(R.id.group_warning).setVisibility(View.VISIBLE);

        ScanResult.FailureReason reason = result.getFailureReason();
        ((TextView) findViewById(R.id.txt_warning_title)).setText(titleRes(reason));
        ((TextView) findViewById(R.id.txt_warning_subtitle)).setText(subtitleRes(reason));
        TextView guidance = findViewById(R.id.txt_guidance);
        guidance.setText(Html.fromHtml(getString(guidanceRes(reason)), Html.FROM_HTML_MODE_LEGACY));

        findViewById(R.id.btn_sound_warning).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ttsSpeaker.toggle(SPEECH_ID, guidance.getText().toString());
            }
        });

        boolean canRegister = reason == ScanResult.FailureReason.UNSURE
                || reason == ScanResult.FailureReason.UNREGISTERED
                || reason == ScanResult.FailureReason.NOBODY_REGISTERED;
        View register = findViewById(R.id.btn_register_new);
        register.setVisibility(canRegister ? View.VISIBLE : View.GONE);
        register.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(ScanResultActivity.this, FamilyRegisterActivity.class));
            }
        });

        View openNote = findViewById(R.id.btn_open_unreadable);
        boolean unreadable = reason == ScanResult.FailureReason.UNREADABLE;
        openNote.setVisibility(unreadable ? View.VISIBLE : View.GONE);
        openNote.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUnreadablePerson();
            }
        });
        findViewById(R.id.btn_retake_warning).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
    }

    private void openUnreadablePerson() {
        List<FamilyDirectory.Entry> people = new ArrayList<>();
        for (String id : result.getUnreadablePersonIds()) {
            FamilyDirectory.Entry entry = FamilyDirectory.getById(this, id);
            if (entry != null) {
                people.add(entry);
            }
        }
        if (people.isEmpty()) {
            Toast.makeText(this, R.string.scan_result_person_gone, Toast.LENGTH_SHORT).show();
            return;
        }
        if (people.size() == 1) {
            startActivity(MemoDetailActivity.newIntent(this, people.get(0).getId()));
            return;
        }
        String[] names = new String[people.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = people.get(i).getDisplayName();
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.scan_unreadable_pick)
                .setItems(names, (dialog, which) ->
                        startActivity(MemoDetailActivity.newIntent(this, people.get(which).getId())))
                .setNegativeButton(R.string.btn_dialog_cancel, null)
                .show();
    }

    private int titleRes(ScanResult.FailureReason reason) {
        switch (reason) {
            case UNREGISTERED:
                return R.string.scan_warning_title_unregistered;
            case NOBODY_REGISTERED:
                return R.string.scan_warning_title_nobody;
            case UNREADABLE:
                return R.string.scan_warning_title_unreadable;
            default:
                return R.string.scan_warning_title;
        }
    }

    private int subtitleRes(ScanResult.FailureReason reason) {
        switch (reason) {
            case NO_FACE:
                return R.string.scan_warning_sub_no_face;
            case MULTIPLE_FACES:
                return R.string.scan_warning_sub_multiple;
            case UNSURE:
                return R.string.scan_warning_sub_unsure;
            case UNREGISTERED:
                return R.string.scan_warning_sub_unregistered;
            case NOBODY_REGISTERED:
                return R.string.scan_warning_sub_nobody;
            case UNREADABLE:
                return R.string.scan_warning_sub_unreadable;
            default:
                return R.string.scan_warning_subtitle;
        }
    }

    private int guidanceRes(ScanResult.FailureReason reason) {
        switch (reason) {
            case NO_FACE:
                return R.string.scan_warning_no_face;
            case MULTIPLE_FACES:
                return R.string.scan_warning_multiple_faces;
            case TOO_DARK:
                return R.string.scan_warning_too_dark;
            case TOO_SMALL:
                return R.string.scan_warning_too_small;
            case UNREGISTERED:
                return R.string.scan_warning_unregistered;
            case NOBODY_REGISTERED:
                return R.string.scan_warning_nobody;
            case UNREADABLE:
                return R.string.scan_warning_unreadable;
            default:
                return R.string.scan_warning_unsure;
        }
    }

    private void showPhoto(ImageView view) {
        String path = result.getPhotoPath();
        Bitmap bitmap = path == null ? null : loadPhoto(path);
        if (bitmap != null) {
            view.setImageBitmap(bitmap);
        } else {
            byte[] jpeg = result.getThumbnail();
            Bitmap thumb = jpeg == null ? null : BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
            if (thumb != null) {
                view.setImageBitmap(thumb);
            } else {
                view.setImageResource(R.drawable.ic_person_default);
            }
        }
    }

    private Bitmap loadPhoto(String path) {
        try {
            return BitmapUtils.loadUpright(this, Uri.fromFile(new File(path)));
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (ttsSpeaker != null) {
            ttsSpeaker.stop();
        }
    }

    @Override
    protected void onDestroy() {
        if (ttsSpeaker != null) {
            ttsSpeaker.shutdown();
        }
        if (executor != null) {
            executor.shutdown();
        }
        if (isFinishing()) {
            deleteTempPhoto();
        }
        super.onDestroy();
    }

    private void deleteTempPhoto() {
        String path = result == null ? null : result.getPhotoPath();
        if (path == null) {
            return;
        }
        try {
            File file = new File(path);
            if (file.getCanonicalPath().startsWith(getCacheDir().getCanonicalPath())) {
                file.delete();
            }
        } catch (IOException e) {
            // 경로를 확인하지 못하면 지우지 않음
        }
    }
}
