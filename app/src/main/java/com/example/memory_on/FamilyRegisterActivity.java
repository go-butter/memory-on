package com.example.memory_on;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.content.Context;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import java.util.Calendar;
import java.util.List;

// 가족 등록 화면임: 이름, 관계(호칭), 나이, 정면 사진(4장 이상, 시스템 사진 선택기라 권한 없음), 기억 노트를 받아 people.db에 저장하고 등록한 가족을 지울 수 있음.
// 고른 사진의 결과는 RegisterPhotosFragment에 보임. 상태와 사진 처리는 RegisterViewModel이 맡고 이 화면은 보여 주기만 함.
// 얼굴 이미지, embedding, 이름, 호칭을 로그에 찍지 않음.
public class FamilyRegisterActivity extends AppCompatActivity {

    private static final float POPUP_DIM = 0.2f;
    private static final String PAGE_TAG = "photo_page";
    private static final int SCROLL_MARGIN_DP = 120;

    private RegisterViewModel viewModel;

    private ScrollView scroll;
    private ImageView imgPreview;
    private TextView btnSave;
    private TextView btnPickPhoto;
    private EditText editName;
    private EditText editRelation;
    private EditText editAge;
    private EditText editAiMemo;
    private EditText editSecretMemo;
    private TextView txtNameNotice;
    private TextView txtHonorificError;
    private TextView txtAgeError;
    private VoiceInputHelper voice;
    private RegisterViewModel.PhotoItem replaceTarget;

