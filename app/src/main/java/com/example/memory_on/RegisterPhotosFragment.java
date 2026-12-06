package com.example.memory_on;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import java.util.List;

// 가족 등록의 사진 페이지임. FamilyRegisterActivity와 같은 RegisterViewModel을 같이 쓰고 고른 사진을 세로 목록으로 보임: 받아들인 사진은 "완료" + 삭제, 거절한 사진은 이유 + 재등록.
// 줄의 썸네일은 ViewModel이 메모리에 가진 작은 bitmap이고 파일로 쓰지 않음.
public class RegisterPhotosFragment extends Fragment {

    private RegisterViewModel viewModel;
    private LinearLayout listRows;
    private View txtEmpty;
    private View txtBusy;
    private TextView txtTitle;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_register_photos, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(RegisterViewModel.class);
        listRows = view.findViewById(R.id.list_photo_rows);
        txtEmpty = view.findViewById(R.id.txt_page_empty);
        txtBusy = view.findViewById(R.id.txt_page_busy);
        txtTitle = view.findViewById(R.id.txt_page_title);

        View root = view.findViewById(R.id.page_root);
        int start = root.getPaddingLeft();
        int top = root.getPaddingTop();
        int end = root.getPaddingRight();
        int bottom = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(start + bars.left, top + bars.top, end + bars.right, bottom + bars.bottom);
            return insets;
        });

        view.findViewById(R.id.btn_page_done).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tryClose();
            }
        });
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        tryClose();
                    }
                });
        refresh();
    }

    private void tryClose() {
        FamilyRegisterActivity activity = (FamilyRegisterActivity) requireActivity();
        if (viewModel.hasRejected()) {
            activity.showSnackbar(getString(R.string.register_page_unchecked));
        } else {
            activity.closePhotoPage();
        }
    }

    public void refresh() {
        if (getView() == null) {
            return;
        }
        boolean busy = viewModel.isBusy();
        txtBusy.setVisibility(busy ? View.VISIBLE : View.GONE);
        int accepted = viewModel.acceptedCount();
        txtTitle.setText(getString(R.string.register_page_title_count, accepted));

        listRows.removeAllViews();
        List<RegisterViewModel.PhotoItem> photos = viewModel.getPhotos();
        txtEmpty.setVisibility(photos.isEmpty() && !busy ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < photos.size(); i++) {
            final RegisterViewModel.PhotoItem item = photos.get(i);
            View row = inflater.inflate(R.layout.item_register_photo, listRows, false);
            ImageView preview = row.findViewById(R.id.img_photo_preview);
            if (item.preview != null) {
                preview.setImageBitmap(item.preview);
            }
            ((TextView) row.findViewById(R.id.text_photo_title))
                    .setText(getString(R.string.register_photo_title, i + 1));
            TextView status = row.findViewById(R.id.text_photo_status);
            View repick = row.findViewById(R.id.btn_photo_repick);
            final int index = i;
            if (item.accepted) {
                status.setText(R.string.register_photo_done);
                status.setTextColor(requireContext().getColor(R.color.dark_mint));
            } else {
                status.setText(item.reasonRes);
                status.setTextColor(requireContext().getColor(R.color.main_pink));
                repick.setVisibility(View.VISIBLE);
                repick.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        ((FamilyRegisterActivity) requireActivity()).replacePhoto(item);
                    }
                });
            }
            View remove = row.findViewById(R.id.btn_photo_remove);
            if (item.accepted) {
                remove.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        viewModel.removePhoto(index);
                    }
                });
            } else {
                remove.setVisibility(View.GONE);
            }
            listRows.addView(row);
        }
    }
}
