package cl.farus.farusfly;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.hardware.usb.UsbAccessory;
import android.hardware.usb.UsbManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import dji.common.camera.ResolutionAndFrameRate;
import dji.common.camera.SettingsDefinitions;
import dji.common.error.DJIError;
import dji.common.flightcontroller.FlightControllerState;
import dji.sdk.camera.Camera;
import dji.sdk.flightcontroller.FlightController;
import dji.sdk.media.DownloadListener;
import dji.sdk.media.FileListStateListener;
import dji.sdk.media.MediaFile;
import dji.sdk.media.MediaManager;
import dji.sdk.products.Aircraft;
import dji.sdk.base.BaseProduct;
import dji.sdk.sdkmanager.DJISDKManager;
import java.util.Locale;

/** DJI Fly-inspired landscape camera screen. Preview and recording only; no flight commands. */
public final class DjiFlyActivity extends Activity {
    private static final int DJI_PERMISSION = 201;
    private static final int VIDEO_MIC_PERMISSION = 202;
    private static final int PICK_VERTICAL_SOURCE = 203;
    private static final String USB_PERMISSION = "cl.farus.farusfly.USB_PERMISSION";
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private UsbManager usbManager;
    private DjiDiagnostics diagnostics;
    private DjiConnection djiConnection;
    private DjiVideoPreview djiVideo;
    private FlightClipRecorder clipRecorder;
    private VisualObstacleGuard visualGuard;
    private TextureView preview;
    private ObstacleOverlayView obstacleOverlay;
    private PortraitCropMaskView cropMaskView;
    private TextView linkBadge, cameraBadge, statusLine, recordStatus, frameHint;
    private TextView connectButton, cameraButton, aiButton, recordButton, shareButton, frameModeButton;
    private boolean portraitComposition = true;
    private boolean djiConnected;
    private boolean cameraActive;
    private boolean aiActive;
    private boolean usbPermissionPending;
    private Uri lastVideo;
    private Uri lastDjiVideo;
    private TextView sdRecordButton, sdRecordStatus, mediaDownloadButton, verticalButton;
    private boolean sdRecording;
    private boolean cameraCommandPending;
    private boolean mediaBusy;
    private boolean mediaRefreshStarted;
    private MediaManager mediaStateManager;
    private FileListStateListener mediaFileListListener;
    private AlertDialog mediaProgressDialog;
    private TextView mediaProgressMessage;
    private Runnable mediaListTimeout;
    private volatile int lastMediaDownloadPercent = -1;

