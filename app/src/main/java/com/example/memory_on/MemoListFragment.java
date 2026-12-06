package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 메모 탭임. 등록된 사람 목록(FamilyDirectory)과 사람마다 가장 최근 AI 메모 한 줄(MemoRepository)을 보여 줌.
// DB는 background thread 하나에서만 읽음.
public class MemoListFragment extends Fragment {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int requestId = 0;

    private LinearLayout peopleList;
    private View cardPeople;
    private View txtEmpty;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_memo_list, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        peopleList = view.findViewById(R.id.list_people);
        cardPeople = view.findViewById(R.id.card_people);
        txtEmpty = view.findViewById(R.id.txt_empty);
        view.findViewById(R.id.btn_add_person).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(requireContext(), FamilyRegisterActivity.class));
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        loadLatestMemos();
        SyncManager.addListener(onSynced);
    }

    @Override
    public void onPause() {
        super.onPause();
        SyncManager.removeListener(onSynced);
    }

    private final Runnable onSynced = () -> {
        if (isAdded() && getView() != null) {
            loadLatestMemos();
        }
    };

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }

    private void loadLatestMemos() {
        int request = ++requestId;
        MemoRepository repository = MemoRepository.getInstance(requireContext());
        Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            FamilyDirectory.refresh(appContext);
            Map<String, MemoItem> latest = repository.getLatestPerPerson();
            mainHandler.post(() -> {
                if (!isAdded() || getView() == null || request != requestId) {
                    return;
                }
                showPeople(latest);
            });
        });
    }

    private void showPeople(Map<String, MemoItem> latest) {
        peopleList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        List<FamilyDirectory.Entry> people = FamilyDirectory.getMemoPeople(requireContext());
        cardPeople.setVisibility(people.isEmpty() ? View.GONE : View.VISIBLE);
        txtEmpty.setVisibility(people.isEmpty() ? View.VISIBLE : View.GONE);
        for (int i = 0; i < people.size(); i++) {
            if (i > 0) {
                inflater.inflate(R.layout.view_memo_divider, peopleList, true);
            }
            addRow(inflater, people.get(i), latest.get(people.get(i).getId()));
        }
    }

    private void addRow(LayoutInflater inflater, FamilyDirectory.Entry person, MemoItem latestMemo) {
        View row = inflater.inflate(R.layout.item_memo_person, peopleList, false);
        FamilyDirectory.bindPhoto(requireContext(), person, row.findViewById(R.id.img_photo));
        ((TextView) row.findViewById(R.id.text_name)).setText(person.getDisplayName());
        TextView memoText = row.findViewById(R.id.text_latest_memo);
        if (latestMemo == null) {
            memoText.setText(R.string.memo_list_no_memo);
        } else {
            memoText.setText(latestMemo.isSecretOnly()
                    ? getString(R.string.memo_secret_only) : latestMemo.getContent());
        }
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(
                    MemoDetailActivity.newIntent(requireContext(), person.getId()));
            }
        });
        peopleList.addView(row);
    }
}