    private int slotsLeft = RegisterViewModel.MAX_PHOTOS;
    private final ActivityResultLauncher<PickVisualMediaRequest> pickPhotos =
            registerForActivityResult(
                    new ActivityResultContracts.PickMultipleVisualMedia(RegisterViewModel.MAX_PHOTOS) {
                        @NonNull
                        @Override
                        public Intent createIntent(@NonNull Context context, @NonNull PickVisualMediaRequest input) {
                            Intent intent = super.createIntent(context, input);
                            if (MediaStore.ACTION_PICK_IMAGES.equals(intent.getAction())) {
                                intent.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, Math.max(2, slotsLeft));
                            }
                            return intent;
                        }
                    },
                    uris -> {
                        if (!uris.isEmpty()) {
                            viewModel.addPhotos(this, uris);
                            openPhotoPage();
                        }
                    });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickOnePhoto =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    viewModel.addPhotos(this, java.util.Collections.singletonList(uri));
                    openPhotoPage();
                }
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickReplacement =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null && replaceTarget != null) {
                    viewModel.replacePhoto(this, replaceTarget, uri);
                }
                replaceTarget = null;
            });

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LargeTextMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_family_register);
        scroll = findViewById(R.id.layout_root);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right,
                    Math.max(systemBars.bottom, ime.bottom));
            if (ime.bottom > 0) {
                scrollToFocused();
            }
            return insets;
        });

        imgPreview = findViewById(R.id.img_person_preview);
        btnSave = findViewById(R.id.btn_save);
        btnPickPhoto = findViewById(R.id.btn_pick_photo);
        editName = findViewById(R.id.edit_name);
        editRelation = findViewById(R.id.edit_relation);
        editAge = findViewById(R.id.edit_age);
        editAiMemo = findViewById(R.id.edit_ai_memo);
        editSecretMemo = findViewById(R.id.edit_secret_memo);
        txtNameNotice = findViewById(R.id.txt_name_notice);
        txtHonorificError = findViewById(R.id.txt_honorific_error);
        txtAgeError = findViewById(R.id.txt_age_error);

        viewModel = new ViewModelProvider(this).get(RegisterViewModel.class);

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateForm();
            }
        };
        editName.addTextChangedListener(watcher);
        editRelation.addTextChangedListener(watcher);
        editAge.addTextChangedListener(watcher);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.voice_overlay), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        voice = new VoiceInputHelper(this, R.string.register_relation_voice_confirm, new VoiceInputHelper.Callback() {
            @Override
            public void onConfirm(String text) {
                editRelation.setText(text);
                editRelation.setSelection(editRelation.getText().length());
            }

            @Override
            public boolean canConfirm(String text) {
                return !text.trim().isEmpty();
            }

            @Override
            public void onProblem(int messageResId) {
                focusRelation();
            }
        });

        View.OnFocusChangeListener scrollOnFocus = (v, hasFocus) -> {
            if (hasFocus) {
                v.postDelayed(this::scrollToFocused, 300);
            }
        };
        editName.setOnFocusChangeListener(scrollOnFocus);
        editRelation.setOnFocusChangeListener(scrollOnFocus);
        editAge.setOnFocusChangeListener(scrollOnFocus);
        editAiMemo.setOnFocusChangeListener(scrollOnFocus);
        editSecretMemo.setOnFocusChangeListener(scrollOnFocus);

        findViewById(R.id.btn_cancel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onExitRequested();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                onExitRequested();
            }
        });
        btnPickPhoto.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPhoto();
            }
        });
        findViewById(R.id.btn_camera).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (viewModel.getPhotos().isEmpty()) {
                    pickPhoto();
                } else {
                    openPhotoPage();
                }
            }
        });
        findViewById(R.id.btn_relation_list).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRelationList();
            }
        });
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });

        viewModel.setListener(this::render);
        viewModel.loadPeople(this);
        render();
    }

    @Override
    protected void onStop() {
        super.onStop();
        voice.close();
    }

    @Override
    protected void onDestroy() {
        voice.destroy();
        viewModel.setListener(null);
        super.onDestroy();
    }

    private void scrollToFocused() {
        View focus = getCurrentFocus();
        if (focus == null || scroll == null || !(focus instanceof EditText)) {
            return;
        }
        Rect rect = new Rect();
        focus.getDrawingRect(rect);
        scroll.offsetDescendantRectToMyCoords(focus, rect);
        int margin = Math.round(SCROLL_MARGIN_DP * getResources().getDisplayMetrics().density);
        scroll.smoothScrollTo(0, Math.max(0, rect.top - margin));
    }

    private void onExitRequested() {
        if (viewModel.isBusy()) {
            return;
        }
        boolean hasInput = !viewModel.getPhotos().isEmpty()
                || !editName.getText().toString().trim().isEmpty()
                || !editRelation.getText().toString().trim().isEmpty()
                || !editAge.getText().toString().trim().isEmpty()
                || !editAiMemo.getText().toString().trim().isEmpty()
                || !editSecretMemo.getText().toString().trim().isEmpty();
        if (!hasInput) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.memo_popup_exit_title)
                .setMessage(R.string.memo_popup_exit_msg)
                .setPositiveButton(R.string.memo_popup_exit, (d, which) -> finish())
                .setNegativeButton(R.string.memo_popup_keep, null)
                .show();
    }

    private void pickPhoto() {
        if (viewModel.isBusy() || viewModel.acceptedCount() >= RegisterViewModel.MAX_PHOTOS) {
            return;
        }
        if (viewModel.isGuideShown()) {
            launchPicker();
        } else {
            showGuidePopup();
        }
    }

    public void replacePhoto(RegisterViewModel.PhotoItem item) {
        if (viewModel.isBusy()) {
            return;
        }
        replaceTarget = item;
        pickReplacement.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    private void launchPicker() {
        slotsLeft = RegisterViewModel.MAX_PHOTOS - viewModel.acceptedCount();
        PickVisualMediaRequest request = new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build();
        if (slotsLeft <= 1) {
            pickOnePhoto.launch(request);
        } else {
            pickPhotos.launch(request);
        }
    }

    private void showGuidePopup() {
        viewModel.setGuideShown(true);
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_register_guide, null);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(content).create();
        content.findViewById(R.id.btn_popup_primary).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                launchPicker();
            }
        });
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(POPUP_DIM);
        }
        dialog.show();
    }

    private void openPhotoPage() {
        if (getSupportFragmentManager().findFragmentByTag(PAGE_TAG) != null) {
            return;
        }
        getSupportFragmentManager().beginTransaction()
                .add(R.id.photo_page_container, new RegisterPhotosFragment(), PAGE_TAG)
                .addToBackStack(PAGE_TAG)
                .commit();
    }

    public void closePhotoPage() {
        getSupportFragmentManager().popBackStack();
    }

    private String currentRelation() {
        return editRelation.getText().toString().trim();
    }

    private void showRelationList() {
        String[] options = getResources().getStringArray(R.array.register_relation_options);
        String[] items = new String[options.length + 2];
        System.arraycopy(options, 0, items, 0, options.length);
        items[options.length] = getString(R.string.register_relation_custom);
        items[options.length + 1] = getString(R.string.register_relation_voice);
        new AlertDialog.Builder(this)
                .setItems(items, (dialog, which) -> {
                    if (which < options.length) {
                        editRelation.setText(options[which]);
                        editRelation.setSelection(editRelation.getText().length());
                    } else if (which == options.length) {
                        focusRelation();
                    } else {
                        voice.start();
                    }
                })
                .show();
    }

    private void focusRelation() {
        editRelation.requestFocus();
        editRelation.setSelection(editRelation.getText().length());
        editRelation.postDelayed(() -> {
            if (!isFinishing() && !isDestroyed()) {
                WindowCompat.getInsetsController(getWindow(), editRelation).show(WindowInsetsCompat.Type.ime());
            }
        }, 200);
    }

    private int parseAge() {
        String text = editAge.getText().toString().trim();
        if (text.isEmpty()) {
            return 0;
        }
        try {
            int age = Integer.parseInt(text);
            return age >= 1 && age <= 120 ? age : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void updateForm() {
        String name = editName.getText().toString();

        boolean nameTaken = PersonRules.isNameTaken(name, viewModel.existingNames());
        setNotice(txtNameNotice, nameTaken
                ? getString(R.string.register_name_taken, name.trim()) : null);

        String relation = currentRelation();
        boolean honorificTaken = PersonRules.isHonorificTaken(relation, viewModel.existingHonorifics());
        setNotice(txtHonorificError, honorificTaken
                ? getString(R.string.register_honorific_taken, relation, Josa.iga(relation)) : null);

        boolean ageInvalid = parseAge() < 0;
        txtAgeError.setVisibility(ageInvalid ? View.VISIBLE : View.GONE);

        btnSave.setEnabled(!viewModel.isBusy());
        btnSave.setAlpha(viewModel.isBusy() ? 0.4f : 1f);
    }

    public void showSnackbar(String message) {
        AppSnackbar.show(findViewById(android.R.id.content), message, R.string.register_dialog_ok);
    }

    private static void setNotice(TextView view, String text) {
        if (text == null) {
            view.setVisibility(View.GONE);
        } else {
            view.setText(text);
            view.setVisibility(View.VISIBLE);
        }
    }

    private void save() {
        if (viewModel.isBusy()) {
            return;
        }
        int accepted = viewModel.acceptedCount();
        if (accepted < RegisterViewModel.MIN_PHOTOS) {
            showSnackbar(getString(R.string.register_need_photos, accepted));
            return;
        }
        if (editName.getText().toString().trim().isEmpty()) {
            showSnackbar(getString(R.string.register_need_name));
            return;
        }
        String relation = currentRelation();
        if (relation.isEmpty()) {
            showSnackbar(getString(R.string.register_need_relation));
            return;
        }
        if (PersonRules.isHonorificTaken(relation, viewModel.existingHonorifics()) || parseAge() < 0) {
            return;
        }
        int age = parseAge();
        Integer birthYear = age > 0
                ? PersonRules.birthYearFromAge(age, Calendar.getInstance().get(Calendar.YEAR)) : null;
        viewModel.save(this, editName.getText().toString().trim(), relation, relation, birthYear,
                editAiMemo.getText().toString(), editSecretMemo.getText().toString());
    }

    private void render() {
        boolean busy = viewModel.isBusy();
        int accepted = viewModel.acceptedCount();

        boolean full = accepted >= RegisterViewModel.MAX_PHOTOS;
        btnPickPhoto.setText(accepted == 0 ? R.string.register_btn_pick_photo : R.string.register_btn_add_photo);
        btnPickPhoto.setEnabled(!full);
        btnPickPhoto.setAlpha(busy || full ? 0.4f : 1f);

        showPreview(viewModel.getPreviewThumbnail());
        updateForm();
        showSaveResult();
        Fragment page = getSupportFragmentManager().findFragmentByTag(PAGE_TAG);
        if (page instanceof RegisterPhotosFragment) {
            ((RegisterPhotosFragment) page).refresh();
        }
    }

    private void showPreview(byte[] jpeg) {
        Bitmap bitmap = jpeg == null ? null : BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (bitmap != null) {
            imgPreview.setImageBitmap(bitmap);
        } else {
            imgPreview.setImageResource(R.drawable.ic_reg_person_default);
        }
    }

    private void showSaveResult() {
        int result = viewModel.getSaveResult();
        if (result == RegisterViewModel.SAVE_NONE) {
            return;
        }
        viewModel.clearStatus();
        if (result == RegisterViewModel.SAVE_OK) {
            finish();
        } else if (result == RegisterViewModel.SAVE_OK_NOTE_FAILED) {
            Toast.makeText(getApplicationContext(), R.string.register_saved_note_failed, Toast.LENGTH_LONG).show();
            finish();
        } else {
            showSnackbar(getString(R.string.register_save_failed));
        }
    }
}
