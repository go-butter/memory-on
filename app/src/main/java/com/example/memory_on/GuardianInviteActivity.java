package com.example.memory_on;

import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

// 어르신이 보호자를 연결하는 화면임. QR과 같은 6자리 번호를 보여 주고, QR 이미지를 공유 시트로 보내고, 연결된 보호자 목록과 연결 끊기를 함. 코드는 24시간, 한 번만 쓸 수 있음 (서버가 지킴).
// 공유용 QR 이미지는 앱 cache 디렉터리에만 쓰고 FileProvider로 내줌: 갤러리/공유 저장소에 안 씀. 공유가 끝나 돌아오거나 화면이 닫히면 지움.
// 코드와 QR 글을 로그에 찍지 않음.
public class GuardianInviteActivity extends AppCompatActivity {

    private static final int QR_SIZE_PX = 512;
    private static final String SHARE_DIR = "share_qr";

    private ImageView imgQr;
    private TextView tvStatus;
    private TextView tvCode;
    private TextView tvExpires;
    private View btnShare;
    private View btnRenew;
    private LinearLayout listLinked;
    private TextView tvLinkedEmpty;

    private Bitmap qrBitmap;
    private String currentCode;
    private File sharedFile;

    private final ActivityResultLauncher<Intent> shareLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> deleteSharedFile());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_guardian_invite);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        imgQr = findViewById(R.id.img_qr);
        tvStatus = findViewById(R.id.tv_status);
        tvCode = findViewById(R.id.tv_code);
        tvExpires = findViewById(R.id.tv_expires);
        btnShare = findViewById(R.id.btn_share);
        btnRenew = findViewById(R.id.btn_renew);
        listLinked = findViewById(R.id.list_linked);
        tvLinkedEmpty = findViewById(R.id.tv_linked_empty);

        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        btnShare.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                share();
            }
        });
        btnRenew.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadCode(false);
            }
        });

        clearShareDir();
        loadCode(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadLinks();
    }

    @Override
    protected void onDestroy() {
        deleteSharedFile();
        super.onDestroy();
    }

    private void loadCode(boolean reuse) {
        tvStatus.setText(R.string.invite_loading);
        tvStatus.setVisibility(View.VISIBLE);
        btnRenew.setEnabled(false);
        JSONObject body = new JSONObject();
        try {
            body.put("reuse", reuse);
        } catch (JSONException e) {
            showError(getString(R.string.relay_error_server));
            return;
        }
        RelayApi.call(this, "POST", "/api/link/code", body, new RelayApi.Callback() {
            @Override
            public void onSuccess(JSONObject result) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                showCode(result.optString("code"), result.optLong("expiresAtMs"));
            }

            @Override
            public void onError(String errorCode, String message) {
                showError(message);
            }
        });
    }

    private void showCode(String code, long expiresAtMs) {
        if (!LinkCode.isValid(code)) {
            showError(getString(R.string.relay_error_server));
            return;
        }
        try {
            qrBitmap = QrCodes.encode(LinkCode.toQrText(code), QR_SIZE_PX);
        } catch (com.google.zxing.WriterException e) {
            showError(getString(R.string.invite_qr_error));
            return;
        }
        currentCode = code;
        imgQr.setImageBitmap(qrBitmap);
        imgQr.setVisibility(View.VISIBLE);
        tvStatus.setVisibility(View.GONE);
        tvCode.setText(LinkCode.display(code));
        String until = new SimpleDateFormat("M월 d일 a h시 mm분", Locale.KOREA).format(new Date(expiresAtMs));
        tvExpires.setText(getString(R.string.invite_expires, until));
        btnShare.setVisibility(View.VISIBLE);
        btnRenew.setVisibility(View.VISIBLE);
        btnRenew.setEnabled(true);
    }

    private void showError(String message) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        tvStatus.setVisibility(View.GONE);
        btnRenew.setVisibility(View.VISIBLE);
        btnRenew.setEnabled(true);
        AppSnackbar.show(findViewById(android.R.id.content), message, R.string.btn_ok);
    }

    private void loadLinks() {
        RelayApi.call(this, "GET", "/api/links", null, new RelayApi.Callback() {
            @Override
            public void onSuccess(JSONObject result) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                LinkedRows.show(GuardianInviteActivity.this, listLinked, tvLinkedEmpty,
                        result.optJSONArray("links") != null ? result.optJSONArray("links") : new org.json.JSONArray(),
                        R.string.invite_linked_row,
                        linkId -> LinkedRows.confirmUnlink(GuardianInviteActivity.this, linkId,
                                GuardianInviteActivity.this::loadLinks));
            }

            @Override
            public void onError(String errorCode, String message) {
                // 코드 쪽에서 이미 같은 오류를 보여 줌. 목록만 비워 둠
            }
        });
    }

    private void share() {
        if (qrBitmap == null || currentCode == null) {
            return;
        }
        try {
            File dir = new File(getCacheDir(), SHARE_DIR);
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IOException("mkdirs failed");
            }
            File file = new File(dir, "link_qr.png");
            try (FileOutputStream out = new FileOutputStream(file)) {
                qrBitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            sharedFile = file;
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.putExtra(Intent.EXTRA_TEXT, getString(R.string.invite_share_text, LinkCode.display(currentCode)));
            send.setClipData(ClipData.newRawUri("", uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            shareLauncher.launch(Intent.createChooser(send, getString(R.string.invite_share_chooser)));
        } catch (IOException | IllegalArgumentException e) {
            deleteSharedFile();
            AppSnackbar.show(findViewById(android.R.id.content), getString(R.string.invite_qr_error), R.string.btn_ok);
        }
    }

    private void deleteSharedFile() {
        if (sharedFile != null) {
            sharedFile.delete();
            sharedFile = null;
        }
    }

    private void clearShareDir() {
        File[] files = new File(getCacheDir(), SHARE_DIR).listFiles();
        if (files != null) {
            for (File f : files) {
                f.delete();
            }
        }
    }
}
