package com.example.memory_on;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.util.Size;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraInfoUnavailableException;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.core.TorchState;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 누구예요 촬영 화면임: CameraX로 뒷면 카메라 미리보기, 조명(torch), 촬영, 인식 pipeline(FaceCropper -> FaceEmbedder -> FaceMatcher)을 돌림.
// 촬영한 사진은 getCacheDir()에 임시 파일로만 두고 (공유 저장소/갤러리에는 쓰지 않음) 이름을 말하는 결과일 때만 ScanResultActivity에 넘김. 나머지는 분석이 끝나면 바로 지움.
// "사진에서 찾기"로 고른 갤러리 사진은 Uri로 읽기만 하고 복사하지 않음 (임시 파일 없음, 결과 화면에는 등록 썸네일이 보임). 이름을 말하는 결과는 촬영과 똑같이 알아본 기록(scan_log)에 남음.
// pipeline은 worker thread 하나에서만 돌림 (FaceEmbedder가 thread-safe가 아님). embedding은 여기서만 풀고 기준 벡터를 보관하지 않음.
// 이름, 점수, embedding을 로그에 찍지 않음.
public class ScanActivity extends AppCompatActivity {
    private static final String TAG = "ScanActivity";

    private static final int PREVIEW_TOP_DP = 53;
    private static final int PANEL_OVERLAP_DP = 11;
    private static final long STALE_PHOTO_MS = 60 * 60 * 1000L;
    private static final Size CAPTURE_TARGET_SIZE = new Size(1280, 960);

    private View topBar;
    private PreviewView previewView;
    private View cameraUnavailable;
    private TextView txtCameraUnavailable;
    private View btnOpenSettings;
    private ImageView btnFlash;
    private View shutter;
    private View analyzing;

    private ProcessCameraProvider cameraProvider;
    private Camera camera;
    private ImageCapture imageCapture;
    private boolean cameraStarting = false;
    private boolean cameraReady = false;
    private boolean capturing = false;
    private File pendingPhoto;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private PeopleRepository people;
    private FaceCropper cropper;
    private FaceEmbedder embedder;
    private final UnsureStreak streak = new UnsureStreak();