    private final BroadcastReceiver usbPermissionReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!USB_PERMISSION.equals(intent.getAction()) || !usbPermissionPending) return;
            usbPermissionPending = false;
            UsbAccessory accessory = findDjiAccessory();
            if (accessory == null) {
                setStatus("El control se desconectó del USB. Vuelve a conectar el cable.");
            } else if (usbManager.hasPermission(accessory)) {
                connectDji();
            } else {
                setStatus("Android no concedió acceso USB. Pulsa CONECTAR y elige Permitir.");
            }
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String previousInterruption = null;
        try {
            diagnostics = new DjiDiagnostics(this);
            previousInterruption = diagnostics.previousInterruption();
            diagnostics.record("inicio de pantalla DJI Fly " + BuildConfig.VERSION_NAME);
            createFlightScreen(savedInstanceState, previousInterruption);
        } catch (Throwable failure) {
            showStartupFallback(failure);
        }
    }

    private void createFlightScreen(Bundle savedInstanceState, String previousInterruption) {
        portraitComposition = savedInstanceState == null
                || savedInstanceState.getBoolean("farusfly_portrait_composition", true);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        preview = new TextureView(this);
        root.addView(preview, new FrameLayout.LayoutParams(-1, -1));

        obstacleOverlay = new ObstacleOverlayView(this);
        obstacleOverlay.setVisibility(View.GONE);
        root.addView(obstacleOverlay, new FrameLayout.LayoutParams(-1, -1));

        cropMaskView = new PortraitCropMaskView(this);
        root.addView(cropMaskView, new FrameLayout.LayoutParams(-1, -1));

        ReticleView reticle = new ReticleView(this);
        FrameLayout.LayoutParams reticleParams = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER);
        root.addView(reticle, reticleParams);

        buildTopBar(root);
        buildLeftControls(root);
        buildRightControls(root);
        buildBottomBar(root);
        updateFrameModeUi();
        setContentView(root);
        hideSystemBars();

        if (previousInterruption != null) setStatus("Diagnóstico del inicio anterior: " + previousInterruption);

        usbManager = getSystemService(UsbManager.class);
        ContextCompat.registerReceiver(this, usbPermissionReceiver, new IntentFilter(USB_PERMISSION),
                ContextCompat.RECEIVER_NOT_EXPORTED);

        djiVideo = new DjiVideoPreview(this, preview, message -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            cameraBadge.setText(message.contains("directo") ? "● VIDEO EN DIRECTO" : "◌ CÁMARA");
            cameraBadge.setTextColor(message.contains("directo") ? MINT : WHITE);
            setStatus(message);
        }), diagnostics::record);

        clipRecorder = new FlightClipRecorder(this, preview, djiVideo::hasRecentFrame,
                (message, result) -> {
                    if (isDestroyed()) return;
                    recordStatus.setText(message);
                    boolean recording = clipRecorder.isRecording();
                    recordButton.setText(recording ? "■  DETENER" : recordButtonLabel());
                    recordButton.setTextColor(recording ? WHITE : 0xFFFF7777);
                    recordButton.setEnabled(!clipRecorder.isFinishing());
                    frameModeButton.setEnabled(!clipRecorder.isBusy());
                    if (result != null) {
                        lastVideo = result;
                        shareButton.setVisibility(View.VISIBLE);
                    }
                });

        visualGuard = new VisualObstacleGuard(preview, obstacleOverlay, djiVideo::hasRecentFrame,
                (message, alert) -> runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    setStatus(message);
                    setPill(aiButton, alert ? "IA · ALERTA" : aiActive ? "IA · ACTIVA" : "IA · PAUSADA",
                            alert ? 0xFFFF6B6B : aiActive ? MINT : MUTED);
                }));

        djiConnection = new DjiConnection(this,
                message -> runOnUiThread(() -> { if (!isDestroyed()) updateLink(message); }),
                connected -> runOnUiThread(() -> {
                    if (isDestroyed() || djiConnected == connected) return;
                    djiConnected = connected;
                    setPill(linkBadge, connected ? "● MINI 2 CONECTADO" : "○ SIN CONEXIÓN",
                            connected ? MINT : 0xFFFFC266);
                    connectButton.setText(connected ? "✓  CONECTADO" : "↔  CONECTAR");
                    if (connected) {
                        cameraActive = true;
                        djiVideo.setProductConnected(true);
                        djiVideo.start();
                        cameraButton.setText("◉  VISTA ACTIVA");
                    } else {
                        cameraActive = false;
                        if (clipRecorder != null) clipRecorder.stop();
                        if (visualGuard != null) visualGuard.stop();
                        aiActive = false;
                        obstacleOverlay.setVisibility(View.GONE);
                        djiVideo.setProductConnected(false);
                        cameraButton.setText("◉  ACTIVAR VISTA");
                    }
                    diagnostics.record(connected ? "Mini 2 conectado; cámara iniciada"
                            : "desconexión del Mini 2");
                }), diagnostics::record);

        connectButton.setOnClickListener(view -> connectDji());
        cameraButton.setOnClickListener(view -> toggleCamera());
        aiButton.setOnClickListener(view -> toggleAi());
        sdRecordButton.setOnClickListener(view -> toggleSdRecording());
        mediaDownloadButton.setOnClickListener(view -> browseSdVideos());
        verticalButton.setOnClickListener(view -> createVerticalVideo());
        recordButton.setOnClickListener(view -> toggleVideoRecording());
        shareButton.setOnClickListener(view -> shareVideo());

        handleUsbAttachment(getIntent());
    }

    private void showStartupFallback(Throwable failure) {
        LinearLayout fallback = new LinearLayout(this);
        fallback.setOrientation(LinearLayout.VERTICAL);
        fallback.setGravity(Gravity.CENTER);
        fallback.setPadding(dp(28), dp(24), dp(28), dp(24));
        fallback.setBackgroundColor(0xFF0C232B);

        TextView title = text("FarusFly no pudo abrir la pantalla de vuelo", 22, WHITE, true);
        title.setGravity(Gravity.CENTER);
        fallback.addView(title, spaced(0, 0, 0, dp(14)));

        StackTraceElement[] frames = failure.getStackTrace();
        String location = frames.length == 0 ? "" : frames[0].getClassName() + "." + frames[0].getMethodName();
        TextView detail = text("Error: " + failure.getClass().getSimpleName()
                + (location.isEmpty() ? "" : "\nPunto: " + location)
                + "\nSe guardó este diagnóstico. Puedes entrar a la pantalla anterior desde aquí.",
                14, MUTED, false);
        detail.setGravity(Gravity.CENTER);
        fallback.addView(detail, spaced(0, 0, 0, dp(18)));

        TextView previousScreen = actionChip("ABRIR PANTALLA ANTERIOR", MINT);
        previousScreen.setOnClickListener(view -> {
            startActivity(new Intent(this, MainActivity.class));
            finish();
        });
        fallback.addView(previousScreen, spaced(0, 0, 0, 0));

        setContentView(fallback);
        try { hideSystemBars(); } catch (RuntimeException ignored) { }
        if (diagnostics != null) diagnostics.record("pantalla de recuperación: " + failure.getClass().getSimpleName());
    }

    private void buildTopBar(FrameLayout root) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(12), dp(7), dp(12), dp(7));
        bar.setBackground(roundRect(0xCC071018, 0, 0));

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        TextView name = text("FARUSFLY", 13, WHITE, true);
        TextView model = text("DJI MINI 2  ·  " + BuildConfig.VERSION_NAME, 10, MUTED, false);
        brand.addView(name);
        brand.addView(model);
        bar.addView(brand, new LinearLayout.LayoutParams(0, -2, 1.2f));

        linkBadge = textPill("○ SIN CONEXIÓN", MUTED);
        bar.addView(linkBadge, spaced(0, 0, dp(8), 0));

        cameraBadge = textPill("◌ CÁMARA EN ESPERA", MUTED);
        bar.addView(cameraBadge, spaced(0, 0, dp(8), 0));

        frameModeButton = actionChip(portraitComposition ? "VISTA NORMAL" : "VISTA 9:16", MINT);
        frameModeButton.setOnClickListener(view -> toggleFrameMode());
        bar.addView(frameModeButton, spaced(0, 0, dp(8), 0));

        TextView studio = actionChip("STUDIO", MINT);
        studio.setOnClickListener(view -> startActivity(new Intent(this, FlightStudioActivity.class)));
        bar.addView(studio, spaced(0, 0, dp(6), 0));

        TextView more = actionChip("CENTRO", WHITE);
        more.setOnClickListener(view -> startActivity(new Intent(this, FlightToolsActivity.class)));
        bar.addView(more);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, dp(56), Gravity.TOP);
        params.setMargins(dp(8), dp(8), dp(8), 0);
        root.addView(bar, params);
    }

    private void buildLeftControls(FrameLayout root) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(6), dp(6), dp(6), dp(6));
        panel.setBackground(roundRect(0xCC071018, dp(12), 0x334E6873));

        connectButton = toolButton("↔", "CONECTAR");
        cameraButton = toolButton("◉", "ACTIVAR VISTA");
        aiButton = toolButton("AI", "IA · PAUSADA");
        panel.addView(connectButton, toolParams());
        panel.addView(cameraButton, toolParams());
        panel.addView(aiButton, toolParams());

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(102), -2,
                Gravity.START | Gravity.CENTER_VERTICAL);
        params.setMargins(dp(10), dp(18), 0, dp(10));
        root.addView(panel, params);
    }

    private void buildRightControls(FrameLayout root) {
        LinearLayout panel = new LinearLayout(this);
        panel.setGravity(Gravity.CENTER);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(7), dp(7), dp(7), dp(7));
        panel.setBackground(roundRect(0xCC071018, dp(12), 0x334E6873));

        TextView djiTitle = text("ORIGINAL EN EL DRON", 9, MINT, true);
        djiTitle.setGravity(Gravity.CENTER);
        panel.addView(djiTitle, spaced(-1, 0, 0, dp(3)));

        sdRecordButton = text("\u25cf  GRABAR DJI\n4K/30 \u00b7 microSD", 10, 0xFFFF7777, true);
        sdRecordButton.setGravity(Gravity.CENTER);
        sdRecordButton.setPadding(dp(5), dp(8), dp(5), dp(8));
        sdRecordButton.setBackground(roundRect(0xFF3A2026, dp(10), 0xFFFF7777));
        panel.addView(sdRecordButton, toolParams());

        sdRecordStatus = text("Nativo DJI \u00b7 horizontal", 8, MUTED, false);
        sdRecordStatus.setGravity(Gravity.CENTER);
        sdRecordStatus.setPadding(dp(2), dp(1), dp(2), dp(4));
        panel.addView(sdRecordStatus, new LinearLayout.LayoutParams(-1, -2));

        mediaDownloadButton = text("VER VIDEOS DJI\nmicroSD \u2192 TEL\u00c9FONO", 9, WHITE, true);
        mediaDownloadButton.setGravity(Gravity.CENTER);
        mediaDownloadButton.setPadding(dp(4), dp(7), dp(4), dp(7));
        mediaDownloadButton.setBackground(roundRect(0xCC1B2A32, dp(9), 0x334E6873));
        panel.addView(mediaDownloadButton, toolParams());

        verticalButton = text("ELEGIR VIDEO\nCREAR 9:16", 9, MINT, true);
        verticalButton.setGravity(Gravity.CENTER);
        verticalButton.setPadding(dp(4), dp(7), dp(4), dp(7));
        verticalButton.setBackground(roundRect(0xCC16342F, dp(9), 0x6673E3C6));
        panel.addView(verticalButton, toolParams());
        String savedDjiUri = getSharedPreferences("farusfly_media", MODE_PRIVATE)
                .getString("last_dji_video_uri", null);
        if (savedDjiUri != null) {
            lastDjiVideo = Uri.parse(savedDjiUri);
            verticalButton.setText("CREAR 9:16\nÚLTIMO VIDEO DJI");
        }

        TextView phoneTitle = text("VISTA DEL TEL\u00c9FONO", 9, MUTED, true);
        phoneTitle.setGravity(Gravity.CENTER);
        phoneTitle.setPadding(0, dp(3), 0, dp(2));
        panel.addView(phoneTitle, new LinearLayout.LayoutParams(-1, -2));

        recordButton = text("\u25cf  GRABAR VISTA\nDEL M\u00d3VIL \u00b7 9:16", 9, 0xFFFF7777, true);
        recordButton.setGravity(Gravity.CENTER);
        recordButton.setPadding(dp(5), dp(8), dp(5), dp(8));
        recordButton.setBackground(roundRect(0xFF3A2026, dp(10), 0xFFFF7777));
        panel.addView(recordButton, toolParams());

        shareButton = text("COMPARTIR VISTA", 9, WHITE, true);
        shareButton.setGravity(Gravity.CENTER);
        shareButton.setPadding(dp(4), dp(7), dp(4), dp(7));
        shareButton.setVisibility(View.GONE);
        panel.addView(shareButton, toolParams());

        recordStatus = text("Vista del m\u00f3vil \u00b7 hasta 24 fps\n4K/30 original en microSD DJI", 8, MUTED, false);
        recordStatus.setGravity(Gravity.CENTER);
        recordStatus.setPadding(dp(2), dp(2), dp(2), 0);
        panel.addView(recordStatus, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(154), -2,
                Gravity.END | Gravity.CENTER_VERTICAL);
        params.setMargins(0, dp(18), dp(8), dp(10));
        root.addView(panel, params);
    }

    private void buildBottomBar(FrameLayout root) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(14), dp(7), dp(14), dp(7));
        bar.setBackground(roundRect(0xCC071018, 0, 0));

        LinearLayout state = new LinearLayout(this);
        state.setOrientation(LinearLayout.VERTICAL);
        statusLine = text("Conecta el mando por USB para iniciar.", 12, WHITE, true);
        frameHint = text("", 10, MUTED, false);
        state.addView(statusLine);
        state.addView(frameHint);
        bar.addView(state, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView gps = text("GPS / ALTITUD / DISTANCIA: —", 10, MUTED, false);
        gps.setGravity(Gravity.CENTER);
        gps.setPadding(dp(8), dp(6), dp(8), dp(6));
        gps.setBackground(roundRect(0x5524323A, dp(8), 0));
        bar.addView(gps);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        params.setMargins(dp(8), 0, dp(8), dp(8));
        root.addView(bar, params);
    }

    private void createVerticalVideo() {
        if (lastDjiVideo == null) {
            pickVerticalSource();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Crear video vertical 9:16")
                .setItems(new String[]{"Usar último video DJI descargado", "Elegir otro video del teléfono"},
                        (dialog, which) -> {
                            if (which == 0) launchVerticalExporter(lastDjiVideo);
                            else pickVerticalSource();
                        })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void pickVerticalSource() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("video/*");
        try {
            startActivityForResult(picker, PICK_VERTICAL_SOURCE);
        } catch (RuntimeException unavailable) {
            setStatus("No se pudo abrir la selección de videos del teléfono.");
        }
    }

    private void launchVerticalExporter(Uri videoUri) {
        Intent intent = new Intent(this, VerticalExportActivity.class);
        intent.putExtra(VerticalExportActivity.EXTRA_VIDEO_URI, videoUri.toString());
        startActivity(intent);
    }

    private void toggleFrameMode() {
        if (clipRecorder != null && clipRecorder.isBusy()) {
            setStatus("Detén y guarda el video antes de cambiar el encuadre.");
            return;
        }
        portraitComposition = !portraitComposition;
        updateFrameModeUi();
        setStatus(portraitComposition
                ? "Encuadre vertical 9:16. Toca VISTA NORMAL para recuperar toda la imagen DJI."
                : "Vista horizontal completa. El control RC-N1 sigue pilotando el Mini 2.");
    }

    private String recordButtonLabel() {
        return "\u25cf  GRABAR VISTA\nDEL M\u00d3VIL \u00b7 " + (portraitComposition ? "9:16" : "16:9");
    }

    private void updateFrameModeUi() {
        if (cropMaskView != null) {
            cropMaskView.setVisibility(portraitComposition ? View.VISIBLE : View.GONE);
        }
        if (frameModeButton != null) {
            frameModeButton.setText(portraitComposition ? "VISTA NORMAL" : "VISTA 9:16");
            frameModeButton.setEnabled(clipRecorder == null || !clipRecorder.isBusy());
        }
        if (recordButton != null && (clipRecorder == null || !clipRecorder.isRecording())) {
            recordButton.setText(recordButtonLabel());
        }
        if (recordStatus != null && (clipRecorder == null || !clipRecorder.isBusy())) {
            recordStatus.setText(portraitComposition
                    ? "Vista del m\u00f3vil 9:16 \u00b7 hasta 24 fps\n4K/30 original en microSD DJI"
                    : "Vista del m\u00f3vil 16:9 \u00b7 hasta 24 fps\n4K/30 original en microSD DJI");
        }
        if (frameHint != null) {
            frameHint.setText(portraitComposition
                    ? "Toca VISTA NORMAL para ver todo el encuadre"
                    : "Vista completa; el RC-N1 mantiene el control manual");
        }
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean("farusfly_portrait_composition", portraitComposition);
        super.onSaveInstanceState(outState);
    }

    private void connectDji() {
        if (usbPermissionPending || djiConnection == null) return;
        diagnostics.record("detección del control USB");
        UsbAccessory accessory = findDjiAccessory();
        if (accessory == null) {
            updateLink("Android no detecta el control DJI por USB. Cierra DJI Fly y vuelve a conectar el cable.");
            return;
        }
        if (!usbManager.hasPermission(accessory)) {
            updateLink("Control DJI detectado. Esperando permiso USB de Android…");
            Intent result = new Intent(USB_PERMISSION).setPackage(getPackageName());
            PendingIntent callback = PendingIntent.getBroadcast(this, 0, result,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT);
            usbPermissionPending = true;
            try {
                usbManager.requestPermission(accessory, callback);
            } catch (RuntimeException error) {
                usbPermissionPending = false;
                callback.cancel();
                updateLink("No se pudo pedir acceso USB: " + error.getClass().getSimpleName());
            }
            return;
        }
        if (hasDjiRegistrationPermissions()) {
            djiConnection.register();
        } else {
            updateLink("Control detectado. Concede ubicación precisa y permiso de teléfono para registrar DJI.");
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.READ_PHONE_STATE}, DJI_PERMISSION);
        }
    }

    private boolean hasDjiRegistrationPermissions() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
    }

    private UsbAccessory findDjiAccessory() {
        UsbAccessory[] accessories = usbManager == null ? null : usbManager.getAccessoryList();
        if (accessories == null) return null;
        for (UsbAccessory accessory : accessories) {
            if ("DJI".equalsIgnoreCase(accessory.getManufacturer())) return accessory;
        }
        return null;
    }

    private void toggleCamera() {
        if (!djiConnected) {
            setStatus("Primero conecta el mando DJI por USB.");
            return;
        }
        cameraActive = !cameraActive;
        if (cameraActive) {
            djiVideo.start();
            cameraButton.setText("◉  VISTA ACTIVA");
            setStatus("Solicitando imagen en directo del Mini 2…");
        } else {
            if (clipRecorder.isRecording()) clipRecorder.stop();
            djiVideo.stop();
            cameraButton.setText("◉  ACTIVAR VISTA");
            setPill(cameraBadge, "◌ CÁMARA PAUSADA", MUTED);
        }
    }

    private void toggleAi() {
        if (!aiActive) {
            if (!djiVideo.hasRecentFrame()) {
                setStatus("Activa la vista y espera la imagen DJI para iniciar las alertas visuales.");
                return;
            }
            aiActive = true;
            obstacleOverlay.setVisibility(View.VISIBLE);
            visualGuard.start();
            setPill(aiButton, "IA · INICIANDO", MINT);
        } else {
            aiActive = false;
            visualGuard.stop();
            obstacleOverlay.setVisibility(View.GONE);
            setPill(aiButton, "IA · PAUSADA", MUTED);
        }
    }

    private void toggleVideoRecording() {
        if (sdRecording || cameraCommandPending || mediaBusy) {
            setStatus("Detén la grabación o transferencia DJI antes de grabar el MP4 local.");
            return;
        }
        if (clipRecorder.isRecording()) {
            clipRecorder.stop();
            return;
        }
        if (clipRecorder.isBusy()) return;
        if (!djiVideo.hasRecentFrame()) {
            setStatus("Activa la vista DJI y espera a ver la imagen en directo antes de grabar.");
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, VIDEO_MIC_PERMISSION);
            return;
        }
        if (portraitComposition) clipRecorder.startPortrait();
        else clipRecorder.start();
    }

    private void toggleSdRecording() {
        if (cameraCommandPending || mediaBusy) return;
        if (sdRecording) {
            stopSdRecording();
            return;
        }
        if (clipRecorder != null && clipRecorder.isBusy()) {
            setStatus("Detén primero la grabación local 9:16.");
            return;
        }
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) {
            setStatus("Conecta el Mini 2 para grabar 4K/30 en la microSD.");
            return;
        }
        Camera camera = aircraft.getCamera();
        if (camera == null) {
            setStatus("La cámara DJI no está disponible.");
            return;
        }
        cameraCommandPending = true;
        updateSdControls();
        try {
            camera.setMode(SettingsDefinitions.CameraMode.RECORD_VIDEO, modeError -> {
                if (modeError != null) {
                    runOnUiThread(() -> completeSdCommand("Cambiar a modo de video", modeError));
                    return;
                }
                camera.setVideoStandard(SettingsDefinitions.VideoStandard.NTSC, standardError -> {
                    if (standardError != null) {
                        runOnUiThread(() -> completeSdCommand("Configurar estándar NTSC para 30 fps", standardError));
                        return;
                    }
                    ResolutionAndFrameRate quality = new ResolutionAndFrameRate(
                            SettingsDefinitions.VideoResolution.RESOLUTION_3840x2160,
                            SettingsDefinitions.VideoFrameRate.FRAME_RATE_30_FPS);
                    camera.setVideoResolutionAndFrameRate(quality, qualityError -> {
                        if (qualityError != null) {
                            runOnUiThread(() -> completeSdCommand("Configurar 4K/30", qualityError));
                            return;
                        }
                        camera.startRecordVideo(recordError -> runOnUiThread(() -> {
                            cameraCommandPending = false;
                            if (recordError == null) {
                                sdRecording = true;
                                sdRecordStatus.setText("Grabando original 4K/30 en microSD DJI");
                                setStatus("Grabación nativa 4K/30 iniciada en la microSD. El encuadre se guarda horizontal.");
                            }
                            updateSdControls();
                            if (recordError != null) showResult("Iniciar grabación 4K/30", recordError);
                        }));
                    });
                });
            });
        } catch (RuntimeException | LinkageError failure) {
            cameraCommandPending = false;
            updateSdControls();
            setStatus("No se pudo iniciar 4K/30: " + failure.getClass().getSimpleName());
        }
    }

    private void stopSdRecording() {
        Aircraft aircraft = connectedAircraft();
        Camera camera = aircraft == null ? null : aircraft.getCamera();
        if (camera == null) {
            setStatus("No hay conexión con la cámara DJI para detener la grabación.");
            return;
        }
        cameraCommandPending = true;
        updateSdControls();
        try {
            camera.stopRecordVideo(error -> runOnUiThread(() -> {
                cameraCommandPending = false;
                if (error == null) {
                    sdRecording = false;
                    sdRecordStatus.setText("Original guardado en microSD · pulsa VER VIDEOS DJI");
                    setStatus("Grabación 4K/30 detenida. Pulsa VER VIDEOS DJI para copiar el original al teléfono.");
                } else {
                    showResult("Detener grabación 4K/30", error);
                }
                updateSdControls();
            }));
        } catch (RuntimeException | LinkageError failure) {
            cameraCommandPending = false;
            updateSdControls();
            setStatus("No se pudo detener la grabación DJI: " + failure.getClass().getSimpleName());
        }
    }

    private void completeSdCommand(String operation, DJIError error) {
        cameraCommandPending = false;
        updateSdControls();
        showResult(operation, error);
    }

    private void updateSdControls() {
        if (sdRecordButton != null) {
            sdRecordButton.setText(cameraCommandPending ? "ESPERANDO DJI"
                    : sdRecording ? "\u25a0  DETENER GRABACI\u00d3N\n4K/30"
                    : "\u25cf  GRABAR DJI\n4K/30 \u00b7 microSD");
            sdRecordButton.setEnabled(!cameraCommandPending && !mediaBusy);
        }
        if (mediaDownloadButton != null) {
            mediaDownloadButton.setEnabled(!cameraCommandPending && !mediaBusy && !sdRecording);
            mediaDownloadButton.setText(mediaBusy ? "LEYENDO / DESCARGANDO\nESPERA DJI…"
                    : "VER VIDEOS DJI\nmicroSD \u2192 TEL\u00c9FONO");
        }
        if (verticalButton != null) {
            verticalButton.setEnabled(!cameraCommandPending && !mediaBusy && !sdRecording);
        }
    }

    private Aircraft connectedAircraft() {
        try {
            BaseProduct product = DJISDKManager.getInstance().getProduct();
            return product instanceof Aircraft && product.isConnected() ? (Aircraft) product : null;
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private boolean isGroundedForMedia(Aircraft aircraft) {
        try {
            FlightController controller = aircraft.getFlightController();
            FlightControllerState state = controller == null ? null : controller.getState();
            if (state == null) {
                setStatus("Espera la telemetría del dron antes de abrir los videos de la microSD.");
                return false;
            }
            if (state.isFlying() || state.areMotorsOn()) {
                setStatus("Descarga bloqueada: hazlo con el Mini 2 en tierra y los motores apagados.");
                return false;
            }
            return true;
        } catch (RuntimeException | LinkageError failure) {
            setStatus("No se pudo verificar que el Mini 2 esté en tierra.");
            return false;
        }
    }

    private void browseSdVideos() {
        if (cameraCommandPending || mediaBusy || sdRecording) {
            showMediaNotice("Grabación en curso", "Detén la grabación antes de leer la microSD DJI.");
            return;
        }
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) {
            showMediaNotice("Mini 2 desconectado",
                    "Conecta el control RC-N1 al teléfono, enciende el Mini 2 y espera el indicador CONECTADO.");
            return;
        }
        if (!isGroundedForMedia(aircraft)) {
            showMediaNotice("MicroSD DJI", "La lectura y descarga están disponibles con el Mini 2 en tierra y los motores apagados.");
            return;
        }
        Camera camera = aircraft.getCamera();
        if (camera == null) {
            showMediaNotice("Cámara DJI no disponible", "El SDK aún no detecta la cámara del Mini 2. Revisa la conexión y vuelve a intentarlo.");
            return;
        }
        try {
            if (!camera.isMediaDownloadModeSupported()) {
                showMediaNotice("Acceso no disponible",
                        "El Mini 2 debe estar conectado por el RC-N1 con DJI Mobile SDK V4.18. El SDK informa que esta cámara no habilita Media Download.");
                return;
            }
        } catch (RuntimeException | LinkageError failure) {
            showMediaNotice("Error DJI", "No se pudo consultar el acceso a la microSD: "
                    + failure.getClass().getSimpleName() + " · " + String.valueOf(failure.getMessage()));
            return;
        }
        MediaManager manager;
        try {
            manager = camera.getMediaManager();
        } catch (RuntimeException | LinkageError failure) {
            showMediaNotice("Error DJI", "No se pudo obtener el administrador de medios: "
                    + failure.getClass().getSimpleName() + " · " + String.valueOf(failure.getMessage()));
            return;
        }
        if (manager == null) {
            showMediaNotice("Administrador DJI no disponible",
                    "La cámara no entregó MediaManager. Cierra DJI Fly, vuelve a conectar el cable USB y reinicia FarusFly.");
            return;
        }

        mediaBusy = true;
        mediaRefreshStarted = false;
        updateSdControls();
        showMediaProgress("Solicitando acceso a la tarjeta del Mini 2…");
        mediaListTimeout = () -> {
            if (mediaBusy && !isDestroyed()) {
                failMediaSession(camera, manager,
                        "El Mini 2 no respondió al leer la microSD en 30 segundos. Verifica que esté encendido y que la tarjeta esté insertada.");
            }
        };
        uiHandler.postDelayed(mediaListTimeout, 30000);
        diagnostics.record("solicitud de acceso microSD DJI");

        try {
            camera.setMode(SettingsDefinitions.CameraMode.MEDIA_DOWNLOAD, modeError -> {
                if (modeError != null) {
                    runOnUiThread(() -> failMediaSession(camera, manager,
                            "DJI rechazó el modo de lectura de microSD: " + safeDjiMessage(modeError)));
                    return;
                }
                runOnUiThread(() -> {
                    if (!mediaBusy || isDestroyed()) return;
                    showMediaProgress("Modo de lectura activado. Comprobando la lista de archivos…");
                    prepareSdVideoList(camera, manager);
                });
            });
        } catch (RuntimeException | LinkageError failure) {
            failMediaSession(camera, manager,
                    "No se pudo cambiar la cámara a modo de lectura: "
                            + failure.getClass().getSimpleName() + " · " + String.valueOf(failure.getMessage()));
        }
    }

    private boolean isSdListBusy(MediaManager.FileListState state) {
        return state == MediaManager.FileListState.SYNCING
                || state == MediaManager.FileListState.DELETING;
    }

    private void prepareSdVideoList(Camera camera, MediaManager manager) {
        if (!mediaBusy || mediaRefreshStarted) return;
        try {
            MediaManager.FileListState state = manager.getSDCardFileListState();
            if (isSdListBusy(state)) {
                showMediaProgress("DJI está sincronizando la microSD. Espera un momento…");
                clearMediaStateListener();
                mediaStateManager = manager;
                mediaFileListListener = new FileListStateListener() {
                    @Override public void onFileListStateChange(MediaManager.FileListState newState) {
                        if (isSdListBusy(newState)) return;
                        uiHandler.post(() -> {
                            if (!mediaBusy || isDestroyed() || mediaStateManager != manager) return;
                            clearMediaStateListener();
                            prepareSdVideoList(camera, manager);
                        });
                    }
                };
                manager.addUpdateStorageLocationListener(SettingsDefinitions.StorageLocation.SDCARD,
                        mediaFileListListener);
                MediaManager.FileListState latest = manager.getSDCardFileListState();
                if (!isSdListBusy(latest)) {
                    mediaFileListListener.onFileListStateChange(latest);
                }
                return;
            }
            refreshSdVideoList(camera, manager);
        } catch (RuntimeException | LinkageError failure) {
            failMediaSession(camera, manager, "No se pudo preparar la lectura de la microSD: "
                    + failure.getClass().getSimpleName() + " · " + String.valueOf(failure.getMessage()));
        }
    }

    private void refreshSdVideoList(Camera camera, MediaManager manager) {
        if (!mediaBusy || mediaRefreshStarted) return;
        mediaRefreshStarted = true;
        clearMediaStateListener();
        showMediaProgress("Leyendo nombres y tamaños desde la microSD…");
        try {
            manager.refreshFileListOfStorageLocation(SettingsDefinitions.StorageLocation.SDCARD, error -> {
                if (error != null) {
                    runOnUiThread(() -> failMediaSession(camera, manager,
                            "DJI no pudo leer la microSD: " + safeDjiMessage(error)));
                    return;
                }
                List<MediaFile> snapshot;
                try {
                    snapshot = manager.getSDCardFileListSnapshot();
                } catch (RuntimeException | LinkageError failure) {
                    runOnUiThread(() -> failMediaSession(camera, manager,
                            "DJI leyó la tarjeta pero no devolvió la lista: "
                                    + failure.getClass().getSimpleName()));
                    return;
                }
                runOnUiThread(() -> showSdVideoList(camera, manager, snapshot));
            });
        } catch (RuntimeException | LinkageError failure) {
            failMediaSession(camera, manager, "Falló el comando de lectura microSD: "
                    + failure.getClass().getSimpleName() + " · " + String.valueOf(failure.getMessage()));
        }
    }

    private void showMediaProgress(String message) {
        if (isFinishing() || isDestroyed()) return;
        if (mediaProgressDialog == null) {
            LinearLayout content = new LinearLayout(this);
            content.setGravity(Gravity.CENTER_VERTICAL);
            content.setOrientation(LinearLayout.HORIZONTAL);
            content.setPadding(dp(22), dp(8), dp(22), dp(8));
            ProgressBar spinner = new ProgressBar(this);
            content.addView(spinner, new LinearLayout.LayoutParams(dp(34), dp(34)));
            mediaProgressMessage = text("", 14, WHITE, false);
            mediaProgressMessage.setPadding(dp(14), 0, 0, 0);
            content.addView(mediaProgressMessage, new LinearLayout.LayoutParams(0, -2, 1f));
            mediaProgressDialog = new AlertDialog.Builder(this)
                    .setTitle("Acceso a microSD DJI")
                    .setView(content)
                    .setCancelable(false)
                    .create();
        }
        mediaProgressMessage.setText(message);
        if (!mediaProgressDialog.isShowing()) mediaProgressDialog.show();
    }

    private void dismissMediaProgress() {
        if (mediaProgressDialog != null && mediaProgressDialog.isShowing()) {
            mediaProgressDialog.dismiss();
        }
    }

    private void showMediaNotice(String title, String message) {
        setStatus(message);
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("ENTENDIDO", null)
                .show();
    }

    private void failMediaSession(Camera camera, MediaManager manager, String message) {
        finishMediaSession(camera, manager, message);
        showMediaNotice("Acceso a la microSD DJI", message);
    }

    private void clearMediaStateListener() {
        MediaManager manager = mediaStateManager;
        FileListStateListener listener = mediaFileListListener;
        mediaStateManager = null;
        mediaFileListListener = null;
        if (manager != null && listener != null) {
            try { manager.removeFileListStateCallback(listener); } catch (RuntimeException | LinkageError ignored) { }
        }
    }

    private void showSdVideoList(Camera camera, MediaManager manager, List<MediaFile> snapshot) {
        cancelMediaListTimeout();
        dismissMediaProgress();
        if (isDestroyed()) {
            finishMediaSession(camera, manager, "Pantalla cerrada.");
            return;
        }
        ArrayList<MediaFile> videos = new ArrayList<>();
        if (snapshot != null) {
            for (MediaFile media : snapshot) {
                if (media != null && (media.getMediaType() == MediaFile.MediaType.MP4
                        || media.getMediaType() == MediaFile.MediaType.MOV)) {
                    videos.add(media);
                }
            }
        }
        Collections.sort(videos, (left, right) -> Long.compare(right.getTimeCreated(), left.getTimeCreated()));
        if (videos.isEmpty()) {
            failMediaSession(camera, manager,
                    snapshot == null
                            ? "DJI no entregó la lista de archivos. Confirma que la tarjeta microSD esté insertada y vuelve a intentarlo."
                            : "La microSD se abrió, pero no hay videos MP4 o MOV. Graba un clip con la cámara DJI y vuelve a leerla.");
            return;
        }
        String[] labels = new String[videos.size()];
        for (int i = 0; i < videos.size(); i++) {
            MediaFile media = videos.get(i);
            labels[i] = String.format(Locale.ROOT, "%s  ·  %.1f MB",
                    media.getFileName(), media.getFileSize() / (1024f * 1024f));
        }
        new AlertDialog.Builder(this)
                .setTitle("Videos de la microSD")
                .setItems(labels, (dialog, which) -> confirmSdVideoDownload(camera, manager, videos.get(which)))
                .setNegativeButton("CERRAR", (dialog, which) ->
                        finishMediaSession(camera, manager, "Acceso a microSD cerrado."))
                .setOnCancelListener(dialog ->
                        finishMediaSession(camera, manager, "Acceso a microSD cerrado."))
                .show();
    }

    private void confirmSdVideoDownload(Camera camera, MediaManager manager, MediaFile media) {
        long size = Math.max(0, media.getFileSize());
        String message = media.getFileName() + "\n"
                + String.format(Locale.ROOT, "%.1f MB · %.0f s", size / (1024f * 1024f),
                        media.getDurationInSeconds())
                + "\n\nSe copiará el archivo original a Galería → FarusFly.";
        new AlertDialog.Builder(this)
                .setTitle("Descargar video DJI")
                .setMessage(message)
                .setNegativeButton("CANCELAR", (dialog, which) ->
                        finishMediaSession(camera, manager, "Descarga cancelada."))
                .setPositiveButton("DESCARGAR", (dialog, which) -> downloadSdVideo(camera, manager, media))
                .setOnCancelListener(dialog ->
                        finishMediaSession(camera, manager, "Descarga cancelada."))
                .show();
    }

    private void downloadSdVideo(Camera camera, MediaManager manager, MediaFile media) {
        final File directory = new File(getFilesDir(), "dji-media");
        if (!directory.exists() && !directory.mkdirs()) {
            failMediaSession(camera, manager, "No se pudo preparar el almacenamiento temporal para descargar el video de la microSD.");
            return;
        }
        long fileBytes = Math.max(0, media.getFileSize());
        try {
            long required = fileBytes > 0 ? fileBytes * 2 + 32L * 1024 * 1024 : 128L * 1024 * 1024;
            if (new StatFs(directory.getAbsolutePath()).getAvailableBytes() < required) {
                failMediaSession(camera, manager, "Espacio insuficiente: libera almacenamiento en el teléfono para copiar el video original desde la microSD.");
                return;
            }
        } catch (RuntimeException ignored) { }
        lastMediaDownloadPercent = -1;
        showMediaProgress("Solicitando el archivo original a la tarjeta del Mini 2…");
        setStatus("Descargando archivo original desde la microSD…");
        try {
            media.fetchFileData(directory, null, new DownloadListener<String>() {
                @Override public void onStart() {
                    runOnUiThread(() -> { recordStatus.setText("Descargando original 4K desde microSD…"); showMediaProgress("Descargando video original desde la microSD…"); });
                }
                @Override public void onRateUpdate(long total, long current, long perSecond) {
                    onProgress(total, current);
                }
                @Override public void onProgress(long total, long current) {
                    if (total <= 0) return;
                    int percent = (int) Math.min(100, current * 100 / total);
                    if (percent == lastMediaDownloadPercent) return;
                    lastMediaDownloadPercent = percent;
                    runOnUiThread(() -> { recordStatus.setText("Descarga microSD: " + percent + "%"); showMediaProgress("Descargando video original · " + percent + "%"); });
                }
                @Override public void onRealtimeDataUpdate(byte[] data, long position, boolean isLastPack) { }
                @Override public void onSuccess(String path) {
                    File downloaded = path == null ? null : new File(path);
                    if (downloaded == null || !downloaded.isFile()) {
                        downloaded = new File(directory, media.getFileName());
                    }
                    final File completedFile = downloaded;
                    runOnUiThread(() -> finishMediaSession(camera, manager, ""));
                    new Thread(() -> {
                        Uri saved = null;
                        String failure = null;
                        boolean galleryCopy = true;
                        try {
                            if (!completedFile.isFile() || completedFile.length() == 0) {
                                throw new IOException("DJI informó que terminó, pero no entregó el archivo. Revisa la conexión y vuelve a intentarlo.");
                            }
                            saved = saveDjiVideoToGallery(completedFile);
                            completedFile.delete();
                        } catch (IOException | RuntimeException error) {
                            failure = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                            if (completedFile.isFile() && completedFile.length() > 0) {
                                try {
                                    saved = FileProvider.getUriForFile(DjiFlyActivity.this,
                                            getPackageName() + ".provider", completedFile);
                                    galleryCopy = false;
                                } catch (RuntimeException shareError) {
                                    failure += "; " + shareError.getClass().getSimpleName();
                                }
                            }
                                                }
                        final Uri savedUri = saved;
                        final String failureMessage = failure;
                        final boolean savedInGallery = galleryCopy;
                        runOnUiThread(() -> {
                            if (savedUri == null) {
                                showMediaNotice("No se pudo copiar el video",
                                        "El archivo original sigue en la microSD. " + failureMessage);
                                return;
                            }
                            lastDjiVideo = savedUri;
                            getSharedPreferences("farusfly_media", MODE_PRIVATE).edit()
                                    .putString("last_dji_video_uri", savedUri.toString()).apply();
                            verticalButton.setVisibility(View.VISIBLE);
                            verticalButton.setText("CREAR 9:16\nÚLTIMO VIDEO DJI");
                            sdRecordStatus.setText(savedInGallery
                                    ? "Original 4K disponible en Galer\u00eda"
                                    : "Original 4K guardado en FarusFly");
                            setStatus("Paso 1 listo: el original DJI est\u00e1 en el tel\u00e9fono. Ahora puedes crear la versi\u00f3n vertical.");
                            new AlertDialog.Builder(DjiFlyActivity.this)
                                    .setTitle("Original DJI 4K guardado")
                                    .setMessage("El video original qued\u00f3 intacto.\n\nSiguiente paso: recorta a 9:16 y exporta una copia vertical 2160 \u00d7 3840 reescalada.")
                                    .setNegativeButton("CERRAR", null)
                                    .setNeutralButton("REPRODUCIR", (dialog, which) -> openDownloadedVideo(savedUri))
                                    .setPositiveButton("CREAR 9:16", (dialog, which) -> launchVerticalExporter(savedUri))
                                    .show();
                        });
                    }, "FarusFly-media-copy").start();
                }
                @Override public void onFailure(DJIError error) {
                    runOnUiThread(() -> failMediaSession(camera, manager, "DJI no pudo descargar el archivo desde la microSD: " + safeDjiMessage(error)));
                }
            });
        } catch (RuntimeException | LinkageError failure) {
            failMediaSession(camera, manager, "No se pudo iniciar la descarga desde la microSD: " + failure.getClass().getSimpleName() + " · " + String.valueOf(failure.getMessage()));
        }
    }

    private void finishMediaSession(Camera camera, MediaManager manager, String message) {
        try { manager.exitMediaDownloading(); } catch (RuntimeException | LinkageError ignored) { }
        cancelMediaListTimeout();
        clearMediaStateListener();
        dismissMediaProgress();
        mediaBusy = false;
        updateSdControls();
        if (recordStatus != null && (clipRecorder == null || !clipRecorder.isBusy())) {
            recordStatus.setText(portraitComposition ? "Local 9:16 · hasta 24 fps\nEl 4K/30 DJI está en Galería"
                    : "Local 16:9 · hasta 24 fps\nEl 4K/30 DJI está en Galería");
        }
        if (!message.isEmpty()) setStatus(message);
        uiHandler.postDelayed(() -> {
            if (isDestroyed() || camera == null) return;
            try {
                camera.setMode(SettingsDefinitions.CameraMode.RECORD_VIDEO, modeError -> {
                    if (modeError != null) return;
                    camera.setVideoStandard(SettingsDefinitions.VideoStandard.NTSC, standardError -> {
                        if (standardError != null) return;
                        camera.setVideoResolutionAndFrameRate(new ResolutionAndFrameRate(
                                SettingsDefinitions.VideoResolution.RESOLUTION_3840x2160,
                                SettingsDefinitions.VideoFrameRate.FRAME_RATE_30_FPS), qualityError -> { });
                    });
                });
            } catch (RuntimeException | LinkageError ignored) { }
        }, 600);
    }

    private void cancelMediaListTimeout() {
        if (mediaListTimeout != null) uiHandler.removeCallbacks(mediaListTimeout);
        mediaListTimeout = null;
    }

    private Uri saveDjiVideoToGallery(File source) throws IOException {
        if (Build.VERSION.SDK_INT < 29) {
            return FileProvider.getUriForFile(this, getPackageName() + ".provider", source);
        }
        ContentResolver resolver = getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, "FarusFly_" + source.getName());
        String lowerName = source.getName().toLowerCase(Locale.ROOT);
        values.put(MediaStore.Video.Media.MIME_TYPE,
                lowerName.endsWith(".mov") ? "video/quicktime" : "video/mp4");
        values.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/FarusFly");
        values.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Galería no disponible.");
        boolean published = false;
        try {
            try (FileInputStream input = new FileInputStream(source);
                 OutputStream output = resolver.openOutputStream(uri)) {
                if (output == null) throw new IOException("No se pudo abrir el destino de Galería.");
                byte[] buffer = new byte[128 * 1024];
                for (int count; (count = input.read(buffer)) != -1;) output.write(buffer, 0, count);
            }
            values.clear();
            values.put(MediaStore.Video.Media.IS_PENDING, 0);
            if (resolver.update(uri, values, null, null) != 1) throw new IOException("No se publicó el video en Galería.");
            published = true;
            return uri;
        } finally {
            if (!published) resolver.delete(uri, null, null);
        }
    }

    private void openDownloadedVideo(Uri uri) {
        String mimeType = getContentResolver().getType(uri);
        if (mimeType == null || mimeType.isEmpty()) mimeType = "video/*";
        Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(intent);
        } catch (RuntimeException noPlayer) {
            setStatus("El video está en Galería → FarusFly. No hay reproductor disponible para abrirlo.");
        }
    }

    private String safeDjiMessage(DJIError error) {
        return error == null || error.getDescription() == null ? "error DJI" : error.getDescription();
    }

    private void showResult(String operation, DJIError error) {
        setStatus(error == null ? operation + " completado." : operation + ": " + safeDjiMessage(error));
    }

    private void shareVideo() {
        if (lastVideo == null) return;
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("video/mp4");
        intent.putExtra(Intent.EXTRA_STREAM, lastVideo);
        intent.setClipData(android.content.ClipData.newRawUri("Grabación FarusFly", lastVideo));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Compartir video FarusFly"));
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_VERTICAL_SOURCE || resultCode != RESULT_OK || data == null
                || data.getData() == null) return;
        Uri selected = data.getData();
        try {
            int flags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
            if (flags != 0) getContentResolver().takePersistableUriPermission(selected, flags);
        } catch (SecurityException ignored) { }
        lastDjiVideo = selected;
        getSharedPreferences("farusfly_media", MODE_PRIVATE).edit()
                .putString("last_dji_video_uri", selected.toString()).apply();
        verticalButton.setText("CREAR 9:16\nÚLTIMO VIDEO DJI");
        launchVerticalExporter(selected);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == DJI_PERMISSION) {
            if (hasDjiRegistrationPermissions()) connectDji();
            else setStatus("Habilita Ubicación precisa y Teléfono en permisos de FarusFly para registrar DJI.");
        } else if (request == VIDEO_MIC_PERMISSION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) toggleVideoRecording();
            else setStatus("Permite el micrófono para grabar video con audio ambiente.");
        }
    }

    private void handleUsbAttachment(Intent intent) {
        if (intent != null && UsbManager.ACTION_USB_ACCESSORY_ATTACHED.equals(intent.getAction())) connectDji();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleUsbAttachment(intent);
    }

    private void updateLink(String message) {
        setStatus(message);
        if (message.contains("conectado") || message.contains("conectada")) {
            setPill(linkBadge, "● MINI 2 CONECTADO", MINT);
        } else if (message.contains("Error") || message.contains("no detecta")
                || message.contains("desconect")) {
            setPill(linkBadge, "○ REVISAR ENLACE", 0xFFFFC266);
        } else if (message.contains("Registrando") || message.contains("Buscando")
                || message.contains("Esperando")) {
            setPill(linkBadge, "◌ CONECTANDO DJI", 0xFFFFC266);
        }
    }

    private void setStatus(String value) {
        if (statusLine == null) return;
        statusLine.setText(value);
    }

    private TextView toolButton(String icon, String label) {
        TextView button = text(icon + "\n" + label, 11, WHITE, true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(58));
        button.setPadding(dp(2), dp(7), dp(2), dp(7));
        button.setBackground(roundRect(0xCC1B2A32, dp(9), 0x334E6873));
        return button;
    }

    private LinearLayout.LayoutParams toolParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        return params;
    }

    private TextView textPill(String label, int color) {
        TextView pill = text(label, 10, color, true);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(9), dp(8), dp(9), dp(8));
        pill.setBackground(roundRect(0x5524323A, dp(9), 0));
        return pill;
    }

    private TextView actionChip(String label, int color) {
        TextView chip = text(label, 10, color, true);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(11), dp(8), dp(11), dp(8));
        chip.setBackground(roundRect(0xCC1B2A32, dp(9), 0x334E6873));
        return chip;
    }

    private void setPill(TextView view, String label, int color) {
        view.setText(label);
        view.setTextColor(color);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private GradientDrawable roundRect(int fill, int radius, int stroke) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(radius));
        if (stroke != 0) background.setStroke(dp(1), stroke);
        return background;
    }

    private LinearLayout.LayoutParams spaced(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMargins(left, top, right, bottom);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void hideSystemBars() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override protected void onStop() {
        if (clipRecorder != null) clipRecorder.stop();
        super.onStop();
    }

    @Override protected void onDestroy() {
        try { unregisterReceiver(usbPermissionReceiver); } catch (IllegalArgumentException ignored) { }
        cancelMediaListTimeout();
        clearMediaStateListener();
        dismissMediaProgress();
        if (clipRecorder != null) clipRecorder.close();
        if (sdRecording) {
            Aircraft aircraft = connectedAircraft();
            Camera camera = aircraft == null ? null : aircraft.getCamera();
            if (camera != null) {
                try { camera.stopRecordVideo(error -> { }); } catch (RuntimeException | LinkageError ignored) { }
            }
        }
        if (visualGuard != null) visualGuard.stop();
        if (djiVideo != null) djiVideo.stop();
        if (djiConnection != null) djiConnection.close();
        super.onDestroy();
    }

    private static final int WHITE = Color.WHITE;
    private static final int MINT = 0xFF73E3C6;
    private static final int MUTED = 0xFFA9BBC3;

    private final class PortraitCropMaskView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        PortraitCropMaskView(Context context) { super(context); setClickable(false); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float width = getWidth();
            float height = getHeight();
            if (width <= 0 || height <= 0) return;
            float frameWidth = Math.min(width, height * 9f / 16f);
            float left = (width - frameWidth) / 2f;
            float right = left + frameWidth;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.BLACK);
            canvas.drawRect(0, 0, left, height, paint);
            canvas.drawRect(right, 0, width, height, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(0xCCFFFFFF);
            canvas.drawRect(left + dp(1), dp(64), right - dp(1), height - dp(64), paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xEE071018);
            canvas.drawRoundRect(left + dp(8), dp(70), right - dp(8), dp(100),
                    dp(8), dp(8), paint);
            paint.setColor(WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(dp(11));
            paint.setTypeface(android.graphics.Typeface.create(
                    android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
            canvas.drawText("ENCUADRE VERTICAL 9:16", (left + right) / 2f, dp(89), paint);
        }
    }

    private final class ReticleView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ReticleView(Context context) { super(context); setClickable(false); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = dp(9), gap = dp(5), edge = dp(22);
            paint.setColor(0xCCFFFFFF);
            paint.setStrokeWidth(dp(1));
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawCircle(cx, cy, r, paint);
            canvas.drawLine(cx - edge, cy, cx - r - gap, cy, paint);
            canvas.drawLine(cx + r + gap, cy, cx + edge, cy, paint);
            canvas.drawLine(cx, cy - edge, cx, cy - r - gap, paint);
            canvas.drawLine(cx, cy + r + gap, cx, cy + edge, paint);
        }
    }
}
