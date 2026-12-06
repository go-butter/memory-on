package com.example.memory_on;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 홈 "최근 알아 본 사람"의 전체 보기 화면임. people.db scan_log(최대 10줄)에서 사람마다 가장 최근 한 줄만 worker thread로 읽어 보여 줌.
// 썸네일은 암호화를 풀어 화면에만 쓰고 보관하지 않음. 기기 밖으로 나가는 것은 없음.
public class RecentScansActivity extends AppCompatActivity {

    private ExecutorService executor;
    private LinearLayout list;
    private TextView empty;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LargeTextMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_recent_scans);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
        list = findViewById(R.id.list_recent_scans);
        empty = findViewById(R.id.tv_recent_scans_empty);
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        executor = Executors.newSingleThreadExecutor();
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    @Override
    protected void onDestroy() {
        if (executor != null) {
            executor.shutdown();
            executor = null;
        }
        super.onDestroy();
    }

    private void load() {
        Context appContext = getApplicationContext();
        executor.execute(() -> {
            PeopleRepository people = PeopleRepository.getInstance(appContext);
            List<PeopleRepository.RecentScan> scans = people.getRecentScansByPerson();
            List<Bitmap> thumbs = new ArrayList<>();
            for (PeopleRepository.RecentScan scan : scans) {
                byte[] jpeg = people.getThumbnail(scan.person.getId());
                thumbs.add(jpeg == null ? null : BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length));
            }
            list.post(() -> show(scans, thumbs));
        });
    }

    private void show(List<PeopleRepository.RecentScan> scans, List<Bitmap> thumbs) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        list.removeAllViews();
        empty.setVisibility(scans.isEmpty() ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < scans.size(); i++) {
            PeopleRepository.RecentScan scan = scans.get(i);
            View row = inflater.inflate(R.layout.item_recent_scan, list, false);
            String name = scan.person.getDisplayName();
            String when = RecentScanTime.whenText(this, scan.seenAtMillis);
            ((TextView) row.findViewById(R.id.tv_item_name)).setText(name);
            ((TextView) row.findViewById(R.id.tv_item_when)).setText(when);
            row.setContentDescription(getString(R.string.cd_recent_scan_row, name, when));
            ImageView photo = row.findViewById(R.id.img_item_person);
            Bitmap thumb = thumbs.get(i);
            if (thumb != null) {
                photo.setImageBitmap(thumb);
            }
            final String personId = scan.person.getId();
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(MemoDetailActivity.newIntent(RecentScansActivity.this, personId));
                }
            });
            list.addView(row);
        }
    }
}
