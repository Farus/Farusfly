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
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.graphics.Bitmap;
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
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.PopupMenu;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import dji.common.battery.BatteryState;
import dji.common.camera.ResolutionAndFrameRate;
import dji.common.camera.SettingsDefinitions;
import dji.common.error.DJIError;
import dji.common.flightcontroller.FlightControllerState;
import dji.common.flightcontroller.LocationCoordinate3D;
import dji.common.gimbal.GimbalState;
import dji.common.gimbal.Rotation;
import dji.common.gimbal.RotationMode;
import dji.common.model.LocationCoordinate2D;
import dji.sdk.battery.Battery;
import dji.sdk.camera.Camera;
import dji.sdk.flightcontroller.FlightController;
import dji.sdk.gimbal.Gimbal;
import dji.sdk.media.DownloadListener;
import dji.sdk.media.MediaFile;
import dji.sdk.media.MediaManager;
import dji.sdk.products.Aircraft;
import dji.sdk.base.BaseProduct;
import dji.sdk.sdkmanager.DJISDKManager;
import java.util.Locale;

/**
 * DJI Fly-inspired landscape flight screen: live preview, camera, telemetry and the
 * manual flight basics (takeoff, landing, RTH and gimbal) with pilot confirmation.
 *
 * <p>Stick flying is done with the RC-N1. The visual AI only raises alerts and never
 * sends flight commands.</p>
 */
public final class DjiFlyActivity extends Activity {
    private static final int DJI_PERMISSION = 201;
    private static final int PICK_VERTICAL_SOURCE = 203;
    private static final int AUDIO_PERMISSION = 204;
    private static final String USB_PERMISSION = "cl.farus.farusfly.USB_PERMISSION";
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private UsbManager usbManager;
    private DjiDiagnostics diagnostics;
    private DjiConnection djiConnection;
    private DjiVideoPreview djiVideo;
    private VisualObstacleGuard visualGuard;
    private SessionRecorder sessionRecorder;
    private TextureView preview;
    private ObstacleOverlayView obstacleOverlay;
    private PortraitGuideView portraitGuideView;
    private TextView linkBadge, cameraBadge, statusLine, recordStatus, frameHint;
    private TextView telemetryHud;
    private TextView connectButton, aiButton, guideToggleButton, alarmToggleButton;
    private volatile FlightControllerState latestFlightState;
    private volatile BatteryState latestBatteryState;
    private volatile float gimbalPitch;
    private volatile boolean gimbalStateKnown;
    private FlightController flightControllerRef;
    private Battery batteryRef;
    private Gimbal gimbalRef;
    private boolean flightCommandPending;
    private final FlightControllerState.Callback flightStateCallback = state -> {
        if (state != null) latestFlightState = state;
    };
    private final BatteryState.Callback batteryStateCallback = state -> {
        if (state != null) latestBatteryState = state;
    };
    private final GimbalState.Callback gimbalStateCallback = state -> {
        if (state != null && state.getAttitudeInDegrees() != null) {
            gimbalPitch = state.getAttitudeInDegrees().getPitch();
            gimbalStateKnown = true;
        }
    };
    private final Runnable telemetryClock = new Runnable() {
        @Override public void run() {
            updateTelemetryHud();
            if (djiConnected) uiHandler.postDelayed(this, 500L);
        }
    };
    private TextView ambientAudioButton;
    private boolean portraitGuideVisible = true;
    private boolean audibleAlertsEnabled = true;
    private ToneGenerator obstacleAlarm;
    private long lastAlarmAt;
    private boolean djiConnected;
    private boolean aiActive;
    private boolean usbPermissionPending;
    private Uri lastDjiVideo;
    private TextView sdRecordButton, sdRecordStatus, mediaDownloadButton, verticalButton;
    private TextView cameraModeButton;
    private boolean photoCaptureMode;
    private final AmbientAudioCapture ambientAudioCapture = new AmbientAudioCapture();
    private AmbientAudioCapture.Session pendingAudioSession;
    private boolean ambientAudioEnabled = true;
    private boolean pendingAudioEnable;
    private boolean pendingRecordAfterAudioPermission;
    private long djiRecordingStartElapsedNanos;
    private boolean sdRecording;
    private final Runnable sdRecordingClock = new Runnable() {
        @Override public void run() {
            if (!sdRecording || sdRecordStatus == null) return;
            long elapsedSeconds = Math.max(0L,
                    (SystemClock.elapsedRealtimeNanos() - djiRecordingStartElapsedNanos) / 1_000_000_000L);
            long minutes = elapsedSeconds / 60L;
            long seconds = elapsedSeconds % 60L;
            sdRecordStatus.setText(String.format(Locale.ROOT,
                    "● GRABANDO %02d:%02d · 4K/30", minutes, seconds));
            sdRecordStatus.setContentDescription(String.format(Locale.ROOT,
                    "Grabando en microSD, %d minutos y %d segundos", minutes, seconds));
            uiHandler.postDelayed(this, 1000L);
        }
    };
    private boolean cameraCommandPending;
    private static final long PHOTO_MODE_SETTLE_DELAY_MS = 2000L;
    private static final long PHOTO_CAPTURE_TIMEOUT_MS = 20000L;
    private long photoCaptureToken;
    private Runnable photoCaptureTimeout;
    private boolean mediaBusy;
    private boolean mediaRefreshStarted;
    private boolean mediaPlaybackMode;
    private MediaManager mediaStateManager;
    private MediaManager.FileListStateListener mediaFileListListener;
    private AlertDialog mediaProgressDialog;
    private TextView mediaProgressMessage;
    private Runnable mediaListTimeout;
    private final Set<MediaFile> requestedThumbnails = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<MediaFile, String> thumbnailFailures = new IdentityHashMap<>();
    private volatile int lastMediaDownloadPercent = -1;

