package com.example.memory_on;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.common.util.concurrent.ListenableFuture;

import java.nio.ByteBuffer;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

// 보호자가 카메라로 QR을 찍는 화면임. CameraX Preview + ImageAnalysis로 프레임을 받아 ZXing으로 읽고 프레임은 메모리에서만 쓰며 저장하지 않음.
// "memoryon:link:" QR을 읽으면 6자리를 EXTRA_CODE로 돌려주고 닫힘. 읽은 글을 로그에 찍지 않음.
public class QrScanActivity extends AppCompatActivity {

    public static final String EXTRA_CODE = "code";

    private PreviewView previewView;
    private TextView tvGuide;
    private View btnOpenSettings;
    private ProcessCameraProvider cameraProvider;
    private boolean cameraStarting;
    private boolean cameraReady;
    private boolean notOurQrShown;
    private final AtomicBoolean found = new AtomicBoolean(false);
    private final ExecutorService analysisExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<String> requestCameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                } else {
                    showPermissionNeeded();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_qr_scan);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        previewView = findViewById(R.id.preview);
        tvGuide = findViewById(R.id.tv_guide);
        btnOpenSettings = findViewById(R.id.btn_open_settings);
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        btnOpenSettings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
            }
        });

        if (hasCameraPermission()) {
            startCamera();
        } else {
            requestCameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!cameraReady && hasCameraPermission()) {
            startCamera();
        }
    }

    @Override
    protected void onDestroy() {
        if (cameraProvider != null) {
            cameraProvider.unbindAll();
        }
        analysisExecutor.shutdown();
        super.onDestroy();
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void showPermissionNeeded() {
        tvGuide.setText(R.string.qr_scan_permission);
        btnOpenSettings.setVisibility(View.VISIBLE);
    }

    private void startCamera() {
        if (cameraStarting || cameraReady) {
            return;
        }
        cameraStarting = true;
        btnOpenSettings.setVisibility(View.GONE);
        tvGuide.setText(R.string.qr_scan_guide);
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            cameraStarting = false;
            try {
                cameraProvider = future.get();
            } catch (ExecutionException | InterruptedException e) {
                tvGuide.setText(R.string.qr_scan_no_camera);
                return;
            }
            if (isFinishing() || isDestroyed()) {
                return;
            }
            try {
                if (!cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    tvGuide.setText(R.string.qr_scan_no_camera);
                    return;
                }
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(analysisExecutor, this::analyze);
                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis);
                cameraReady = true;
            } catch (Exception e) {
                tvGuide.setText(R.string.qr_scan_no_camera);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void analyze(ImageProxy image) {
        try {
            if (found.get()) {
                return;
            }
            ImageProxy.PlaneProxy plane = image.getPlanes()[0];
            ByteBuffer buffer = plane.getBuffer();
            int width = image.getWidth();
            int height = image.getHeight();
            int rowStride = plane.getRowStride();
            byte[] data = new byte[width * height];
            for (int row = 0; row < height; row++) {
                buffer.position(row * rowStride);
                buffer.get(data, row * width, width);
            }
            String text = QrCodes.decodeLuminance(data, width, height);
            if (text == null) {
                return;
            }
            String code = LinkCode.fromQrText(text);
            if (code == null) {
                runOnUiThread(this::showNotOurQr);
                return;
            }
            if (found.compareAndSet(false, true)) {
                runOnUiThread(() -> {
                    Intent result = new Intent();
                    result.putExtra(EXTRA_CODE, code);
                    setResult(RESULT_OK, result);
                    finish();
                });
            }
        } catch (RuntimeException e) {
            // 프레임 하나를 못 읽어도 다음 프레임에서 다시 함
        } finally {
            image.close();
        }
    }

    private void showNotOurQr() {
        if (!notOurQrShown) {
            notOurQrShown = true;
            tvGuide.setText(R.string.guardian_link_qr_wrong);
        }
    }
}
