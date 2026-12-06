package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 홈 탭임. 인사말은 저장한 성함, "오늘의 일정"은 schedules.db(오늘 일정을 최대 3줄, 지난 일정은 흐리게), "최근 알아 본 사람"은 people.db에서 worker thread로 읽음.
// 썸네일은 암호화를 풀어 화면에만 쓰고 보관하지 않음.
public class HomeFragment extends Fragment {

    private static final int MAX_TODAY_ROWS = 3;

    private ExecutorService executor;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        executor = Executors.newSingleThreadExecutor();
        view.findViewById(R.id.card_camera).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(requireContext(), ScanActivity.class));
            }
        });
        view.findViewById(R.id.card_chat).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(requireContext(), AiChatActivity.class));
            }
        });

        view.findViewById(R.id.btn_recent_scan_view_all).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(requireContext(), RecentScansActivity.class));
            }
        });

        showLargeTextPill(view);
        view.findViewById(R.id.btn_large_text).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                LargeTextMode.setOn(requireContext(), !LargeTextMode.isOn(requireContext()));
                requireActivity().recreate();
            }
        });

        View.OnClickListener openCalendar = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requireActivity()
                    .<BottomNavigationView>findViewById(R.id.bottom_nav)
                    .setSelectedItemId(R.id.nav_calendar);
            }
        };
        view.findViewById(R.id.btn_today_view_calendar).setOnClickListener(openCalendar);
        view.findViewById(R.id.card_today_schedule).setOnClickListener(openCalendar);
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    // 탭은 hide/show라서 다른 탭에서 홈으로 돌아올 때는 onResume이 안 불림. 그때도 지금 시각으로 다시 그림
    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            refresh();
        }
    }

    private void refresh() {
        View root = getView();
        if (root != null) {
            showGreeting(root);
        }
        loadHomeData();
    }

    @Override
    public void onDestroyView() {
        if (executor != null) {
            executor.shutdown();
            executor = null;
        }
        super.onDestroyView();
    }

    // 켜짐은 민트 바탕 + 흰 글자/아이콘, 꺼짐은 연한 회색. TalkBack은 스위치로 읽고 켜짐/꺼짐을 말함
    private void showLargeTextPill(View root) {
        Context context = root.getContext();
        boolean on = LargeTextMode.isOn(context);
        View pill = root.findViewById(R.id.btn_large_text);
        TextView label = root.findViewById(R.id.tv_large_text);
        ImageView icon = root.findViewById(R.id.img_large_text);
        int color = context.getColor(on ? R.color.white : R.color.text);
        root.findViewById(R.id.pill_large_text).setBackgroundResource(
                on ? R.drawable.bg_large_text_pill_on : R.drawable.bg_large_text_pill_off);
        label.setTextColor(color);
        icon.setColorFilter(color);
        ViewCompat.setStateDescription(pill, context.getString(
                on ? R.string.home_large_text_on : R.string.home_large_text_off));
        ViewCompat.setAccessibilityDelegate(pill, new AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull View host,
                                                          @NonNull AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Switch");
            }
        });
    }

    private void showGreeting(View root) {
        Context context = root.getContext();
        String name = ElderProfile.getName(context);
        ((TextView) root.findViewById(R.id.tv_greeting_line1)).setText(name == null
                ? context.getString(R.string.home_greeting_neutral)
                : context.getString(R.string.home_greeting_named, name));
    }

    private void loadHomeData() {
        View root = getView();
        if (root == null || executor == null) {
            return;
        }
        Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            PeopleRepository people = PeopleRepository.getInstance(appContext);

            Calendar now = Calendar.getInstance();
            int nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            List<ScheduleItem> todayItems = ScheduleRepository.getInstance(appContext).getItemsFor(
                    now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
            List<ScheduleItem> todayRows = HomeTodayPick.rows(todayItems, nowMinutes, MAX_TODAY_ROWS);
            boolean hasMore = todayItems.size() > todayRows.size();
            List<String> todayPersons = new ArrayList<>();
            for (ScheduleItem item : todayRows) {
                todayPersons.add(personLabel(people, item));
            }

            PeopleRepository.RecentScan scan = people.getLatestScan();
            Bitmap thumb = null;
            if (scan != null) {
                byte[] jpeg = people.getThumbnail(scan.person.getId());
                thumb = jpeg == null ? null : BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
            }
            Bitmap finalThumb = thumb;
            root.post(() -> {
                showToday(root, todayRows, todayPersons, nowMinutes, hasMore);
                showRecentScan(root, scan, finalThumb);
            });
        });
    }

    private static String personLabel(PeopleRepository people, ScheduleItem item) {
        if (item.getPersonId() != null) {
            FamilyPerson person = people.getById(item.getPersonId());
            if (person != null) {
                return person.getDisplayName();
            }
        }
        String typed = item.getPersonName();
        return typed == null || typed.trim().isEmpty() ? null : typed.trim();
    }

    private void showToday(View root, List<ScheduleItem> items, List<String> persons, int nowMinutes,
                           boolean hasMore) {
        Context context = root.getContext();
        LinearLayout rows = root.findViewById(R.id.list_today_rows);
        rows.removeAllViews();
        root.findViewById(R.id.tv_today_empty).setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.tv_today_more).setVisibility(hasMore ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(context);
        int gap = Math.round(12 * context.getResources().getDisplayMetrics().density);
        for (int i = 0; i < items.size(); i++) {
            ScheduleItem item = items.get(i);
            String person = persons.get(i);
            boolean past = HomeTodayPick.isPast(item, nowMinutes);
            View row = inflater.inflate(R.layout.item_home_today, rows, false);
            if (i > 0) {
                ((LinearLayout.LayoutParams) row.getLayoutParams()).topMargin = gap;
            }
            int hour = item.getStartHour();
            TextView period = row.findViewById(R.id.tv_today_period);
            TextView time = row.findViewById(R.id.tv_today_time);
            TextView title = row.findViewById(R.id.tv_today_title);
            TextView personText = row.findViewById(R.id.tv_today_person);
            period.setText(hour < 12 ? R.string.calendar_period_am : R.string.calendar_period_pm);
            time.setText(context.getString(
                    R.string.calendar_time_format, hour % 12 == 0 ? 12 : hour % 12, item.getStartMinute()));
            title.setText(item.getTitle());
            if (person == null) {
                personText.setVisibility(View.GONE);
            } else {
                personText.setText(person);
            }
            if (past) {
                row.findViewById(R.id.layout_today_badge).setBackgroundResource(R.drawable.bg_time_badge_gray);
                int gray = context.getColor(R.color.gray);
                period.setTextColor(gray);
                time.setTextColor(gray);
                title.setTextColor(gray);
                personText.setTextColor(gray);
            }
            rows.addView(row);
        }
    }

    private void showRecentScan(View root, PeopleRepository.RecentScan scan, Bitmap thumb) {
        View header = root.findViewById(R.id.layout_recent_scan_header);
        View card = root.findViewById(R.id.card_recent_scan);
        if (scan == null) {
            header.setVisibility(View.GONE);
            card.setVisibility(View.GONE);
            return;
        }
        ((TextView) root.findViewById(R.id.tv_recent_scan_name)).setText(scan.person.getDisplayName());
        ((TextView) root.findViewById(R.id.tv_recent_scan)).setText(
                RecentScanTime.whenText(root.getContext(), scan.seenAtMillis));        ImageView photo = root.findViewById(R.id.img_recent_scan_person);
        if (thumb != null) {
            photo.setImageBitmap(thumb);
        } else {
            photo.setImageResource(R.drawable.ic_person_default);
        }
        String personId = scan.person.getId();
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(
                    MemoDetailActivity.newIntent(root.getContext(), personId));
            }
        });
        header.setVisibility(View.VISIBLE);
        card.setVisibility(View.VISIBLE);
    }

}
