package cl.farus.farusfly;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.hardware.usb.UsbAccessory;
import android.hardware.usb.UsbManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import java.util.Locale;

/** DJI Fly-inspired landscape camera screen. Preview and recording only; no flight commands. */
public final class DjiFlyActivity extends Activity {
    private static final int DJI_PERMISSION = 201;
    private static final int VIDEO_MIC_PERMISSION = 202;
    private static final String USB_PERMISSION = "cl.farus.farusfly.USB_PERMISSION";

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
        panel.setPadding(dp(7), dp(8), dp(7), dp(8));
        panel.setBackground(roundRect(0xCC071018, dp(12), 0x334E6873));

        recordButton = text("●  GRABAR 9:16", 12, 0xFFFF7777, true);
        recordButton.setGravity(Gravity.CENTER);
        recordButton.setPadding(dp(8), dp(12), dp(8), dp(12));
        recordButton.setBackground(roundRect(0xFF3A2026, dp(10), 0xFFFF7777));
        panel.addView(recordButton, new LinearLayout.LayoutParams(-1, -2));

        shareButton = text("COMPARTIR", 11, WHITE, true);
        shareButton.setGravity(Gravity.CENTER);
        shareButton.setPadding(dp(4), dp(10), dp(4), dp(10));
        shareButton.setVisibility(View.GONE);
        panel.addView(shareButton, new LinearLayout.LayoutParams(-1, -2));

        recordStatus = text("Vertical 9:16 · TikTok / Reels\nRecorte central + micrófono", 10, MUTED, false);
        recordStatus.setGravity(Gravity.CENTER);
        recordStatus.setPadding(dp(3), dp(8), dp(3), dp(2));
        panel.addView(recordStatus, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(126), -2,
                Gravity.END | Gravity.CENTER_VERTICAL);
        params.setMargins(0, dp(18), dp(10), dp(10));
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
        return "●  GRABAR " + (portraitComposition ? "9:16" : "16:9");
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
                    ? "Vertical 9:16 · TikTok / Reels\nRecorte central + micrófono"
                    : "Horizontal 16:9 · vuelo\nVista completa + micrófono");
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

    private void shareVideo() {
        if (lastVideo == null) return;
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("video/mp4");
        intent.putExtra(Intent.EXTRA_STREAM, lastVideo);
        intent.setClipData(android.content.ClipData.newRawUri("Grabación FarusFly", lastVideo));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Compartir video FarusFly"));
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
        if (clipRecorder != null) clipRecorder.close();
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
