package com.example.memory_on;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 보호자가 어르신과 연결하는 화면임. 카메라로 QR 찍기(QrScanActivity), 받은 QR 사진 불러오기(사진 선택기), 번호 직접 입력 중 하나로 6자리를 얻어 서버에 냄.
// 사진은 Uri로만 읽고 저장하지 않음. 코드와 QR 글을 로그에 찍지 않음.
public class GuardianLinkActivity extends AppCompatActivity {

    private EditText inputCode;
    private View progress;
    private View btnScan;
    private View btnPick;
    private View btnLink;
    private final ExecutorService decodeExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<Intent> scanLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    redeem(result.getData().getStringExtra(QrScanActivity.EXTRA_CODE));
                }
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickLauncher = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    readQrFromPhoto(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_guardian_link);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        inputCode = findViewById(R.id.input_code);
        progress = findViewById(R.id.progress);
        btnScan = findViewById(R.id.btn_scan);
        btnPick = findViewById(R.id.btn_pick);
        btnLink = findViewById(R.id.btn_link);

        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goBack();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                goBack();
            }
        });
        btnScan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                scanLauncher.launch(new Intent(GuardianLinkActivity.this, QrScanActivity.class));
            }
        });
        btnPick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickLauncher.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                    .build());
            }
        });
        btnLink.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                redeem(inputCode.getText().toString().trim());
            }
        });
    }

    private void goBack() {
        if (isTaskRoot()) {
            startActivity(new Intent(this, OnboardingActivity.class));
        }
        finish();
    }

    @Override
    protected void onDestroy() {
        decodeExecutor.shutdown();
        super.onDestroy();
    }

    private void readQrFromPhoto(Uri uri) {
        setBusy(true);
        decodeExecutor.execute(() -> {
            String code = null;
            int errorRes = 0;
            try {
                Bitmap bitmap = BitmapUtils.loadUpright(this, uri);
                String text = QrCodes.decode(bitmap);
                bitmap.recycle();
                if (text == null) {
                    errorRes = R.string.guardian_link_qr_none;
                } else {
                    code = LinkCode.fromQrText(text);
                    if (code == null) {
                        errorRes = R.string.guardian_link_qr_wrong;
                    }
                }
            } catch (IOException | RuntimeException e) {
                errorRes = R.string.guardian_link_photo_error;
            }
            String foundCode = code;
            int error = errorRes;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (foundCode != null) {
                    redeem(foundCode);
                } else {
                    setBusy(false);
                    showMessage(getString(error));
                }
            });
        });
    }

    private void redeem(String code) {
        if (!LinkCode.isValid(code)) {
            showMessage(getString(R.string.link_error_code_format));
            return;
        }
        JSONObject body = new JSONObject();
        try {
            body.put("code", code);
        } catch (JSONException e) {
            showMessage(getString(R.string.relay_error_server));
            return;
        }
        setBusy(true);
        RelayApi.call(this, "POST", "/api/link/redeem", body, new RelayApi.Callback() {
            @Override
            public void onSuccess(JSONObject result) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Intent intent = new Intent(GuardianLinkActivity.this, GuardianHomeActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                intent.putExtra(GuardianHomeActivity.EXTRA_JUST_LINKED, true);
                startActivity(intent);
                finish();
            }

            @Override
            public void onError(String errorCode, String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusy(false);
                showMessage(message);
            }
        });
    }

    private void showMessage(String message) {
        AppSnackbar.show(findViewById(android.R.id.content), message, R.string.btn_ok);
    }

    private void setBusy(boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        btnScan.setEnabled(!busy);
        btnPick.setEnabled(!busy);
        btnLink.setEnabled(!busy);
    }
}