    private final BroadcastReceiver usbPermissionReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!USB_PERMISSION.equals(intent.getAction()) || !usbPermissionPending) return;
            usbPermissionPending = false;
            UsbAccessory accessory = findDjiAccessory();
            if (accessory == null) {
                updateLink("El control se desconectó del USB. Vuelve a conectar el cable.");
            } else if (usbManager.hasPermission(accessory)) {
                connectDji();
            } else {
                updateLink("Android no concedió acceso USB. Pulsa CONECTAR y elige Permitir.");
            }
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ambientAudioEnabled = getSharedPreferences("farusfly_media", MODE_PRIVATE)
                .getBoolean("ambient_audio_enabled", true);
        migrateAudioSyncBaseline();
        String previousInterruption = null;
        try {
            diagnostics = new DjiDiagnostics(this);
            previousInterruption = diagnostics.previousInterruption();
            diagnostics.record("inicio de pantalla DJI Fly " + BuildConfig.VERSION_NAME);
            createFlightScreen(previousInterruption);
            Intent launchIntent = getIntent();
            if (launchIntent != null
                    && UsbManager.ACTION_USB_ACCESSORY_ATTACHED.equals(launchIntent.getAction())) {
                uiHandler.post(() -> { if (!isDestroyed()) connectDji(); });
            }
        } catch (Throwable failure) {
            showStartupFallback(failure);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (djiConnected) {
            attachFlightTelemetry(connectedAircraft());
            uiHandler.removeCallbacks(telemetryClock);
            uiHandler.post(telemetryClock);
        } else {
            updateTelemetryHud();
        }
    }

    @Override protected void onPause() {
        uiHandler.removeCallbacks(telemetryClock);
        detachFlightTelemetry();
        super.onPause();
    }

    private void createFlightScreen(String previousInterruption) {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        preview = new TextureView(this);
        root.addView(preview, new FrameLayout.LayoutParams(-1, -1));

        obstacleOverlay = new ObstacleOverlayView(this);
        obstacleOverlay.setVisibility(View.GONE);
        root.addView(obstacleOverlay, new FrameLayout.LayoutParams(-1, -1));

        portraitGuideView = new PortraitGuideView(this);
        root.addView(portraitGuideView, new FrameLayout.LayoutParams(-1, -1));

        ReticleView reticle = new ReticleView(this);
        FrameLayout.LayoutParams reticleParams = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER);
        root.addView(reticle, reticleParams);

        buildTopBar(root);
        buildLeftControls(root);
        buildRightControls(root);
        buildBottomBar(root);
        buildFlightBar(root);
        updateCompositionGuide();
        setContentView(root);
        updateAudioButton();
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

        try { obstacleAlarm = new ToneGenerator(AudioManager.STREAM_ALARM, 75); }
        catch (RuntimeException ignored) { obstacleAlarm = null; }

        visualGuard = new VisualObstacleGuard(preview, obstacleOverlay, djiVideo::hasRecentFrame,
                (message, alert) -> runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    setStatus(message);
                    setPill(aiButton, alert ? "IA · ALERTA" : aiActive ? "IA · ACTIVA" : "IA · PAUSADA",
                            alert ? 0xFFFF6B6B : aiActive ? MINT : MUTED);
                    if (alert) playObstacleAlarm();
                }));

        sessionRecorder = SessionRecorder.start(getApplicationContext(),
                BuildConfig.VERSION_NAME, VisualObstacleGuard.MODEL_ASSET);
        visualGuard.setHazardSink(sessionRecorder);
        if (sessionRecorder != null) {
            sessionRecorder.note("sesion_iniciada",
                    "version " + BuildConfig.VERSION_NAME + "; modelo " + VisualObstacleGuard.MODEL_ASSET);
        }

        djiConnection = new DjiConnection(this,
                message -> runOnUiThread(() -> { if (!isDestroyed()) updateLink(message); }),
                connected -> runOnUiThread(() -> {
                    if (isDestroyed() || djiConnected == connected) return;
                    djiConnected = connected;
                    setPill(linkBadge, connected ? "● MINI 2 CONECTADO" : "○ SIN CONEXIÓN",
                            connected ? MINT : 0xFFFFC266);
                    connectButton.setText(connected ? "✓  CONECTADO" : "↔  CONECTAR");
                    if (connected) {
                        djiVideo.setProductConnected(true);
                        djiVideo.start();
                        recordStatus.setText("Vista en vivo automática · Mini 2 conectado\nGraba el original 4K/30 en la microSD");
                        attachFlightTelemetry(connectedAircraft());
                        uiHandler.removeCallbacks(telemetryClock);
                        uiHandler.post(telemetryClock);
                    } else {
                        if (visualGuard != null) visualGuard.stop();
                        aiActive = false;
                        obstacleOverlay.setVisibility(View.GONE);
                        djiVideo.setProductConnected(false);
                        recordStatus.setText("La vista en vivo se activa al conectar el Mini 2\nEl video DJI se guarda en la microSD");
                        uiHandler.removeCallbacks(telemetryClock);
                        detachFlightTelemetry();
                        updateTelemetryHud();
                    }
                    diagnostics.record(connected ? "Mini 2 conectado; cámara iniciada"
                            : "desconexión del Mini 2");
                    if (sessionRecorder != null) {
                        sessionRecorder.note(connected ? "mini2_conectado" : "mini2_desconectado",
                                connected ? "vista en vivo iniciada" : "sin conexion");
                    }
                }), diagnostics::record);

        connectButton.setOnClickListener(view -> connectDji());
        aiButton.setOnClickListener(view -> toggleAi());
        cameraModeButton.setOnClickListener(view -> showCameraModeMenu());
        sdRecordButton.setOnClickListener(view -> toggleSdRecording());
        ambientAudioButton.setOnClickListener(view -> toggleAmbientAudio());
        ambientAudioButton.setOnLongClickListener(view -> {
            showAudioSyncCalibration();
            return true;
        });
        mediaDownloadButton.setOnClickListener(view -> browseSdVideos());
        verticalButton.setOnClickListener(view -> createVerticalVideo());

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

        guideToggleButton = actionChip("9:16 \u2713", MINT);
        guideToggleButton.setMinHeight(dp(40));
        guideToggleButton.setPadding(dp(7), dp(6), dp(7), dp(6));
        guideToggleButton.setContentDescription("Ocultar l\u00edmites del recorte vertical 9:16");
        guideToggleButton.setOnClickListener(view -> setPortraitGuideVisible(!portraitGuideVisible));
        bar.addView(guideToggleButton, spaced(0, 0, dp(6), 0));

        alarmToggleButton = actionChip("ALARMA \u2713", MINT);
        alarmToggleButton.setMinHeight(dp(40));
        alarmToggleButton.setPadding(dp(7), dp(6), dp(7), dp(6));
        alarmToggleButton.setContentDescription("Silenciar alarmas sonoras de la IA");
        alarmToggleButton.setOnClickListener(view -> setAudibleAlertsEnabled(!audibleAlertsEnabled));
        bar.addView(alarmToggleButton, spaced(0, 0, dp(6), 0));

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
        panel.setPadding(dp(4), dp(4), dp(4), dp(4));
        panel.setBackground(roundRect(0x99101820, dp(10), 0x334E6873));

        connectButton = toolButton("↔", "CONECTAR");
        aiButton = toolButton("AI", "IA");
        panel.addView(connectButton, toolParams());
        panel.addView(aiButton, toolParams());

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(84), -2,
                Gravity.START | Gravity.CENTER_VERTICAL);
        params.setMargins(dp(6), dp(18), 0, dp(10));
        root.addView(panel, params);
    }

    private void buildRightControls(FrameLayout root) {
        LinearLayout panel = new LinearLayout(this);
        panel.setGravity(Gravity.CENTER);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(4), dp(4), dp(4), dp(4));
        panel.setBackground(roundRect(0x99101820, dp(10), 0x334E6873));

        TextView djiTitle = text("DJI · microSD", 8, MINT, true);
        djiTitle.setGravity(Gravity.CENTER);
        panel.addView(djiTitle, spaced(-1, 0, 0, dp(2)));

        cameraModeButton = text("VÍDEO ▾", 7, MINT, true);
        cameraModeButton.setGravity(Gravity.CENTER);
        cameraModeButton.setPadding(dp(4), dp(2), dp(4), dp(2));
        cameraModeButton.setMinHeight(dp(22));
        cameraModeButton.setContentDescription("Elegir video 4K o fotografía DJI en microSD");
        cameraModeButton.setBackground(roundRect(0xCC1B2A32, dp(6), 0x334E6873));
        LinearLayout.LayoutParams modeParams = new LinearLayout.LayoutParams(-2, -2);
        modeParams.gravity = Gravity.CENTER_HORIZONTAL;
        modeParams.bottomMargin = dp(3);
        panel.addView(cameraModeButton, modeParams);

        sdRecordButton = text("●", 24, 0xFFFF7777, true);
        sdRecordButton.setGravity(Gravity.CENTER);
        GradientDrawable shutterBackground = new GradientDrawable();
        shutterBackground.setShape(GradientDrawable.OVAL);
        shutterBackground.setColor(0xFF3A2026);
        shutterBackground.setStroke(dp(2), 0xFFFF7777);
        sdRecordButton.setBackground(shutterBackground);
        sdRecordButton.setContentDescription("Iniciar grabación DJI 4K/30");
        LinearLayout.LayoutParams shutterParams = new LinearLayout.LayoutParams(dp(50), dp(50));
        shutterParams.gravity = Gravity.CENTER_HORIZONTAL;
        shutterParams.bottomMargin = dp(2);
        panel.addView(sdRecordButton, shutterParams);

        sdRecordStatus = text("VIDEO 4K/30", 7, MUTED, false);
        sdRecordStatus.setGravity(Gravity.CENTER);
        sdRecordStatus.setPadding(dp(1), 0, dp(1), dp(2));
        panel.addView(sdRecordStatus, new LinearLayout.LayoutParams(-1, -2));

        ambientAudioButton = text("MIC ✓", 7, MINT, true);
        ambientAudioButton.setGravity(Gravity.CENTER);
        ambientAudioButton.setPadding(dp(2), dp(3), dp(2), dp(3));
        ambientAudioButton.setBackground(roundRect(0xCC16342F, dp(7), 0x6673E3C6));
        ambientAudioButton.setContentDescription("Activar o desactivar la grabación de audio ambiente con el teléfono");
        panel.addView(ambientAudioButton, compactPanelParams());

        mediaDownloadButton = text("VIDEOS DJI · microSD", 7, WHITE, true);
        mediaDownloadButton.setGravity(Gravity.CENTER);
        mediaDownloadButton.setPadding(dp(2), dp(4), dp(2), dp(4));
        mediaDownloadButton.setBackground(roundRect(0xCC1B2A32, dp(7), 0x334E6873));
        mediaDownloadButton.setContentDescription("Ver videos y fotografías JPG de la microSD DJI");
        panel.addView(mediaDownloadButton, compactPanelParams());

        verticalButton = text("CREAR 9:16", 7, MINT, true);
        verticalButton.setGravity(Gravity.CENTER);
        verticalButton.setPadding(dp(2), dp(4), dp(2), dp(4));
        verticalButton.setBackground(roundRect(0xCC16342F, dp(7), 0x6673E3C6));
        verticalButton.setContentDescription("Crear un video vertical 9:16 desde un video DJI");
        panel.addView(verticalButton, compactPanelParams());
        String savedDjiUri = getSharedPreferences("farusfly_media", MODE_PRIVATE)
                .getString("last_dji_video_uri", null);
        if (savedDjiUri != null) {
            lastDjiVideo = Uri.parse(savedDjiUri);
            verticalButton.setText("9:16 · ÚLTIMO");
        }

        recordStatus = text("Vista al conectar\nOriginal 4K en microSD", 7, MUTED, false);
        recordStatus.setGravity(Gravity.CENTER);
        recordStatus.setPadding(dp(1), dp(2), dp(1), 0);
        panel.addView(recordStatus, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(126), -2,
                Gravity.END | Gravity.CENTER_VERTICAL);
        params.setMargins(0, dp(18), dp(5), dp(10));
        root.addView(panel, params);
    }

    private LinearLayout.LayoutParams compactPanelParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(3);
        return params;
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

        telemetryHud = text("SIN TELEMETRÍA", 10, MUTED, false);
        telemetryHud.setGravity(Gravity.CENTER);
        telemetryHud.setPadding(dp(8), dp(6), dp(8), dp(6));
        telemetryHud.setBackground(roundRect(0x5524323A, dp(8), 0));
        bar.addView(telemetryHud);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        params.setMargins(dp(8), 0, dp(8), dp(8));
        root.addView(bar, params);
    }

    private void buildFlightBar(FrameLayout root) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(5), dp(4), dp(5), dp(4));
        bar.setBackground(roundRect(0xCC071018, dp(11), 0x334E6873));

        addFlightAction(bar, "▲ DESPEGAR", this::confirmTakeoff);
        addFlightAction(bar, "▼ ATERRIZAR", this::confirmLanding);
        addFlightAction(bar, "⌂ RTH", this::confirmRth);
        addFlightAction(bar, "✕ CANCELAR RTH", this::confirmCancelRth);
        addFlightAction(bar, "GIMBAL ▲", () -> moveGimbal(FlightTelemetry.GIMBAL_STEP));
        addFlightAction(bar, "GIMBAL ▼", () -> moveGimbal(-FlightTelemetry.GIMBAL_STEP));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.setMargins(0, 0, 0, dp(72));
        root.addView(bar, params);
    }

    private void addFlightAction(LinearLayout bar, String label, Runnable action) {
        TextView chip = text(label, 9, WHITE, true);
        chip.setGravity(Gravity.CENTER);
        chip.setMinHeight(dp(40));
        chip.setPadding(dp(7), dp(4), dp(7), dp(4));
        chip.setBackground(roundRect(0xCC1B2A32, dp(8), 0x334E6873));
        chip.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMargins(dp(2), 0, dp(2), 0);
        bar.addView(chip, params);
    }

    private void attachFlightTelemetry(Aircraft aircraft) {
        detachFlightTelemetry();
        if (aircraft == null) return;
        try {
            FlightController controller = aircraft.getFlightController();
            if (controller != null) {
                controller.setStateCallback(flightStateCallback);
                flightControllerRef = controller;
            }
        } catch (RuntimeException | LinkageError ignored) { }
        try {
            Battery battery = aircraft.getBattery();
            if (battery != null) {
                battery.setStateCallback(batteryStateCallback);
                batteryRef = battery;
            }
        } catch (RuntimeException | LinkageError ignored) { }
        try {
            Gimbal gimbal = aircraft.getGimbal();
            if (gimbal != null) {
                gimbal.setStateCallback(gimbalStateCallback);
                gimbalRef = gimbal;
            }
        } catch (RuntimeException | LinkageError ignored) { }
    }

    private void detachFlightTelemetry() {
        FlightController controller = flightControllerRef;
        flightControllerRef = null;
        if (controller != null) {
            try { controller.setStateCallback(null); } catch (RuntimeException | LinkageError ignored) { }
        }
        Battery battery = batteryRef;
        batteryRef = null;
        if (battery != null) {
            try { battery.setStateCallback(null); } catch (RuntimeException | LinkageError ignored) { }
        }
        Gimbal gimbal = gimbalRef;
        gimbalRef = null;
        if (gimbal != null) {
            try { gimbal.setStateCallback(null); } catch (RuntimeException | LinkageError ignored) { }
        }
        latestFlightState = null;
        latestBatteryState = null;
        gimbalStateKnown = false;
    }

    private void updateTelemetryHud() {
        if (telemetryHud == null) return;
        if (!djiConnected) {
            telemetryHud.setText(FlightTelemetry.hud(false, false, false, false, false,
                    null, -1, 0, 0f, 0f, 0f));
            return;
        }
        FlightControllerState state = latestFlightState;
        if (state == null) {
            telemetryHud.setText(FlightTelemetry.hud(true, false, false, false, false,
                    null, -1, 0, 0f, 0f, 0f));
            return;
        }
        float altitude = 0f;
        float distance = 0f;
        LocationCoordinate3D location = state.getAircraftLocation();
        LocationCoordinate2D home = state.getHomeLocation();
        if (location != null) altitude = location.getAltitude();
        if (location != null && home != null && state.isHomeLocationSet()) {
            try {
                distance = (float) GeoMath.distanceMeters(home.getLatitude(), home.getLongitude(),
                        location.getLatitude(), location.getLongitude());
            } catch (RuntimeException ignored) { }
        }
        BatteryState battery = latestBatteryState;
        int percent = battery == null ? -1 : battery.getChargeRemainingInPercent();
        telemetryHud.setText(FlightTelemetry.hud(true, true, state.isFlying(), state.areMotorsOn(),
                state.isGoingHome(), state.getFlightModeString(), percent, state.getSatelliteCount(),
                altitude, distance,
                FlightTelemetry.horizontalSpeed(state.getVelocityX(), state.getVelocityY())));
    }

    private void confirmTakeoff() {
        if (flightCommandPending) { setStatus("Espera a que termine el comando de vuelo anterior."); return; }
        Aircraft aircraft = connectedAircraft();
        FlightController controller = aircraft == null ? null : aircraft.getFlightController();
        FlightControllerState state = latestFlightState;
        String blocked = FlightTelemetry.takeoffBlockReason(controller != null, state != null,
                state != null && state.isFlying(), state != null && state.areMotorsOn());
        if (blocked != null) { showMediaNotice("Despegue no disponible", blocked); return; }
        int satellites = state.getSatelliteCount();
        new AlertDialog.Builder(this)
                .setTitle("Despegar el Mini 2")
                .setMessage("El Mini 2 encenderá los motores y despegará hasta unos 1,2 m. Confirma que el área está despejada, sin personas cerca, con GPS estable (" + satellites + " satélites) y que la normativa local permite el vuelo. Ten el RC-N1 listo para pilotar manualmente.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("DESPEGAR", (dialog, which) -> {
                    if (flightCommandPending) return;
                    flightCommandPending = true;
                    if (sessionRecorder != null) sessionRecorder.note("vuelo_despegue", "confirmado por el piloto");
                    setStatus("Enviando despegue al Mini 2…");
                    try {
                        controller.startTakeoff(error -> runOnUiThread(() -> {
                            flightCommandPending = false;
                            if (isDestroyed()) return;
                            if (error == null) {
                                setStatus("Despegue aceptado por el SDK; el Mini 2 está despegando.");
                            } else {
                                setStatus("Despegue rechazado: " + error);
                                showMediaNotice("Despegue", "El SDK o el dron rechazaron el despegue: " + error);
                            }
                        }));
                    } catch (RuntimeException | LinkageError error) {
                        flightCommandPending = false;
                        showMediaNotice("Despegue", "No se pudo enviar el comando: " + error);
                    }
                })
                .show();
    }

    private void confirmLanding() {
        if (flightCommandPending) { setStatus("Espera a que termine el comando de vuelo anterior."); return; }
        Aircraft aircraft = connectedAircraft();
        FlightController controller = aircraft == null ? null : aircraft.getFlightController();
        FlightControllerState state = latestFlightState;
        String blocked = FlightTelemetry.landingBlockReason(controller != null, state != null,
                state != null && state.isFlying(), state != null && state.areMotorsOn());
        if (blocked != null) { showMediaNotice("Aterrizaje no disponible", blocked); return; }
        boolean confirmationNeeded = state.isLandingConfirmationNeeded();
        new AlertDialog.Builder(this)
                .setTitle(confirmationNeeded ? "Confirmar aterrizaje" : "Aterrizar el Mini 2")
                .setMessage(confirmationNeeded
                        ? "El Mini 2 pide confirmación para continuar el aterrizaje. Confirma solo si el punto de descenso está despejado."
                        : "El Mini 2 descenderá y aterrizará en el punto actual. Confirma que el suelo está despejado, sin personas ni obstáculos, y que tienes el RC-N1 a mano para cancelar o corregir.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton(confirmationNeeded ? "CONFIRMAR" : "ATERRIZAR", (dialog, which) -> {
                    if (flightCommandPending) return;
                    flightCommandPending = true;
                    if (sessionRecorder != null) {
                        sessionRecorder.note("vuelo_aterrizaje", confirmationNeeded ? "confirmar aterrizaje" : "confirmado por el piloto");
                    }
                    setStatus(confirmationNeeded ? "Confirmando aterrizaje en el Mini 2…" : "Enviando aterrizaje al Mini 2…");
                    try {
                        if (confirmationNeeded) {
                            controller.confirmLanding(error -> runOnUiThread(() -> {
                                flightCommandPending = false;
                                if (isDestroyed()) return;
                                if (error == null) setStatus("Aterrizaje confirmado en el Mini 2.");
                                else {
                                    setStatus("Confirmar aterrizaje rechazado: " + error);
                                    showMediaNotice("Confirmar aterrizaje", "El SDK o el dron rechazaron la confirmación: " + error);
                                }
                            }));
                        } else {
                            controller.startLanding(error -> runOnUiThread(() -> {
                                flightCommandPending = false;
                                if (isDestroyed()) return;
                                if (error == null) setStatus("Aterrizaje aceptado por el SDK; el Mini 2 está descendiendo.");
                                else {
                                    setStatus("Aterrizaje rechazado: " + error);
                                    showMediaNotice("Aterrizaje", "El SDK o el dron rechazaron el aterrizaje: " + error);
                                }
                            }));
                        }
                    } catch (RuntimeException | LinkageError error) {
                        flightCommandPending = false;
                        showMediaNotice("Aterrizaje", "No se pudo enviar el comando: " + error);
                    }
                })
                .show();
    }

    private void confirmRth() {
        if (flightCommandPending) { setStatus("Espera a que termine el comando de vuelo anterior."); return; }
        Aircraft aircraft = connectedAircraft();
        FlightController controller = aircraft == null ? null : aircraft.getFlightController();
        FlightControllerState state = latestFlightState;
        String blocked = FlightTelemetry.rthBlockReason(controller != null, state != null,
                state != null && state.isFlying(), state != null && state.isGoingHome());
        if (blocked != null) { showMediaNotice("RTH no disponible", blocked); return; }
        new AlertDialog.Builder(this)
                .setTitle("Regresar al punto de origen")
                .setMessage("El Mini 2 iniciará RTH hacia el Home Point registrado. Comprueba que el punto sea correcto, que la altura RTH supere los obstáculos y que el área de retorno esté despejada. Si el viento o la altura no son seguros, cancela el RTH y aterriza manualmente con el RC-N1.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("INICIAR RTH", (dialog, which) -> {
                    if (flightCommandPending) return;
                    flightCommandPending = true;
                    if (sessionRecorder != null) sessionRecorder.note("vuelo_rth", "confirmado por el piloto");
                    setStatus("Enviando regreso RTH al Mini 2…");
                    try {
                        controller.startGoHome(error -> runOnUiThread(() -> {
                            flightCommandPending = false;
                            if (isDestroyed()) return;
                            if (error == null) setStatus("RTH aceptado por el SDK; el Mini 2 está regresando al punto de origen.");
                            else {
                                setStatus("RTH rechazado: " + error);
                                showMediaNotice("Regreso RTH", "El SDK o el dron rechazaron el RTH: " + error);
                            }
                        }));
                    } catch (RuntimeException | LinkageError error) {
                        flightCommandPending = false;
                        showMediaNotice("Regreso RTH", "No se pudo enviar el comando: " + error);
                    }
                })
                .show();
    }

    private void confirmCancelRth() {
        if (flightCommandPending) { setStatus("Espera a que termine el comando de vuelo anterior."); return; }
        Aircraft aircraft = connectedAircraft();
        FlightController controller = aircraft == null ? null : aircraft.getFlightController();
        FlightControllerState state = latestFlightState;
        String blocked = FlightTelemetry.cancelRthBlockReason(controller != null,
                state != null && state.isGoingHome());
        if (blocked != null) { showMediaNotice("Cancelar RTH no disponible", blocked); return; }
        new AlertDialog.Builder(this)
                .setTitle("Cancelar regreso RTH")
                .setMessage("El Mini 2 detendrá el regreso automático y quedará bajo tu control con el RC-N1 en la posición y altura actuales. Confirma que tienes control visual y estás listo para pilotar.")
                .setNegativeButton("NO CANCELAR", null)
                .setPositiveButton("CANCELAR RTH", (dialog, which) -> {
                    if (flightCommandPending) return;
                    flightCommandPending = true;
                    if (sessionRecorder != null) sessionRecorder.note("vuelo_cancelar_rth", "confirmado por el piloto");
                    setStatus("Cancelando regreso RTH…");
                    try {
                        controller.cancelGoHome(error -> runOnUiThread(() -> {
                            flightCommandPending = false;
                            if (isDestroyed()) return;
                            if (error == null) setStatus("RTH cancelado; el Mini 2 queda bajo control manual del RC-N1.");
                            else {
                                setStatus("Cancelar RTH rechazado: " + error);
                                showMediaNotice("Cancelar RTH", "El SDK o el dron rechazaron la cancelación: " + error);
                            }
                        }));
                    } catch (RuntimeException | LinkageError error) {
                        flightCommandPending = false;
                        showMediaNotice("Cancelar RTH", "No se pudo enviar el comando: " + error);
                    }
                })
                .show();
    }

    private void moveGimbal(float deltaDegrees) {
        Aircraft aircraft = connectedAircraft();
        Gimbal gimbal = aircraft == null ? null : aircraft.getGimbal();
        if (gimbal == null) { setStatus("Gimbal no disponible: conecta el Mini 2."); return; }
        if (!gimbalStateKnown) { setStatus("Esperando telemetría del gimbal…"); return; }
        float target = FlightTelemetry.nextGimbalPitch(gimbalPitch, deltaDegrees);
        Rotation rotation = new Rotation.Builder()
                .mode(RotationMode.ABSOLUTE_ANGLE)
                .pitch(target)
                .roll(Rotation.NO_ROTATION)
                .yaw(Rotation.NO_ROTATION)
                .time(0.2)
                .build();
        try {
            gimbal.rotate(rotation, error -> runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (error == null) {
                    gimbalPitch = target;
                    setStatus(String.format(Locale.ROOT, "Gimbal inclinado a %.0f°", target));
                } else {
                    setStatus("Gimbal rechazado: " + error);
                }
            }));
        } catch (RuntimeException | LinkageError error) {
            setStatus("No se pudo mover el gimbal: " + error);
        }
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

    private void updateCompositionGuide() {
        if (portraitGuideView != null) {
            portraitGuideView.setVisibility(portraitGuideVisible ? View.VISIBLE : View.GONE);
            portraitGuideView.invalidate();
        }
        if (recordStatus != null && !mediaBusy) {
            recordStatus.setText("Vista completa DJI · guías 9:16 · original 4K/30 en microSD");
        }
        if (frameHint != null) {
            frameHint.setText(portraitGuideVisible
                    ? "Líneas finas: límites del recorte vertical 9:16"
                    : "Vista completa; guías 9:16 ocultas");
        }
        if (guideToggleButton != null) {
            guideToggleButton.setText(portraitGuideVisible ? "9:16 ✓" : "9:16 —");
            guideToggleButton.setTextColor(portraitGuideVisible ? MINT : MUTED);
            guideToggleButton.setBackground(roundRect(portraitGuideVisible ? 0x332A6A58 : 0xCC1B2A32,
                    dp(9), portraitGuideVisible ? 0x6673E3C6 : 0x334E6873));
            guideToggleButton.setContentDescription(portraitGuideVisible
                    ? "Ocultar límites del recorte vertical 9:16"
                    : "Mostrar límites del recorte vertical 9:16");
        }
    }

    private void setPortraitGuideVisible(boolean visible) {
        portraitGuideVisible = visible;
        updateCompositionGuide();
    }

    private void setAudibleAlertsEnabled(boolean enabled) {
        audibleAlertsEnabled = enabled;
        if (alarmToggleButton != null) {
            alarmToggleButton.setText(enabled ? "ALARMA ✓" : "ALARMA —");
            alarmToggleButton.setTextColor(enabled ? MINT : MUTED);
            alarmToggleButton.setBackground(roundRect(enabled ? 0x332A6A58 : 0xCC1B2A32,
                    dp(9), enabled ? 0x6673E3C6 : 0x334E6873));
            alarmToggleButton.setContentDescription(enabled
                    ? "Silenciar alarmas sonoras de la IA"
                    : "Activar alarmas sonoras de la IA");
        }
        setStatus(enabled ? "Alarma sonora de IA activada." : "Alarma sonora de IA silenciada.");
    }

    private void playObstacleAlarm() {
        if (!audibleAlertsEnabled || obstacleAlarm == null) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastAlarmAt < 2200) return;
        lastAlarmAt = now;
        try { obstacleAlarm.startTone(ToneGenerator.TONE_PROP_BEEP, 320); }
        catch (RuntimeException ignored) { }
    }

    private void connectDji() {
        if (usbPermissionPending || djiConnection == null) return;
        diagnostics.record("detección del control USB");
        UsbAccessory accessory = findDjiAccessory();
        if (accessory == null) {
            String detected = describeAttachedUsbAccessory();
            updateLink(detected.isEmpty()
                    ? "Android no ve el control por USB-AOA. Cierra DJI Fly y vuelve a conectar RC-N1 al teléfono."
                    : "Android detecta un accesorio USB (" + detected + "), pero no lo identifica como DJI.");
            diagnostics.record(detected.isEmpty() ? "USB AOA no enumerado" : "USB AOA con descriptor no DJI: " + detected);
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
            String manufacturer = accessory.getManufacturer();
            String model = accessory.getModel();
            String description = accessory.getDescription();
            if (containsDjiName(manufacturer) || containsDjiName(model) || containsDjiName(description)) {
                return accessory;
            }
        }
        return null;
    }

    private boolean containsDjiName(String value) {
        return value != null && value.toLowerCase(Locale.ROOT).contains("dji");
    }

    private String describeAttachedUsbAccessory() {
        UsbAccessory[] accessories = usbManager == null ? null : usbManager.getAccessoryList();
        if (accessories == null || accessories.length == 0) return "";
        UsbAccessory accessory = accessories[0];
        String manufacturer = accessory.getManufacturer();
        String model = accessory.getModel();
        String label = ((manufacturer == null || manufacturer.isEmpty()) ? "" : manufacturer)
                + ((model == null || model.isEmpty()) ? "" : " " + model);
        return label.trim();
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
            if (sessionRecorder != null) sessionRecorder.note("ia_iniciada", "vision local activada");
            setPill(aiButton, "IA · INICIANDO", MINT);
        } else {
            aiActive = false;
            visualGuard.stop();
            if (sessionRecorder != null) sessionRecorder.note("ia_detenida", "vision local pausada");
            obstacleOverlay.setVisibility(View.GONE);
            setPill(aiButton, "IA · PAUSADA", MUTED);
        }
    }

    private void showCameraModeMenu() {
        if (cameraCommandPending || mediaBusy || sdRecording) return;
        PopupMenu menu = new PopupMenu(this, cameraModeButton);
        menu.getMenu().setGroupCheckable(0, true, true);
        menu.getMenu().add(0, 0, 0, "Vídeo 4K/30")
                .setChecked(!photoCaptureMode);
        menu.getMenu().add(0, 1, 1, "Fotografía DJI · microSD").setChecked(photoCaptureMode);
        menu.setOnMenuItemClickListener(item -> setCaptureMode(item.getItemId()));
        menu.show();
    }

    private boolean setCaptureMode(int mode) {
        if (cameraCommandPending || mediaBusy || sdRecording || mode < 0 || mode > 1) return false;
        photoCaptureMode = mode == 1;
        cameraModeButton.setText(photoCaptureMode ? "FOTO ▾" : "VÍDEO ▾");
        sdRecordStatus.setText(photoCaptureMode ? "FOTO · microSD DJI" : "VIDEO 4K/30");
        updateSdControls();
        setStatus(photoCaptureMode
                ? "Modo Foto DJI: el botón circular solicita una toma fija y la guarda en la microSD."
                : "Modo Vídeo seleccionado. El botón circular graba 4K/30 en la microSD.");
        return true;
    }

    private void takeDjiPhoto() {
        if (cameraCommandPending || mediaBusy || sdRecording) return;
        Aircraft aircraft = connectedAircraft();
        Camera camera = aircraft == null ? null : aircraft.getCamera();
        if (camera == null) {
            showMediaNotice("Cámara DJI no disponible",
                    "Conecta el RC-N1, enciende el Mini 2 y espera el indicador CONECTADO antes de tomar la foto.");
            return;
        }

        final long requestToken = ++photoCaptureToken;
        cameraCommandPending = true;
        sdRecordStatus.setText("PREPARANDO FOTO DJI…");
        updateSdControls();
        setStatus("Activando modo Foto DJI. El obturador esperará a que la cámara esté lista.");

        photoCaptureTimeout = () -> {
            if (isDestroyed() || requestToken != photoCaptureToken || !cameraCommandPending) return;
            diagnostics.record("timeout de respuesta del obturador DJI");
            finishPhotoCaptureRequest(requestToken);
            showPhotoCaptureFailureOnUi("DJI no confirmó la fotografía",
                    new IllegalStateException("La cámara no respondió dentro de 20 segundos. "
                            + "Comprueba conexión, microSD y modo de cámara."));
        };
        uiHandler.postDelayed(photoCaptureTimeout, PHOTO_CAPTURE_TIMEOUT_MS);

        try {
            if (camera.isFlatCameraModeSupported()) {
                // Mini 2 firmware rejects setMode(SHOOT_PHOTO); use its flat photo mode.
                diagnostics.record("cambio a PHOTO_SINGLE mediante FlatCameraMode");
                camera.setFlatMode(SettingsDefinitions.FlatCameraMode.PHOTO_SINGLE, modeError -> {
                    if (requestToken != photoCaptureToken || !cameraCommandPending) return;
                    if (modeError != null) {
                        failPhotoCapture(requestToken, "No se pudo activar el modo Foto", modeError);
                        return;
                    }
                    schedulePhotoShutter(camera, requestToken);
                });
            } else {
                camera.setMode(SettingsDefinitions.CameraMode.SHOOT_PHOTO, modeError -> {
                    if (requestToken != photoCaptureToken || !cameraCommandPending) return;
                    if (modeError != null) {
                        failPhotoCapture(requestToken, "No se pudo activar el modo Foto", modeError);
                        return;
                    }
                    try {
                        camera.setShootPhotoMode(SettingsDefinitions.ShootPhotoMode.SINGLE, photoModeError -> {
                            if (requestToken != photoCaptureToken || !cameraCommandPending) return;
                            if (photoModeError != null) {
                                failPhotoCapture(requestToken, "No se pudo preparar el disparo", photoModeError);
                                return;
                            }
                            schedulePhotoShutter(camera, requestToken);
                        });
                    } catch (RuntimeException | LinkageError error) {
                        failPhotoCapture(requestToken, "No se pudo preparar el modo Foto", error);
                    }
                });
            }
        } catch (RuntimeException | LinkageError error) {
            failPhotoCapture(requestToken, "No se pudo activar el modo Foto", error);
        }
    }

    private void schedulePhotoShutter(Camera camera, long requestToken) {
        uiHandler.post(() -> {
            if (isDestroyed() || requestToken != photoCaptureToken || !cameraCommandPending) return;
            sdRecordStatus.setText("CÁMARA LISTA · 2 s");
            setStatus("Modo Foto listo. Esperando 2 segundos para que el Mini 2 complete el cambio antes del disparo.");
        });
        uiHandler.postDelayed(() -> {
            if (isDestroyed() || requestToken != photoCaptureToken || !cameraCommandPending) return;
            try {
                camera.startShootPhoto(photoError -> uiHandler.post(() -> {
                    if (isDestroyed() || requestToken != photoCaptureToken || !cameraCommandPending) return;
                    if (photoError != null) {
                        failPhotoCapture(requestToken, "El Mini 2 rechazó la foto", photoError);
                        return;
                    }
                    finishPhotoCaptureRequest(requestToken);
                    diagnostics.record("el Mini 2 confirmó el comando de foto");
                    sdRecordStatus.setText("FOTO DJI · microSD");
                    setStatus("El Mini 2 confirmó el disparo. Verifica la imagen en la microSD del dron.");
                    if (preview != null) {
                        preview.setAlpha(0.72f);
                        uiHandler.postDelayed(() -> {
                            if (preview != null && !isDestroyed()) preview.setAlpha(1f);
                        }, 90L);
                    }
                    android.widget.Toast.makeText(this,
                            "Disparo confirmado por DJI", android.widget.Toast.LENGTH_SHORT).show();
                }));
            } catch (RuntimeException | LinkageError error) {
                failPhotoCapture(requestToken, "No se pudo enviar el disparo", error);
            }
        }, PHOTO_MODE_SETTLE_DELAY_MS);
    }

    private void failPhotoCapture(long requestToken, String title, Object error) {
        uiHandler.post(() -> {
            if (isDestroyed() || requestToken != photoCaptureToken || !cameraCommandPending) return;
            diagnostics.record("falló el obturador DJI: " + title + " — " + String.valueOf(error));
            finishPhotoCaptureRequest(requestToken);
            showPhotoCaptureFailureOnUi(title, error);
        });
    }

    private void finishPhotoCaptureRequest(long requestToken) {
        if (requestToken != photoCaptureToken) return;
        if (photoCaptureTimeout != null) {
            uiHandler.removeCallbacks(photoCaptureTimeout);
            photoCaptureTimeout = null;
        }
        cameraCommandPending = false;
        updateSdControls();
    }

    private void showPhotoCaptureFailure(String title, DJIError error) {
        showPhotoCaptureFailureOnUi(title, error);
    }

    private void showPhotoCaptureFailureOnUi(String title, Object error) {
        uiHandler.post(() -> {
            if (isDestroyed()) return;
            cameraCommandPending = false;
            updateSdControls();
            String detail = error instanceof DJIError ? safeDjiMessage((DJIError) error)
                    : error.getClass().getSimpleName() + ": " + String.valueOf(error);
            setStatus(title + ": " + detail);
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(detail + "\n\nEl firmware rechazó la solicitud de foto fija. "
                            + "No se guardó una fotografía; revisa el firmware y la microSD DJI.")
                    .setNegativeButton("CERRAR", null)
                    .show();
        });
    }

    private boolean hasAudioPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void toggleAmbientAudio() {
        if (sdRecording || cameraCommandPending) return;
        if (ambientAudioEnabled) {
            ambientAudioEnabled = false;
            getSharedPreferences("farusfly_media", MODE_PRIVATE).edit()
                    .putBoolean("ambient_audio_enabled", false).apply();
            setStatus("Audio ambiente desactivado; el video seguirá grabándose en la microSD.");
        } else if (!hasAudioPermission()) {
            pendingAudioEnable = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_PERMISSION);
            return;
        } else {
            ambientAudioEnabled = true;
            getSharedPreferences("farusfly_media", MODE_PRIVATE).edit()
                    .putBoolean("ambient_audio_enabled", true).apply();
            setStatus("Audio ambiente activado. Mantén pulsado MIC · SYNC para ajustar el desfase.");
        }
        updateAudioButton();
    }

    private void migrateAudioSyncBaseline() {
        android.content.SharedPreferences preferences =
                getSharedPreferences("farusfly_media", MODE_PRIVATE);
        if (preferences.getBoolean("ambient_audio_sync_plus_1000_migrated", false)) return;
        preferences.edit()
                .putInt("ambient_audio_sync_offset_ms", 1000)
                .putBoolean("ambient_audio_sync_plus_1000_migrated", true)
                .apply();
    }

    private void showAudioSyncCalibration() {
        int savedOffsetMs = getSharedPreferences("farusfly_media", MODE_PRIVATE)
                .getInt("ambient_audio_sync_offset_ms", 1000);
        final int[] selectedOffsetMs = {savedOffsetMs};
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(8), dp(18), dp(8));

        TextView guidance = text("La corrección inicial retrasa el audio 1.000 ms, como solicitaste. "
                + "Puedes afinarla en pasos de 10 ms para las próximas descargas.",
                13, MUTED, false);
        content.addView(guidance, spaced(0, 0, 0, dp(8)));

        TextView value = text(audioSyncOffsetLabel(savedOffsetMs), 13, MINT, true);
        value.setGravity(Gravity.CENTER);
        content.addView(value, spaced(0, 0, 0, dp(4)));

        SeekBar slider = new SeekBar(this);
        slider.setMax(10000);
        slider.setProgress(Math.max(0, Math.min(10000, savedOffsetMs + 5000)));
        slider.setContentDescription("Corrección de sincronía de audio entre menos 5000 y más 5000 milisegundos");
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int quantized = Math.round((progress - 5000) / 10f) * 10;
                selectedOffsetMs[0] = Math.max(-5000, Math.min(5000, quantized));
                value.setText(audioSyncOffsetLabel(selectedOffsetMs[0]));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        content.addView(slider, new LinearLayout.LayoutParams(-1, -2));

        new AlertDialog.Builder(this)
                .setTitle("Ajuste fino audio/video")
                .setMessage("− adelanta el sonido; + lo retrasa. El ajuste manual corrige un desfase constante.")
                .setView(content)
                .setNeutralButton("RESTABLECER", (dialog, which) -> {
                    getSharedPreferences("farusfly_media", MODE_PRIVATE).edit()
                            .putInt("ambient_audio_sync_offset_ms", 1000).apply();
                    setStatus("Corrección restablecida: audio 1.000 ms después del video.");
                })
                .setNegativeButton("CERRAR", null)
                .setPositiveButton("GUARDAR", (dialog, which) -> {
                    int offset = selectedOffsetMs[0];
                    getSharedPreferences("farusfly_media", MODE_PRIVATE).edit()
                            .putInt("ambient_audio_sync_offset_ms", offset).apply();
                    setStatus("Ajuste audio/video guardado: " + audioSyncOffsetLabel(offset)
                            + ". Se usará al descargar el próximo video.");
                })
                .show();
    }

    private String audioSyncOffsetLabel(int offsetMs) {
        if (offsetMs == 0) return "Sin corrección manual · 0 ms";
        String sign = offsetMs > 0 ? "+" : "−";
        String direction = offsetMs > 0 ? "sonido más tarde" : "sonido más temprano";
        return sign + Math.abs(offsetMs) + " ms · " + direction;
    }

    private void updateAudioButton() {
        if (ambientAudioButton == null) return;
        ambientAudioButton.setText(ambientAudioEnabled ? "MIC ON · SYNC" : "MIC OFF · SYNC");
        ambientAudioButton.setTextColor(ambientAudioEnabled ? MINT : MUTED);
        ambientAudioButton.setContentDescription(ambientAudioEnabled
                ? "Micrófono ambiente activo. Toca para apagarlo; mantén pulsado para ajustar sincronía."
                : "Micrófono ambiente apagado. Toca para activarlo; mantén pulsado para ajustar sincronía.");
        ambientAudioButton.setBackground(roundRect(ambientAudioEnabled ? 0xCC16342F : 0xCC1B2A32,
                dp(8), ambientAudioEnabled ? 0x6673E3C6 : 0x334E6873));
        ambientAudioButton.setEnabled(!sdRecording && !cameraCommandPending);
    }

    private void toggleSdRecording() {
        if (photoCaptureMode) { takeDjiPhoto(); return; }
        if (cameraCommandPending || mediaBusy) return;
        if (sdRecording) {
            stopSdRecording();
            return;
        }
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) {
            showMediaNotice("Mini 2 desconectado", "Conecta el RC-N1, enciende el dron y espera el indicador CONECTADO para iniciar la grabación 4K/30.");
            return;
        }
        Camera camera = aircraft.getCamera();
        if (camera == null) {
            showMediaNotice("Cámara DJI no disponible", "El SDK todavía no detecta la cámara del Mini 2. Revisa la conexión USB y vuelve a intentarlo.");
            return;
        }
        if (ambientAudioEnabled && !hasAudioPermission()) {
            pendingRecordAfterAudioPermission = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_PERMISSION);
            setStatus("Permite el micrófono para grabar sonido ambiente. El video 4K se guardará en la microSD DJI.");
            return;
        }
        cameraCommandPending = true;
        sdRecordStatus.setText("Preparando modo video DJI 4K/30.");
        updateSdControls();
        enterDjiVideoMode(camera, "No se pudo cambiar a modo video", () -> {
            ResolutionAndFrameRate quality = new ResolutionAndFrameRate(
                    SettingsDefinitions.VideoResolution.RESOLUTION_3840x2160,
                    SettingsDefinitions.VideoFrameRate.FRAME_RATE_30_FPS);
            try {
                camera.setVideoResolutionAndFrameRate(quality, qualityError -> {
                    if (qualityError != null) {
                        runOnUiThread(() -> completeSdCommand("Configurar 4K/30", qualityError));
                        return;
                    }
                    if (ambientAudioEnabled) {
                        try {
                            ambientAudioCapture.start(DjiFlyActivity.this,
                                    new File(getFilesDir(), "ambient-audio"));
                        } catch (IOException | RuntimeException audioError) {
                            runOnUiThread(() -> {
                                cameraCommandPending = false;
                                updateSdControls();
                                showMediaNotice("No se pudo iniciar el audio ambiente",
                                        "Revisa el permiso de micrófono y el espacio del teléfono. El video no comenzó.");
                            });
                            return;
                        }
                    }
                    final long recordRequestElapsedNanos = SystemClock.elapsedRealtimeNanos();
                    try {
                        camera.startRecordVideo(recordError -> {
                            final long recordAcknowledgedElapsedNanos = SystemClock.elapsedRealtimeNanos();
                            // DJI provides command completion but no first-frame timestamp.
                            // Estimate the capture start inside the request/acknowledgement interval.
                            final long estimatedVideoStartElapsedNanos = recordRequestElapsedNanos
                                    + (recordAcknowledgedElapsedNanos - recordRequestElapsedNanos) / 2L;
                            runOnUiThread(() -> {
                        cameraCommandPending = false;
                        if (recordError == null) {
                            sdRecording = true;
                            djiRecordingStartElapsedNanos = estimatedVideoStartElapsedNanos;
                            sdRecordStatus.setText(ambientAudioEnabled
                                    ? "4K microSD + audio ambiente teléfono"
                                    : "Grabando original 4K/30 en microSD DJI");
                            setStatus(ambientAudioEnabled
                                    ? "Video 4K/30 en microSD y audio ambiente del teléfono grabándose en paralelo."
                                    : "Grabación nativa 4K/30 iniciada en la microSD. El encuadre se guarda horizontal.");
                            startSdRecordingClock();
                            if (ambientAudioEnabled) {
                                setStatus("Grabando video 4K/30 en microSD y audio ambiente del teléfono. "
                                        + (ambientAudioCapture.isVoiceInputSelected()
                                                ? "Se solicita entrada de voz al teléfono; su procesamiento puede atenuar ruido, pero no garantiza quitar las hélices."
                                                : "Se usa el micrófono estándar; las hélices pueden seguir oyéndose."));
                            }
                        } else {
                            ambientAudioCapture.cancel();
                        }
                        updateSdControls();
                        if (recordError != null) showMediaNotice("No se inició la grabación DJI",
                                "DJI rechazó el inicio de 4K/30: " + safeDjiMessage(recordError));
                            });
                        });
                    } catch (RuntimeException | LinkageError failure) {
                        ambientAudioCapture.cancel();
                        failCameraCommand("No se pudo iniciar la grabación DJI",
                                "Error del SDK: " + failure.getClass().getSimpleName());
                    }
                });
            } catch (RuntimeException | LinkageError failure) {
                ambientAudioCapture.cancel();
                failCameraCommand("No se pudo iniciar la grabación DJI",
                        "Error al configurar 4K/30: " + failure.getClass().getSimpleName());
            }
        });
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
        final long recordStopRequestElapsedNanos = SystemClock.elapsedRealtimeNanos();
        try {
            camera.stopRecordVideo(error -> {
                final long recordStopAcknowledgedElapsedNanos = SystemClock.elapsedRealtimeNanos();
                final long estimatedVideoEndElapsedNanos = recordStopRequestElapsedNanos
                        + (recordStopAcknowledgedElapsedNanos - recordStopRequestElapsedNanos) / 2L;
                runOnUiThread(() -> {
                    cameraCommandPending = false;
                    if (error == null) {
                        uiHandler.removeCallbacks(sdRecordingClock);
                        sdRecording = false;
                        AmbientAudioCapture.Session completedAudio = ambientAudioEnabled
                                ? ambientAudioCapture.stop(djiRecordingStartElapsedNanos,
                                        estimatedVideoEndElapsedNanos) : null;
                        if (pendingAudioSession != null && pendingAudioSession != completedAudio) {
                            pendingAudioSession.audioFile.delete();
                        }
                        pendingAudioSession = completedAudio;
                        sdRecordStatus.setText("Original guardado en microSD · pulsa VER VIDEOS DJI");
                        setStatus(completedAudio != null
                                ? "Grabación detenida. Al descargar, se corregirá la sincronía y podrás ajustar el desfase."
                                : ambientAudioEnabled
                                        ? "Video detenido, pero no se pudo cerrar la pista de audio; revisa el micrófono y vuelve a grabar."
                                        : "Grabación 4K/30 detenida. Pulsa VER VIDEOS DJI para copiar el original al teléfono.");
                    } else {
                        showMediaNotice("DJI no detuvo la grabación",
                                "Vuelve a intentarlo y comprueba el indicador del dron: " + safeDjiMessage(error));
                    }
                    updateSdControls();
                });
            });
        } catch (RuntimeException | LinkageError failure) {
            cameraCommandPending = false;
            updateSdControls();
            showMediaNotice("No se pudo detener la grabación DJI",
                    "Error del SDK: " + failure.getClass().getSimpleName());
        }
    }

    private void completeSdCommand(String operation, DJIError error) {
        cameraCommandPending = false;
        updateSdControls();
        showMediaNotice("Error al configurar la cámara",
                operation + ": " + safeDjiMessage(error));
    }

    private void enterDjiVideoMode(Camera camera, String operation, Runnable onReady) {
        boolean supportsFlatMode;
        try {
            supportsFlatMode = camera.isFlatCameraModeSupported();
        } catch (RuntimeException | LinkageError failure) {
            supportsFlatMode = false;
        }
        if (!supportsFlatMode) {
            enterLegacyVideoMode(camera, operation, onReady, "modo de video directo no disponible");
            return;
        }
        try {
            camera.setFlatMode(SettingsDefinitions.FlatCameraMode.VIDEO_NORMAL, error -> {
                if (error == null) {
                    onReady.run();
                } else {
                    enterLegacyVideoMode(camera, operation, onReady, safeDjiMessage(error));
                }
            });
        } catch (RuntimeException | LinkageError failure) {
            enterLegacyVideoMode(camera, operation, onReady, failure.getClass().getSimpleName());
        }
    }

    private void enterLegacyVideoMode(Camera camera, String operation, Runnable onReady, String firstFailure) {
        try {
            camera.setMode(SettingsDefinitions.CameraMode.RECORD_VIDEO, error -> {
                if (error == null) {
                    onReady.run();
                } else {
                    failCameraCommand("No se pudo iniciar la cámara",
                            operation + ": " + firstFailure + "; modo compatible DJI: " + safeDjiMessage(error));
                }
            });
        } catch (RuntimeException | LinkageError failure) {
            failCameraCommand("No se pudo iniciar la cámara",
                    operation + ": " + firstFailure + "; " + failure.getClass().getSimpleName());
        }
    }

    private void failCameraCommand(String title, String message) {
        runOnUiThread(() -> {
            cameraCommandPending = false;
            updateSdControls();
            showMediaNotice(title, message);
        });
    }
    private void startSdRecordingClock() {
        uiHandler.removeCallbacks(sdRecordingClock);
        sdRecordingClock.run();
    }

    private void updateSdControls() {
        if (sdRecordButton != null) {
            boolean photoShutter = photoCaptureMode && !sdRecording;
            sdRecordButton.setText(cameraCommandPending ? "…"
                    : sdRecording ? "■" : "●");
            sdRecordButton.setTextColor(photoShutter ? 0xFF26343A : 0xFFFF7777);
            GradientDrawable shutterBackground = new GradientDrawable();
            shutterBackground.setShape(GradientDrawable.OVAL);
            shutterBackground.setColor(photoShutter ? 0xFFF2F4F4 : 0xFF3A2026);
            shutterBackground.setStroke(dp(2), photoShutter ? 0xFFFFFFFF : 0xFFFF7777);
            sdRecordButton.setBackground(shutterBackground);
            sdRecordButton.setContentDescription(cameraCommandPending ? "Esperando a la cámara DJI"
                    : sdRecording ? "Detener grabación 4K/30"
                    : photoCaptureMode ? "Tomar fotografía fija DJI en la microSD"
                    : "Iniciar grabación 4K/30 en microSD");
            sdRecordButton.setEnabled(!cameraCommandPending && !mediaBusy);
        }
        if (cameraModeButton != null) {
            cameraModeButton.setEnabled(!cameraCommandPending && !mediaBusy && !sdRecording);
        }
        updateAudioButton();
        if (mediaDownloadButton != null) {
            mediaDownloadButton.setEnabled(!cameraCommandPending && !mediaBusy && !sdRecording);
            mediaDownloadButton.setText(mediaBusy ? "CARGANDO DJI…"
                    : "VIDEOS DJI · microSD");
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
        mediaPlaybackMode = false;
        updateSdControls();
        showMediaProgress("Abriendo reproducción DJI para leer la microSD…");
        mediaListTimeout = () -> {
            if (mediaBusy && !isDestroyed()) {
                failMediaSession(camera, manager,
                        "El Mini 2 no respondió al leer la microSD en 30 segundos. Verifica que esté encendido y que la tarjeta esté insertada.");
            }
        };
        uiHandler.postDelayed(mediaListTimeout, 30000);
        diagnostics.record("solicitud de acceso microSD DJI");
        enterPlaybackForMedia(camera, manager);
    }

    private void enterPlaybackForMedia(Camera camera, MediaManager manager) {
        try {
            camera.enterPlayback(playbackError -> {
                if (playbackError != null) {
                    runOnUiThread(() -> enterMediaDownloadFallback(camera, manager, playbackError));
                    return;
                }
                runOnUiThread(() -> {
                    if (!mediaBusy || isDestroyed()) return;
                    mediaPlaybackMode = true;
                    showMediaProgress("Reproducción DJI activada. Actualizando videos y fotos…");
                    prepareSdVideoList(camera, manager);
                });
            });
        } catch (RuntimeException | LinkageError failure) {
            enterMediaDownloadFallback(camera, manager, null);
        }
    }

    private void enterMediaDownloadFallback(Camera camera, MediaManager manager, DJIError playbackError) {
        if (!mediaBusy || isDestroyed()) return;
        String playbackMessage = playbackError == null
                ? "No se pudo abrir reproducción DJI."
                : "Reproducción DJI: " + safeDjiMessage(playbackError) + ".";
        showMediaProgress(playbackMessage + " Probando lectura compatible…");
        try {
            camera.setMode(SettingsDefinitions.CameraMode.MEDIA_DOWNLOAD, modeError -> {
                if (modeError != null) {
                    runOnUiThread(() -> failMediaSession(camera, manager,
                            playbackMessage + " DJI también rechazó MEDIA_DOWNLOAD: "
                                    + safeDjiMessage(modeError) + "."));
                    return;
                }
                runOnUiThread(() -> {
                    if (!mediaBusy || isDestroyed()) return;
                    mediaPlaybackMode = false;
                    showMediaProgress("Modo de lectura DJI activado. Actualizando videos y fotos…");
                    prepareSdVideoList(camera, manager);
                });
            });
        } catch (RuntimeException | LinkageError failure) {
            failMediaSession(camera, manager, playbackMessage + " No se pudo iniciar MEDIA_DOWNLOAD: "
                    + failure.getClass().getSimpleName() + ".");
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
                mediaFileListListener = new MediaManager.FileListStateListener() {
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
                runOnUiThread(() -> showSdMediaList(camera, manager, snapshot));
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
        MediaManager.FileListStateListener listener = mediaFileListListener;
        mediaStateManager = null;
        mediaFileListListener = null;
        if (manager != null && listener != null) {
            try { manager.removeFileListStateCallback(listener); } catch (RuntimeException | LinkageError ignored) { }
        }
    }

    private void showSdMediaList(Camera camera, MediaManager manager, List<MediaFile> snapshot) {
        cancelMediaListTimeout();
        dismissMediaProgress();
        if (isDestroyed()) {
            finishMediaSession(camera, manager, "Pantalla cerrada.");
            return;
        }
        ArrayList<MediaFile> mediaFiles = new ArrayList<>();
        boolean emptySdkPlaceholder = false;
        if (snapshot != null) {
            for (MediaFile media : snapshot) {
                if (media == null) continue;
                if (isEmptyJpegPlaceholder(media)) {
                    emptySdkPlaceholder = true;
                    continue;
                }
                if (isVideoMedia(media) || isJpegMedia(media)) {
                    mediaFiles.add(media);
                }
            }
        }
        Collections.sort(mediaFiles, (left, right) -> Long.compare(right.getTimeCreated(), left.getTimeCreated()));
        if (mediaFiles.isEmpty()) {
            String message = snapshot == null
                    ? "DJI no entregó la lista de archivos. Confirma que la tarjeta microSD esté insertada y vuelve a intentarlo."
                    : emptySdkPlaceholder
                            ? "El SDK DJI devolvió DJI_0000.jpg vacío, que no es un video ni una foto válida. El Mini 2 tiene un fallo conocido al generar la lista de medios; FarusFly no puede recuperar los MP4 de esa respuesta. Cierra FarusFly, reinicia el control y el dron, vuelve a conectar y prueba otra vez. Si persiste, copia la microSD con un lector."
                            : "La microSD se leyó, pero DJI no informó videos MP4/MOV ni fotos JPG válidas.";
            failMediaSession(camera, manager, message);
            return;
        }
        showSdMediaPicker(camera, manager, mediaFiles);
    }

    private boolean isEmptyJpegPlaceholder(MediaFile media) {
        String name = media.getFileName();
        return media.getFileSize() <= 0
                && name != null
                && "DJI_0000.jpg".equalsIgnoreCase(name);
    }

    private void showSdMediaPicker(Camera camera, MediaManager manager, List<MediaFile> mediaFiles) {
        requestedThumbnails.clear();
        thumbnailFailures.clear();
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setPadding(dp(8), dp(4), dp(8), dp(4));
        SdMediaAdapter adapter = new SdMediaAdapter(mediaFiles);
        list.setAdapter(adapter);
        int maxHeight = Math.max(dp(180), getResources().getDisplayMetrics().heightPixels - dp(160));
        list.setLayoutParams(new ViewGroup.LayoutParams(-1, Math.min(dp(420), maxHeight)));
        int videoCount = 0;
        int photoCount = 0;
        for (MediaFile media : mediaFiles) {
            if (isVideoMedia(media)) videoCount++;
            else if (isJpegMedia(media)) photoCount++;
        }
        String mediaTitle = "microSD DJI · " + videoCount + " videos · " + photoCount + " JPG";
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(mediaTitle)
                .setView(list)
                .setNegativeButton("CERRAR", (closed, which) ->
                        finishMediaSession(camera, manager, "Acceso a microSD cerrado."))
                .create();
        list.setOnItemClickListener((parent, row, position, id) -> {
            MediaFile selected = mediaFiles.get(position);
            dialog.dismiss();
            confirmSdMediaDownload(camera, manager, selected,
                    pendingAudioSession != null && isNewestVideoMedia(mediaFiles, selected));
        });
        dialog.setOnCancelListener(closed -> finishMediaSession(camera, manager, "Acceso a microSD cerrado."));
        dialog.show();
    }

    private final class SdMediaAdapter extends BaseAdapter {
        private final List<MediaFile> mediaFiles;
        SdMediaAdapter(List<MediaFile> mediaFiles) { this.mediaFiles = mediaFiles; }
        @Override public int getCount() { return mediaFiles.size(); }
        @Override public MediaFile getItem(int position) { return mediaFiles.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout row;
            SdMediaRow holder;
            if (recycled instanceof LinearLayout && recycled.getTag() instanceof SdMediaRow) {
                row = (LinearLayout) recycled;
                holder = (SdMediaRow) recycled.getTag();
            } else {
                row = new LinearLayout(DjiFlyActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(dp(9), dp(7), dp(9), dp(7));
                row.setBackground(roundRect(0xCC13232B, dp(9), 0x334E6873));
                ImageView thumbnail = new ImageView(DjiFlyActivity.this);
                thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumbnail.setBackgroundColor(0xFF071018);
                row.addView(thumbnail, new LinearLayout.LayoutParams(dp(112), dp(68)));
                LinearLayout info = new LinearLayout(DjiFlyActivity.this);
                info.setOrientation(LinearLayout.VERTICAL);
                info.setPadding(dp(10), 0, 0, 0);
                TextView name = text("", 12, WHITE, true);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                TextView details = text("", 10, MUTED, false);
                info.addView(name);
                info.addView(details);
                row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
                params.bottomMargin = dp(6);
                row.setLayoutParams(params);
                holder = new SdMediaRow(thumbnail, name, details);
                row.setTag(holder);
            }

            MediaFile media = mediaFiles.get(position);
            boolean photo = isJpegMedia(media);
            holder.name.setText(media.getFileName());
            Bitmap bitmap = media.getThumbnail();
            if (bitmap == null && photo) bitmap = media.getPreview();
            if (bitmap != null) {
                holder.thumbnail.setImageBitmap(bitmap);
                holder.thumbnail.clearColorFilter();
                holder.details.setText(mediaDetails(media) + (photo ? " · vista JPG" : " · miniatura DJI"));
            } else {
                holder.thumbnail.setImageResource(photo
                        ? android.R.drawable.ic_menu_gallery : android.R.drawable.ic_media_play);
                holder.thumbnail.setColorFilter(MINT);
                String failure = thumbnailFailures.get(media);
                holder.details.setText(mediaDetails(media) + (failure == null
                        ? (photo ? " · cargando miniatura JPG…" : " · cargando miniatura…")
                        : " · miniatura no disponible"));
                if (!requestedThumbnails.contains(media)) requestMediaThumbnail(media, this);
            }
            if (pendingAudioSession != null && isNewestVideoMedia(mediaFiles, media)) {
                holder.details.append(" · audio listo para sincronizar");
            }
            return row;
        }
    }

    private static final class SdMediaRow {
        final ImageView thumbnail;
        final TextView name;
        final TextView details;
        SdMediaRow(ImageView thumbnail, TextView name, TextView details) {
            this.thumbnail = thumbnail;
            this.name = name;
            this.details = details;
        }
    }

    private boolean isVideoMedia(MediaFile media) {
        if (media == null) return false;
        MediaFile.MediaType type = media.getMediaType();
        if (type == MediaFile.MediaType.MP4 || type == MediaFile.MediaType.MOV) return true;
        String name = media.getFileName();
        if (name == null) return false;
        String lowerName = name.toLowerCase(Locale.ROOT);
        return lowerName.endsWith(".mp4") || lowerName.endsWith(".mov") || lowerName.endsWith(".m4v");
    }

    private boolean isJpegMedia(MediaFile media) {
        if (media == null) return false;
        MediaFile.MediaType type = media.getMediaType();
        if (type == MediaFile.MediaType.MP4 || type == MediaFile.MediaType.MOV) return false;
        String name = media.getFileName();
        if (name != null) {
            String lowerName = name.toLowerCase(Locale.ROOT);
            if (lowerName.endsWith(".mp4") || lowerName.endsWith(".mov") || lowerName.endsWith(".m4v")) {
                return false;
            }
            if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")) return true;
        }
        return type == MediaFile.MediaType.JPEG;
    }

    private boolean isNewestVideoMedia(List<MediaFile> mediaFiles, MediaFile candidate) {
        if (!isVideoMedia(candidate)) return false;
        for (MediaFile media : mediaFiles) {
            if (isVideoMedia(media)) return media.getIndex() == candidate.getIndex();
        }
        return false;
    }

    private String mediaDetails(MediaFile media) {
        String size = String.format(Locale.ROOT, "%.1f MB", media.getFileSize() / (1024f * 1024f));
        return isJpegMedia(media) ? size + " · FOTO JPG"
                : size + String.format(Locale.ROOT, " · VIDEO · %.0f s", media.getDurationInSeconds());
    }

    private void requestMediaThumbnail(MediaFile media, SdMediaAdapter adapter) {
        if (!requestedThumbnails.add(media)) return;
        try {
            media.fetchThumbnail(error -> {
                if (isJpegMedia(media)
                        && (error != null || media.getThumbnail() == null)) {
                    try {
                        media.fetchPreview(previewError ->
                                finishMediaThumbnailRequest(media, adapter, previewError));
                        return;
                    } catch (RuntimeException | LinkageError previewFailure) {
                        uiHandler.post(() -> {
                            if (isDestroyed()) return;
                            thumbnailFailures.put(media, previewFailure.getClass().getSimpleName());
                            adapter.notifyDataSetChanged();
                        });
                        return;
                    }
                }
                finishMediaThumbnailRequest(media, adapter, error);
            });
        } catch (RuntimeException | LinkageError failure) {
            thumbnailFailures.put(media, failure.getClass().getSimpleName());
            adapter.notifyDataSetChanged();
        }
    }

    private void finishMediaThumbnailRequest(MediaFile media, SdMediaAdapter adapter, DJIError error) {
        uiHandler.post(() -> {
            if (isDestroyed()) return;
            boolean hasImage = media.getThumbnail() != null
                    || (isJpegMedia(media) && media.getPreview() != null);
            if (error != null || !hasImage) {
                thumbnailFailures.put(media, error == null ? "sin datos" : safeDjiMessage(error));
            } else {
                thumbnailFailures.remove(media);
            }
            adapter.notifyDataSetChanged();
        });
    }

    private void confirmSdMediaDownload(Camera camera, MediaManager manager, MediaFile media,
                                        boolean syncAmbientAudio) {
        boolean photo = isJpegMedia(media);
        long size = Math.max(0, media.getFileSize());
        String details = photo
                ? String.format(Locale.ROOT, "%.1f MB · FOTO JPG", size / (1024f * 1024f))
                : String.format(Locale.ROOT, "%.1f MB · %.0f s", size / (1024f * 1024f),
                        media.getDurationInSeconds());
        String message = media.getFileName() + "\n" + details
                + (photo
                        ? "\n\nSe descargará la foto JPG original a Galería → Pictures/FarusFly."
                        : "\n\nSe copiará el video original a Galería → FarusFly.")
                + (syncAmbientAudio && !photo
                        ? "\n\nTambién se mezclará automáticamente el audio ambiente del teléfono con este video."
                        : "");
        new AlertDialog.Builder(this)
                .setTitle(photo ? "Descargar foto DJI" : "Descargar video DJI")
                .setMessage(message)
                .setNegativeButton("CANCELAR", (dialog, which) ->
                        finishMediaSession(camera, manager, "Descarga cancelada."))
                .setPositiveButton(photo ? "DESCARGAR JPG" : "DESCARGAR", (dialog, which) ->
                        downloadSdMedia(camera, manager, media, syncAmbientAudio && !photo))
                .setOnCancelListener(dialog ->
                        finishMediaSession(camera, manager, "Descarga cancelada."))
                .show();
    }

    private void downloadSdMedia(Camera camera, MediaManager manager, MediaFile media,
                                boolean syncAmbientAudio) {
        final boolean photoFile = isJpegMedia(media);
        final AmbientAudioCapture.Session audioToSync =
                !photoFile && syncAmbientAudio ? pendingAudioSession : null;
        final File directory = new File(getFilesDir(), "dji-media");
        if (!directory.exists() && !directory.mkdirs()) {
            failMediaSession(camera, manager, "No se pudo preparar el almacenamiento temporal para descargar el archivo de la microSD.");
            return;
        }
        long fileBytes = Math.max(0, media.getFileSize());
        try {
            long temporaryReserve = photoFile ? 8L * 1024 * 1024
                    : (audioToSync == null ? 40L : 96L) * 1024 * 1024;
            long required = fileBytes > 0
                    ? fileBytes * (audioToSync == null ? 2 : 3) + temporaryReserve
                    : photoFile ? 24L * 1024 * 1024 : 128L * 1024 * 1024;
            if (new StatFs(directory.getAbsolutePath()).getAvailableBytes() < required) {
                failMediaSession(camera, manager, "Espacio insuficiente: libera almacenamiento en el teléfono para copiar este archivo desde la microSD.");
                return;
            }
        } catch (RuntimeException ignored) { }
        lastMediaDownloadPercent = -1;
        showMediaProgress(photoFile
                ? "Solicitando la foto JPG original a la tarjeta del Mini 2."
                : "Solicitando el video original a la tarjeta del Mini 2.");
        setStatus(photoFile ? "Descargando foto JPG desde la microSD."
                : "Descargando video original desde la microSD.");
        try {
            media.fetchFileData(directory, null, new DownloadListener<String>() {
                @Override public void onStart() {
                    runOnUiThread(() -> {
                        recordStatus.setText(photoFile ? "Descargando foto JPG desde microSD."
                                : "Descargando original 4K desde microSD.");
                        showMediaProgress(photoFile ? "Descargando foto JPG desde la microSD."
                                : "Descargando video original desde la microSD.");
                    });
                }
                @Override public void onRateUpdate(long total, long current, long perSecond) {
                    onProgress(total, current);
                }
                @Override public void onProgress(long total, long current) {
                    if (total <= 0) return;
                    int percent = (int) Math.min(100, current * 100 / total);
                    if (percent == lastMediaDownloadPercent) return;
                    lastMediaDownloadPercent = percent;
                    runOnUiThread(() -> {
                        recordStatus.setText((photoFile ? "Foto JPG · " : "Video microSD · ") + percent + "%");
                        showMediaProgress((photoFile ? "Descargando foto JPG · " : "Descargando video original · ")
                                + percent + "%");
                    });
                }
                @Override public void onRealtimeDataUpdate(byte[] data, long position, boolean isLastPack) { }
                @Override public void onSuccess(String path) {
                    File downloaded = path == null ? null : new File(path);
                    if (downloaded == null || !downloaded.isFile()) {
                        downloaded = new File(directory, media.getFileName());
                    }
                    final File completedFile = downloaded;
                    runOnUiThread(() -> {
                        finishMediaSession(camera, manager, "");
                        if (audioToSync != null) setStatus("Sincronizando la pista de audio del teléfono con el video 4K…");
                    });
                    new Thread(() -> {
                        Uri saved = null;
                        String failure = null;
                        String audioSyncWarning = null;
                        boolean galleryCopy = true;
                        boolean audioSynced = false;
                        File fileToSave = completedFile;
                        try {
                            if (!completedFile.isFile() || completedFile.length() == 0) {
                                throw new IOException("DJI terminó la descarga, pero no entregó un archivo válido.");
                            }
                            if (audioToSync != null) {
                                try {
                                    long manualOffsetMs = DjiFlyActivity.this.getSharedPreferences("farusfly_media", MODE_PRIVATE)
                                        .getInt("ambient_audio_sync_offset_ms", 1000);
                                fileToSave = VideoAudioSynchronizer.merge(
                                        completedFile, audioToSync, directory, manualOffsetMs);
                                    audioSynced = true;
                                } catch (IOException | RuntimeException syncFailure) {
                                    audioSyncWarning = syncFailure.getMessage() == null
                                            ? syncFailure.getClass().getSimpleName() : syncFailure.getMessage();
                                }
                            }
                            saved = photoFile ? saveDjiPhotoToGallery(fileToSave)
                                    : saveDjiVideoToGallery(fileToSave);
                            galleryCopy = Build.VERSION.SDK_INT >= 29;
                            if (galleryCopy || photoFile) {
                                completedFile.delete();
                                if (fileToSave != completedFile) fileToSave.delete();
                            } else if (fileToSave != completedFile) {
                                completedFile.delete();
                            }
                        } catch (IOException | RuntimeException error) {
                            failure = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                            if (fileToSave.isFile() && fileToSave.length() > 0) {
                                try {
                                    saved = FileProvider.getUriForFile(DjiFlyActivity.this,
                                            getPackageName() + ".provider", fileToSave);
                                    galleryCopy = false;
                                } catch (RuntimeException shareError) {
                                    failure += "; " + shareError.getClass().getSimpleName();
                                }
                            }
                        }
                        final Uri savedUri = saved;
                        final String failureMessage = failure;
                        final boolean savedInGallery = galleryCopy;
                        final boolean savedWithAmbientAudio = audioSynced && savedUri != null;
                        final String syncWarning = audioSyncWarning;
                        runOnUiThread(() -> {
                            if (savedUri == null) {
                                showMediaNotice(photoFile ? "No se pudo copiar la foto JPG"
                                                : "No se pudo copiar el video",
                                        "El archivo original sigue en la microSD. " + failureMessage);
                                return;
                            }
                            if (savedWithAmbientAudio && pendingAudioSession == audioToSync) {
                                audioToSync.audioFile.delete();
                                pendingAudioSession = null;
                            }
                            if (photoFile) {
                                sdRecordStatus.setText(savedInGallery
                                        ? "Foto JPG guardada en Pictures/FarusFly"
                                        : "Foto JPG disponible en FarusFly");
                                setStatus("Foto JPG descargada desde la microSD DJI.");
                                new AlertDialog.Builder(DjiFlyActivity.this)
                                        .setTitle("Foto JPG guardada")
                                        .setMessage(savedInGallery
                                                ? "La foto se guardó en Galería → Pictures/FarusFly."
                                                : "La foto está disponible en FarusFly.")
                                        .setNegativeButton("CERRAR", null)
                                        .setPositiveButton("VER FOTO", (dialog, which) ->
                                                openDownloadedMedia(savedUri, "image/jpeg"))
                                        .show();
                                return;
                            }
                            lastDjiVideo = savedUri;
                            getSharedPreferences("farusfly_media", MODE_PRIVATE).edit()
                                    .putString("last_dji_video_uri", savedUri.toString()).apply();
                            verticalButton.setVisibility(View.VISIBLE);
                            verticalButton.setText("CREAR 9:16\nÚLTIMO VIDEO DJI");
                            sdRecordStatus.setText(savedInGallery
                                    ? savedWithAmbientAudio
                                            ? "4K + audio ambiente disponible en Galería"
                                            : "Original 4K disponible en Galería"
                                    : "Video 4K guardado en FarusFly");
                            String audioResult = savedWithAmbientAudio
                                    ? "\n\nAudio ambiente del teléfono sincronizado automáticamente."
                                    : audioToSync != null
                                            ? "\n\nEl video se guardó sin mezclar el audio: "
                                                    + String.valueOf(syncWarning)
                                                    + ". La pista queda en FarusFly para reintentar."
                                            : "";
                            setStatus(savedWithAmbientAudio
                                    ? "Video DJI copiado con audio ambiente sincronizado."
                                    : audioToSync != null
                                            ? "Video copiado. No se pudo sincronizar audio; vuelve a descargar el clip más reciente."
                                            : "Video original DJI copiado al teléfono. Puedes crear la versión vertical.");
                            new AlertDialog.Builder(DjiFlyActivity.this)
                                    .setTitle(savedWithAmbientAudio
                                            ? "Video DJI 4K + audio guardado"
                                            : "Original DJI 4K guardado")
                                    .setMessage("El original de la microSD quedó intacto."
                                            + audioResult
                                            + "\n\nSiguiente paso: recorta a 9:16 y exporta una copia vertical 2160 × 3840.")
                                    .setNegativeButton("CERRAR", null)
                                    .setNeutralButton("REPRODUCIR", (dialog, which) ->
                                            openDownloadedMedia(savedUri, "video/*"))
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
        boolean wasPlayback = mediaPlaybackMode;
        mediaPlaybackMode = false;
        if (wasPlayback && camera != null) {
            try {
                camera.exitPlayback(error -> runOnUiThread(() -> {
                    if (error != null) setStatus("DJI no pudo salir de reproducción: " + safeDjiMessage(error));
                    restoreDjiVideoAfterPlayback(camera);
                }));
            } catch (RuntimeException | LinkageError ignored) {
                restoreDjiVideoAfterPlayback(camera);
            }
        } else {
            try { manager.exitMediaDownloading(); } catch (RuntimeException | LinkageError ignored) { }
            uiHandler.postDelayed(() -> restoreDjiRecordMode(camera), 600);
        }
        cancelMediaListTimeout();
        clearMediaStateListener();
        dismissMediaProgress();
        mediaBusy = false;
        updateSdControls();
        if (recordStatus != null) {
            recordStatus.setText("Vista completa DJI · guías 9:16 · original 4K/30 en microSD");
        }
        if (!message.isEmpty()) setStatus(message);
    }

    private void restoreDjiVideoAfterPlayback(Camera camera) {
        if (isDestroyed() || camera == null) return;
        enterDjiVideoMode(camera, "No se pudo restaurar modo video DJI",
                () -> setDjiVideoQuality(camera));
    }

    private void restoreDjiRecordMode(Camera camera) {
        restoreDjiVideoAfterPlayback(camera);
    }

    private void setDjiVideoQuality(Camera camera) {
        try {
            camera.setVideoResolutionAndFrameRate(new ResolutionAndFrameRate(
                    SettingsDefinitions.VideoResolution.RESOLUTION_3840x2160,
                    SettingsDefinitions.VideoFrameRate.FRAME_RATE_30_FPS), qualityError -> {
                if (qualityError != null && !isDestroyed()) runOnUiThread(() ->
                        setStatus("La cámara volvió del modo de videos, pero no confirmó 4K/30: "
                                + safeDjiMessage(qualityError)));
            });
        } catch (RuntimeException | LinkageError ignored) { }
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

    private Uri saveDjiPhotoToGallery(File source) throws IOException {
        if (Build.VERSION.SDK_INT < 29) {
            File pictures = new File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "FarusFly");
            if (!pictures.exists() && !pictures.mkdirs()) {
                throw new IOException("No se pudo crear la carpeta Pictures/FarusFly.");
            }
            File image = new File(pictures, "FarusFly_" + source.getName());
            try (FileInputStream input = new FileInputStream(source);
                 OutputStream output = new FileOutputStream(image)) {
                byte[] buffer = new byte[64 * 1024];
                for (int count; (count = input.read(buffer)) != -1;) output.write(buffer, 0, count);
            }
            return FileProvider.getUriForFile(this, getPackageName() + ".provider", image);
        }
        ContentResolver resolver = getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, "FarusFly_" + source.getName());
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/FarusFly");
        values.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Galería de fotos no disponible.");
        boolean published = false;
        try {
            try (FileInputStream input = new FileInputStream(source);
                 OutputStream output = resolver.openOutputStream(uri)) {
                if (output == null) throw new IOException("No se pudo abrir Pictures/FarusFly.");
                byte[] buffer = new byte[128 * 1024];
                for (int count; (count = input.read(buffer)) != -1;) output.write(buffer, 0, count);
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Images.Media.IS_PENDING, 0);
            if (resolver.update(uri, ready, null, null) != 1) {
                throw new IOException("No se publicó la foto JPG en Galería.");
            }
            published = true;
            return uri;
        } finally {
            if (!published) resolver.delete(uri, null, null);
        }
    }

    private void openDownloadedMedia(Uri uri, String fallbackMimeType) {
        String mimeType = getContentResolver().getType(uri);
        if (mimeType == null || mimeType.isEmpty()) mimeType = fallbackMimeType;
        Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(intent);
        } catch (RuntimeException noViewer) {
            setStatus("El archivo quedó guardado, pero no hay una aplicación disponible para abrirlo.");
        }
    }

    private String safeDjiMessage(DJIError error) {
        return error == null || error.getDescription() == null ? "error DJI" : error.getDescription();
    }

    private void showResult(String operation, DJIError error) {
        setStatus(error == null ? operation + " completado." : operation + ": " + safeDjiMessage(error));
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
        } else if (request == AUDIO_PERMISSION) {
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            boolean startAfterGrant = granted && pendingRecordAfterAudioPermission;
            pendingRecordAfterAudioPermission = false;
            if (granted && pendingAudioEnable) {
                ambientAudioEnabled = true;
                getSharedPreferences("farusfly_media", MODE_PRIVATE).edit()
                        .putBoolean("ambient_audio_enabled", true).apply();
            }
            pendingAudioEnable = false;
            updateAudioButton();
            if (startAfterGrant) toggleSdRecording();
            else if (!granted) setStatus("Micrófono denegado. Desactiva MIC TELÉFONO para grabar video DJI sin audio ambiente.");
            else setStatus("Permiso de micrófono concedido para la grabación ambiente.");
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
        TextView button = text(icon + "\n" + label, 9, WHITE, true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(46));
        button.setPadding(dp(1), dp(4), dp(1), dp(4));
        button.setBackground(roundRect(0xCC1B2A32, dp(8), 0x334E6873));
        return button;
    }

    private LinearLayout.LayoutParams toolParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(4);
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

    @Override protected void onDestroy() {
        uiHandler.removeCallbacks(sdRecordingClock);
        uiHandler.removeCallbacks(telemetryClock);
        detachFlightTelemetry();
        try { unregisterReceiver(usbPermissionReceiver); } catch (IllegalArgumentException ignored) { }
        cancelMediaListTimeout();
        clearMediaStateListener();
        dismissMediaProgress();
        if (mediaPlaybackMode) {
            Aircraft aircraft = connectedAircraft();
            Camera camera = aircraft == null ? null : aircraft.getCamera();
            if (camera != null) {
                try { camera.exitPlayback(error -> { }); } catch (RuntimeException | LinkageError ignored) { }
            }
            mediaPlaybackMode = false;
        }
        if (sdRecording) {
            Aircraft aircraft = connectedAircraft();
            Camera camera = aircraft == null ? null : aircraft.getCamera();
            if (camera != null) {
                try { camera.stopRecordVideo(error -> { }); } catch (RuntimeException | LinkageError ignored) { }
            }
        }
        ambientAudioCapture.cancel();
        if (pendingAudioSession != null) {
            pendingAudioSession.audioFile.delete();
            pendingAudioSession = null;
        }
        if (visualGuard != null) visualGuard.stop();
        if (sessionRecorder != null) {
            sessionRecorder.close();
            sessionRecorder = null;
        }
        if (djiVideo != null) djiVideo.stop();
        if (djiConnection != null) djiConnection.close();
        if (obstacleAlarm != null) {
            try { obstacleAlarm.stopTone(); obstacleAlarm.release(); } catch (RuntimeException ignored) { }
            obstacleAlarm = null;
        }
        super.onDestroy();
    }

    private static final int WHITE = Color.WHITE;
    private static final int MINT = 0xFF73E3C6;
    private static final int MUTED = 0xFFA9BBC3;

    private final class PortraitGuideView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        PortraitGuideView(Context context) { super(context); setClickable(false); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float width = getWidth();
            float height = getHeight();
            if (width <= 0 || height <= 0) return;
            float frameWidth = Math.min(width, height * 9f / 16f);
            float left = (width - frameWidth) / 2f;
            float right = left + frameWidth;

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(0xCC73E3C6);
            float top = dp(62);
            float bottom = Math.max(top, height - dp(62));
            canvas.drawLine(left, top, left, bottom, paint);
            canvas.drawLine(right, top, right, bottom, paint);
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