    private final ActivityResultLauncher<String> requestCameraPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                } else {
                    showCameraUnavailable(R.string.scan_camera_denied, true);
                }
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickPhoto =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    onPhotoPicked(uri);
                }
            });

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LargeTextMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_scan);
        topBar = findViewById(R.id.top_bar);
        previewView = findViewById(R.id.preview_view);
        cameraUnavailable = findViewById(R.id.layout_camera_unavailable);
        txtCameraUnavailable = findViewById(R.id.txt_camera_unavailable);
        btnOpenSettings = findViewById(R.id.btn_open_settings);
        btnFlash = findViewById(R.id.btn_flash);
        shutter = findViewById(R.id.btn_shoot);
        analyzing = findViewById(R.id.layout_analyzing);
        people = PeopleRepository.getInstance(this);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            applyTopInset(systemBars.top);
            v.setPadding(systemBars.left, 0, systemBars.right, 0);
            findViewById(R.id.bottom_panel).setPadding(0, 0, 0, systemBars.bottom);
            return insets;
        });

        findViewById(R.id.bottom_panel).addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                applyBottomMargin(b - t - dp(PANEL_OVERLAP_DP)));
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        btnFlash.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleFlash();
            }
        });
        findViewById(R.id.btn_guide).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(ScanActivity.this)
                    .setTitle(R.string.scan_guide_title)
                    .setMessage(R.string.scan_guide_tips)
                    .setPositiveButton(R.string.btn_ok, null)
                    .show();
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
        setUpShutter();

        deleteStalePhotos();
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
        if (pendingPhoto == null) {
            setCapturing(false);
        }
    }

    @Override
    protected void onDestroy() {
        deletePendingPhoto();
        executor.execute(() -> {
            if (cropper != null) {
                cropper.close();
            }
            if (embedder != null) {
                embedder.close();
            }
        });
        executor.shutdown();
        super.onDestroy();
    }

    private void applyTopInset(int statusBarHeight) {
        topBar.setPadding(0, statusBarHeight, 0, topBar.getPaddingBottom());
        int top = statusBarHeight + dp(PREVIEW_TOP_DP);
        setTopMargin(previewView, top);
        setTopMargin(cameraUnavailable, top);
        setTopMargin(analyzing, top);
    }

    private void applyBottomMargin(int bottom) {
        for (View view : new View[]{previewView, cameraUnavailable, analyzing}) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
            if (lp.bottomMargin != bottom) {
                lp.bottomMargin = bottom;
                view.setLayoutParams(lp);
            }
        }
    }

    private void setTopMargin(View view, int top) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
        lp.topMargin = top;
        view.setLayoutParams(lp);
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void startCamera() {
        if (cameraStarting) {
            return;
        }
        cameraStarting = true;
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                cameraProvider = future.get();
            } catch (ExecutionException | InterruptedException e) {
                Log.e(TAG, "Could not get camera provider", e);
                cameraStarting = false;
                showCameraUnavailable(R.string.scan_camera_unavailable, false);
                return;
            }
            if (!hasBackCamera()) {
                cameraStarting = false;
                showCameraUnavailable(R.string.scan_camera_unavailable, false);
                return;
            }
            bindCamera();
        }, ContextCompat.getMainExecutor(this));
    }

    private boolean hasBackCamera() {
        try {
            return cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA);
        } catch (CameraInfoUnavailableException e) {
            return false;
        }
    }

    private void bindCamera() {
        Preview preview = new Preview.Builder().build();
        preview.setSurfaceProvider(previewView.getSurfaceProvider());

        imageCapture = new ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setResolutionSelector(new ResolutionSelector.Builder()
                        .setResolutionStrategy(new ResolutionStrategy(CAPTURE_TARGET_SIZE,
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                        .build())
                .build();

        try {
            cameraProvider.unbindAll();
            camera = cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA,
                    preview, imageCapture);
        } catch (IllegalArgumentException | IllegalStateException e) {
            Log.e(TAG, "Could not bind camera", e);
            cameraStarting = false;
            showCameraUnavailable(R.string.scan_camera_unavailable, false);
            return;
        }
        camera.getCameraInfo().getTorchState().observe(this,
                state -> updateFlashButton(state == TorchState.ON));
        cameraUnavailable.setVisibility(View.GONE);
        cameraReady = true;
        cameraStarting = false;
    }

    private void showCameraUnavailable(int messageRes, boolean showSettings) {
        cameraReady = false;
        txtCameraUnavailable.setText(messageRes);
        btnOpenSettings.setVisibility(showSettings ? View.VISIBLE : View.GONE);
        cameraUnavailable.setVisibility(View.VISIBLE);
    }

    private void toggleFlash() {
        if (camera == null) {
            return;
        }
        if (!camera.getCameraInfo().hasFlashUnit()) {
            Toast.makeText(this, R.string.scan_flash_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        boolean on = camera.getCameraInfo().getTorchState().getValue() == TorchState.ON;
        ListenableFuture<Void> result = camera.getCameraControl().enableTorch(!on);
        result.addListener(() -> {
            try {
                result.get();
            } catch (ExecutionException | CancellationException e) {
                Log.w(TAG, "Could not change torch: " + e.getClass().getSimpleName());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void updateFlashButton(boolean on) {
        btnFlash.setImageResource(on ? R.drawable.ic_flash_on : R.drawable.ic_flash);
        btnFlash.setContentDescription(getString(
                on ? R.string.cd_scan_flash_on : R.string.cd_scan_flash_off));
    }

    private void setUpShutter() {
        shutter.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                takePhoto();
            }
        });
        findViewById(R.id.btn_gallery).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!capturing) {
                    pickPhoto.launch(new PickVisualMediaRequest.Builder()
                            .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                            .build());
                }
            }
        });
    }

    private void onPhotoPicked(Uri uri) {
        if (isFinishing() || isDestroyed() || capturing) {
            return;
        }
        setCapturing(true);
        setAnalyzing(true);
        executor.execute(() -> analyze(uri, null));
    }

    private void takePhoto() {
        if (!cameraReady || capturing || imageCapture == null) {
            return;
        }
        File file;
        try {
            file = File.createTempFile("scan_", ".jpg", getCacheDir());
        } catch (IOException e) {
            Log.e(TAG, "Could not create temp file", e);
            Toast.makeText(this, R.string.scan_capture_error, Toast.LENGTH_SHORT).show();
            return;
        }
        pendingPhoto = file;
        setCapturing(true);
        imageCapture.takePicture(new ImageCapture.OutputFileOptions.Builder(file).build(),
                ContextCompat.getMainExecutor(this), new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onImageSaved(@NonNull ImageCapture.OutputFileResults results) {
                        onPhotoSaved();
                    }

                    @Override
                    public void onError(@NonNull ImageCaptureException e) {
                        Log.e(TAG, "Capture failed, code " + e.getImageCaptureError());
                        deletePendingPhoto();
                        setCapturing(false);
                        Toast.makeText(ScanActivity.this, R.string.scan_capture_error,
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void onPhotoSaved() {
        if (isFinishing() || isDestroyed() || pendingPhoto == null) {
            deletePendingPhoto();
            return;
        }
        File photo = pendingPhoto;
        setAnalyzing(true);
        executor.execute(() -> analyze(Uri.fromFile(photo), photo));
    }

    private void analyze(Uri source, File photo) {
        Bitmap bitmap;
        try {
            bitmap = BitmapUtils.loadUpright(this, source);
        } catch (IOException e) {
            Log.e(TAG, "Could not load photo: " + e.getClass().getSimpleName());
            runOnUiThread(() -> showError(R.string.error_analysis));
            return;
        }
        PeopleRepository.Centroids centroids;
        try {
            centroids = people.loadCentroids();
        } catch (IllegalStateException e) {
            Log.e(TAG, "Could not load people: " + e.getClass().getSimpleName());
            runOnUiThread(() -> showError(R.string.error_storage));
            return;
        }
        MatchResult match;
        try {
            match = identify(bitmap, centroids);
        } catch (IOException | IllegalStateException | ExecutionException e) {
            Log.e(TAG, "Analysis failed: " + e.getClass().getSimpleName());
            runOnUiThread(() -> showError(R.string.error_analysis));
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            runOnUiThread(() -> showError(R.string.error_analysis));
            return;
        }
        ScanResult recognized = null;
        if (match.type == MatchResult.Type.MATCH) {
            recognized = buildRecognized(match.bestName, photo, match.bestScore);
            if (recognized == null) {
                match = MatchResult.of(MatchResult.Type.UNSURE);
            } else {
                people.recordScan(match.bestName, System.currentTimeMillis());
            }
        }
        MatchResult finalMatch = match;
        ScanResult finalRecognized = recognized;
        List<String> unreadableIds = new ArrayList<>(centroids.notComparableIds);
        runOnUiThread(() -> showResult(photo, finalMatch, finalRecognized, unreadableIds));
    }

    private ScanResult buildRecognized(String personId, File photo, float score) {
        FamilyPerson person = people.getById(personId);
        if (person == null) {
            return null;
        }
        Integer birthYear = people.getBirthYear(personId);
        int age = birthYear == null ? 0
                : PersonRules.ageFromBirthYear(birthYear, Calendar.getInstance().get(Calendar.YEAR));
        int similarityPercent = Math.round(score * 100f);
        return ScanResult.recognizedPerson(personId, person.getDisplayName(), age, similarityPercent,
                people.getThumbnail(personId), photo == null ? null : photo.getPath());
    }

    private MatchResult identify(Bitmap bitmap, PeopleRepository.Centroids centroids)
            throws IOException, ExecutionException, InterruptedException {
        if (cropper == null) {
            cropper = new FaceCropper();
        }
        if (embedder == null) {
            embedder = new FaceEmbedder(this);
        }
        FaceCropper.Result face = cropper.detectAndCrop(bitmap);
        if (face.faceCount == 0) {
            return MatchResult.of(MatchResult.Type.NO_FACE);
        }
        if (face.faceCount > 1) {
            return MatchResult.of(MatchResult.Type.MULTIPLE_FACES);
        }
        if (centroids.byPersonId.isEmpty()) {
            boolean unreadable = centroids.unreadable + centroids.outdated > 0;
            return MatchResult.of(unreadable ? MatchResult.Type.REGISTRATION_UNREADABLE
                    : MatchResult.Type.NOBODY_REGISTERED);
        }
        if (face.landmarksMissing) {
            return MatchResult.of(MatchResult.Type.UNSURE);
        }
        return FaceMatcher.match(embedder.embed(face.face), centroids.byPersonId);
    }

    private void showResult(File photo, MatchResult match, ScanResult recognized,
                            List<String> unreadableIds) {
        if (isFinishing() || isDestroyed()) {
            deletePendingPhoto();
            return;
        }
        ScanResult result = toScanResult(match, recognized, unreadableIds);
        if (result.getStatus() == ScanResult.Status.RECOGNIZED) {
            pendingPhoto = null;
        } else {
            deletePendingPhoto();
        }
        setAnalyzing(false);
        startActivity(ScanResultActivity.newIntent(this, result));
    }

    private ScanResult toScanResult(MatchResult match, ScanResult recognized,
                                    List<String> unreadableIds) {
        switch (match.type) {
            case MATCH:
                streak.onMatch();
                return recognized;
            case UNSURE:
                return ScanResult.notRecognized(streak.onUnsure()
                        ? ScanResult.FailureReason.UNREGISTERED
                        : ScanResult.FailureReason.UNSURE);
            case NO_FACE:
                return ScanResult.notRecognized(ScanResult.FailureReason.NO_FACE);
            case MULTIPLE_FACES:
                return ScanResult.notRecognized(ScanResult.FailureReason.MULTIPLE_FACES);
            case REGISTRATION_UNREADABLE:
                return ScanResult.unreadable(unreadableIds);
            default:
                return ScanResult.notRecognized(ScanResult.FailureReason.NOBODY_REGISTERED);
        }
    }

    private void showError(int messageRes) {
        deletePendingPhoto();
        setAnalyzing(false);
        setCapturing(false);
        if (!isFinishing() && !isDestroyed()) {
            Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show();
        }
    }

    private void setAnalyzing(boolean value) {
        analyzing.setVisibility(value ? View.VISIBLE : View.GONE);
    }

    private void setCapturing(boolean value) {
        capturing = value;
        shutter.setAlpha(value ? 0.5f : 1f);
        findViewById(R.id.btn_gallery).setAlpha(value ? 0.5f : 1f);
    }

    private void deletePendingPhoto() {
        if (pendingPhoto != null) {
            pendingPhoto.delete();
            pendingPhoto = null;
        }
    }

    private void deleteStalePhotos() {
        File[] files = getCacheDir().listFiles();
        if (files == null) {
            return;
        }
        long limit = System.currentTimeMillis() - STALE_PHOTO_MS;
        for (File file : files) {
            String name = file.getName();
            if (name.startsWith("scan_") && name.endsWith(".jpg") && file.lastModified() < limit) {
                file.delete();
            }
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
