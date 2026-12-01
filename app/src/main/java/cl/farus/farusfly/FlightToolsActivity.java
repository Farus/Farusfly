package cl.farus.farusfly;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import java.util.Locale;
import java.util.function.Consumer;

import dji.common.camera.DJICameraSettingsDef;
import dji.common.error.DJIError;
import dji.common.flightcontroller.DJIFlightControllerCurrentState;
import dji.common.util.DJICommonCallbacks;
import dji.sdk.base.BaseProduct;
import dji.sdk.camera.DJICamera;
import dji.sdk.flightcontroller.DJICompass;
import dji.sdk.flightcontroller.DJIFlightController;
import dji.sdk.flightcontroller.DJIFlightLimitation;
import dji.sdk.products.Aircraft;
import dji.sdk.sdkmanager.DJISDKManager;

/**
 * Real Mini 2 operations exposed by DJI Mobile SDK V4 plus FarusFly tools.
 * Every flight-critical command requires a deliberate confirmation.
 */
public final class FlightToolsActivity extends Activity {
    private static final int BG = 0xFF0C232B;
    private static final int PANEL = 0xFF12313A;
    private static final int MINT = 0xFF8BE0CB;
    private static final int TEXT = Color.WHITE;
    private static final int MUTED = 0xFFB7C9CB;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshTask = new Runnable() {
        @Override public void run() {
            refreshFlightState();
            handler.postDelayed(this, 1000);
        }
    };

    private TextView connectionText;
    private TextView telemetryText;
    private TextView actionText;
    private TextView sdRecordText;
    private Button sdRecordButton;
    private boolean sdRecording;
    private boolean commandPending;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(26));
        scroll.addView(root);

        TextView title = text("CENTRO DE VUELO", 24, TEXT, true);
        root.addView(title, spaced(0, 0, 0, dp(4)));
        root.addView(text("DJI MINI 2  ·  DJI + FARUSFLY", 12, MINT, true),
                spaced(0, 0, 0, dp(16)));

        Button back = button("VOLVER A CÁMARA", () -> finish());
        root.addView(back, spaced(0, 0, 0, dp(14)));

        LinearLayout stateCard = card();
        stateCard.addView(text("ESTADO EN VIVO", 13, MINT, true));
        connectionText = text("Buscando el Mini 2 conectado…", 14, TEXT, true);
        connectionText.setPadding(0, dp(7), 0, dp(4));
        stateCard.addView(connectionText);
        telemetryText = text("La telemetría real aparecerá cuando DJI SDK confirme la conexión.", 13, MUTED, false);
        stateCard.addView(telemetryText);
        root.addView(stateCard, spaced(0, 0, 0, dp(12)));

        LinearLayout sensorCard = card();
        sensorCard.addView(text("SENSORES Y CALIBRACIÓN", 13, MINT, true));
        sensorCard.addView(text("Calibra solo si el estado DJI lo recomienda. Hazlo en tierra, sin objetos metálicos ni imanes cerca.", 12, MUTED, false),
                spaced(0, dp(6), 0, dp(8)));
        sensorCard.addView(button("CALIBRAR BRÚJULA", this::confirmCompassCalibration),
                spaced(0, 0, 0, dp(7)));
        sensorCard.addView(button("CALIBRAR IMU", this::confirmImuCalibration));
        root.addView(sensorCard, spaced(0, 0, 0, dp(12)));

        LinearLayout safetyCard = card();
        safetyCard.addView(text("SEGURIDAD Y REGRESO", 13, MINT, true));
        safetyCard.addView(text("Consulta límites antes de modificarlos. Elige una altura RTH superior a los obstáculos de la ruta y respeta la normativa local.", 12, MUTED, false),
                spaced(0, dp(6), 0, dp(8)));
        safetyCard.addView(button("ALTURA DE REGRESO (RTH)", this::editRthAltitude),
                spaced(0, 0, 0, dp(7)));
        safetyCard.addView(button("LÍMITE MÁXIMO DE ALTURA", this::editMaxHeight),
                spaced(0, 0, 0, dp(7)));
        safetyCard.addView(button("LÍMITE DE DISTANCIA", this::editMaxRadius),
                spaced(0, 0, 0, dp(7)));
        safetyCard.addView(button("ACTIVAR LÍMITE DE DISTANCIA", () -> setRadiusLimit(true)),
                spaced(0, 0, 0, dp(7)));
        safetyCard.addView(button("DESACTIVAR LÍMITE DE DISTANCIA", () -> confirmDisableRadiusLimit()),
                spaced(0, 0, 0, dp(7)));
        safetyCard.addView(button("ACTUALIZAR PUNTO DE ORIGEN", this::confirmSetHome),
                spaced(0, 0, 0, dp(7)));
        safetyCard.addView(button("REGRESAR AL PUNTO DE ORIGEN", this::confirmGoHome));
        root.addView(safetyCard, spaced(0, 0, 0, dp(12)));

        LinearLayout cameraCard = card();
        cameraCard.addView(text("CÁMARA Y MICROSD", 13, MINT, true));
        cameraCard.addView(text("Estos ajustes se envían a la cámara DJI. La grabación 9:16 con audio del teléfono sigue disponible en la pantalla principal.", 12, MUTED, false),
                spaced(0, dp(6), 0, dp(8)));
        cameraCard.addView(button("TOMAR FOTO EN MICROSD", this::takePhoto),
                spaced(0, 0, 0, dp(7)));
        cameraCard.addView(button("CONFIGURAR VIDEO 4K / 30 FPS", () -> setVideoQuality(true)),
                spaced(0, 0, 0, dp(7)));
        cameraCard.addView(button("CONFIGURAR VIDEO 1080P / 60 FPS", () -> setVideoQuality(false)),
                spaced(0, 0, 0, dp(7)));
        sdRecordText = text("Video nativo DJI: detenido", 12, MUTED, false);
        sdRecordText.setPadding(0, dp(8), 0, dp(4));
        cameraCard.addView(sdRecordText);
        sdRecordButton = button("GRABAR EN MICROSD", this::toggleSdRecording);
        cameraCard.addView(sdRecordButton);
        root.addView(cameraCard, spaced(0, 0, 0, dp(12)));

        LinearLayout farusCard = card();
        farusCard.addView(text("TECNOLOGÍA FARUSFLY", 13, MINT, true));
        farusCard.addView(text("IA visual experimental · video vertical 9:16 y micrófono del teléfono · perfiles de seguimiento y Reverse Reveal en Studio · simulador GPS local.", 12, MUTED, false),
                spaced(0, dp(6), 0, dp(8)));
        farusCard.addView(text("La IA actual alerta sobre objetos en la imagen; no calcula distancia ni pilotea. Mini 2 no tiene sensores de evitación de obstáculos. Los QuickShots y perfiles de seguimiento del Studio son simulaciones.", 12, MUTED, false),
                spaced(0, 0, 0, dp(8)));
        farusCard.addView(button("ABRIR STUDIO / SIMULADOR", () ->
                startActivity(new android.content.Intent(this, FlightStudioActivity.class))));
        root.addView(farusCard, spaced(0, 0, 0, dp(12)));

        LinearLayout statusCard = card();
        statusCard.addView(text("MENSAJES DEL DRON", 13, MINT, true));
        actionText = text("Conecta el control desde la pantalla de cámara. Ningún ajuste se cambia automáticamente.", 13, TEXT, false);
        actionText.setPadding(0, dp(6), 0, 0);
        statusCard.addView(actionText);
        root.addView(statusCard);

        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(refreshTask);
        handler.post(refreshTask);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(refreshTask);
        super.onPause();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(refreshTask);
        if (sdRecording) {
            Aircraft aircraft = connectedAircraft();
            if (aircraft != null && aircraft.getCamera() != null) {
                try { aircraft.getCamera().stopRecordVideo(error -> { }); } catch (RuntimeException ignored) { }
            }
        }
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (sdRecording) {
            new AlertDialog.Builder(this)
                    .setTitle("Video DJI en curso")
                    .setMessage("Detén la grabación en la microSD antes de volver a la cámara.")
                    .setNegativeButton("SEGUIR GRABANDO", null)
                    .setPositiveButton("DETENER Y VOLVER", (dialog, which) -> stopSdRecording(true))
                    .show();
        } else {
            super.onBackPressed();
        }
    }

    private void refreshFlightState() {
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) {
            connectionText.setText("Mini 2 sin conexión · conecta desde la pantalla de cámara.");
            telemetryText.setText("GPS, altura, modo y sensores se mostrarán al enlazar con el dron.");
            return;
        }
        try {
            DJIFlightController controller = aircraft.getFlightController();
            if (controller == null) {
                connectionText.setText("Controlador de vuelo no disponible.");
                return;
            }
            DJIFlightControllerCurrentState state = controller.getCurrentState();
            if (state == null) return;
            double altitude = state.getAircraftLocation() == null
                    ? 0.0 : state.getAircraftLocation().getAltitude();
            DJICompass compass = controller.getCompass();
            String heading = compass == null ? "—"
                    : String.format(Locale.getDefault(), "%.0f°", compass.getHeading());
            String compassState = compass == null ? "no disponible"
                    : String.valueOf(compass.getCalibrationStatus());
            connectionText.setText("Conectado: " + String.valueOf(aircraft.getModel()));
            telemetryText.setText(String.format(Locale.getDefault(),
                    "Modo: %s   ·   Altura: %.1f m%nGPS: %s   ·   Brújula: %s%nMotores: %s   ·   Vuelo: %s",
                    safe(state.getFlightModeString()), altitude, safe(state.getGpsSignalStatus()),
                    compassState + " / " + heading, state.areMotorsOn() ? "encendidos" : "apagados",
                    state.isFlying() ? "sí" : "no"));
        } catch (RuntimeException | LinkageError error) {
            connectionText.setText("Conectado; esperando telemetría del SDK DJI.");
            telemetryText.setText(error.getClass().getSimpleName() + ": " + safe(error.getMessage()));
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

    private DJIFlightController controller() {
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) {
            setMessage("No hay Mini 2 conectado. Enlázalo desde la pantalla de cámara.");
            return null;
        }
        return aircraft.getFlightController();
    }

    private boolean onGround(DJIFlightController controller, String operation) {
        DJIFlightControllerCurrentState state = controller.getCurrentState();
        if (state != null && (state.isFlying() || state.areMotorsOn())) {
            setMessage(operation + " bloqueada: los motores están encendidos o el dron está en vuelo.");
            return false;
        }
        return true;
    }

    private void confirmCompassCalibration() {
        DJIFlightController controller = controller();
        if (controller == null || !onGround(controller, "Calibración de brújula")) return;
        new AlertDialog.Builder(this)
                .setTitle("Calibrar brújula")
                .setMessage("Hazlo solo en tierra y si es necesario. Aléjate de autos, imanes y estructuras metálicas. Tras iniciar, gira el Mini 2 horizontalmente y luego verticalmente siguiendo las indicaciones de DJI. No enciendas los motores.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("INICIAR", (dialog, which) -> {
                    try {
                        DJICompass compass = controller.getCompass();
                        if (compass == null) {
                            setMessage("El SDK no expone la brújula de este producto.");
                            return;
                        }
                        compass.startCompassCalibration(this::showResult);
                        setMessage("Solicitud de calibración de brújula enviada al Mini 2.");
                    } catch (RuntimeException | LinkageError error) {
                        setMessage("No se pudo iniciar la calibración: " + safe(error.getMessage()));
                    }
                })
                .show();
    }

    private void confirmImuCalibration() {
        DJIFlightController controller = controller();
        if (controller == null || !onGround(controller, "Calibración IMU")) return;
        new AlertDialog.Builder(this)
                .setTitle("Calibrar IMU")
                .setMessage("Solo si el estado DJI lo recomienda. Asegura batería sobre 50%, motores apagados y el dron completamente quieto sobre una superficie nivelada. Puede tardar 5–10 minutos. No muevas ni interrumpas el proceso.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("INICIAR", (dialog, which) -> {
                    try {
                        controller.startIMUCalibration(this::showResult);
                        setMessage("Solicitud de calibración IMU enviada. Mantén el Mini 2 inmóvil hasta que termine.");
                    } catch (RuntimeException | LinkageError error) {
                        setMessage("No se pudo iniciar la calibración IMU: " + safe(error.getMessage()));
                    }
                })
                .show();
    }

    private void editRthAltitude() {
        DJIFlightController controller = controller();
        if (controller == null) return;
        controller.getGoHomeAltitude(new DJICommonCallbacks.DJICompletionCallbackWith<Float>() {
            @Override public void onSuccess(Float value) {
                runOnUiThread(() -> editNumber("Altura de regreso RTH (m)", value, 20, 500,
                        "m", next -> controller.setGoHomeAltitude(next, error -> showResult("Altura RTH", error))));
            }
            @Override public void onFailure(DJIError error) { showResult("Leer altura RTH", error); }
        });
    }

    private void editMaxHeight() {
        DJIFlightController controller = controller();
        if (controller == null) return;
        DJIFlightLimitation limitation = controller.getFlightLimitation();
        if (limitation == null) { setMessage("El firmware no expone límites de vuelo."); return; }
        limitation.getMaxFlightHeight(new DJICommonCallbacks.DJICompletionCallbackWith<Float>() {
            @Override public void onSuccess(Float value) {
                runOnUiThread(() -> editNumber("Límite de altura (m)", value, 20, 500,
                        "m", next -> limitation.setMaxFlightHeight(next,
                                error -> showResult("Límite de altura", error))));
            }
            @Override public void onFailure(DJIError error) { showResult("Leer límite de altura", error); }
        });
    }

    private void editMaxRadius() {
        DJIFlightController controller = controller();
        if (controller == null) return;
        DJIFlightLimitation limitation = controller.getFlightLimitation();
        if (limitation == null) { setMessage("El firmware no expone límites de vuelo."); return; }
        limitation.getMaxFlightRadius(new DJICommonCallbacks.DJICompletionCallbackWith<Float>() {
            @Override public void onSuccess(Float value) {
                runOnUiThread(() -> editNumber("Límite de distancia desde Home (m)", value, 15, 8000,
                        "m", next -> limitation.setMaxFlightRadius(next,
                                error -> showResult("Límite de distancia", error))));
            }
            @Override public void onFailure(DJIError error) { showResult("Leer límite de distancia", error); }
        });
    }

    private void setRadiusLimit(boolean enabled) {
        DJIFlightController controller = controller();
        if (controller == null) return;
        DJIFlightLimitation limitation = controller.getFlightLimitation();
        if (limitation == null) { setMessage("El firmware no expone el límite de distancia."); return; }
        if (enabled) {
            limitation.setMaxFlightRadiusLimitationEnabled(true,
                    error -> showResult("Activar límite de distancia", error));
        } else {
            confirmDisableRadiusLimit();
        }
    }

    private void confirmDisableRadiusLimit() {
        new AlertDialog.Builder(this)
                .setTitle("Desactivar límite de distancia")
                .setMessage("El dron podrá alejarse hasta otros límites de firmware o de zona. Mantén la línea visual y confirma que esta configuración es apropiada.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("DESACTIVAR", (dialog, which) -> {
                    DJIFlightController controller = controller();
                    if (controller == null) return;
                    DJIFlightLimitation limitation = controller.getFlightLimitation();
                    if (limitation == null) { setMessage("El firmware no expone este ajuste."); return; }
                    limitation.setMaxFlightRadiusLimitationEnabled(false,
                            error -> showResult("Desactivar límite de distancia", error));
                })
                .show();
    }

    private void confirmSetHome() {
        DJIFlightController controller = controller();
        if (controller == null || !onGround(controller, "Actualizar Home Point")) return;
        new AlertDialog.Builder(this)
                .setTitle("Actualizar punto de origen")
                .setMessage("Se usará la posición GPS actual del Mini 2 como Home Point. Confirma solo si el dron está en tierra y el GPS muestra una posición estable.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("ACTUALIZAR", (dialog, which) -> {
                    if (!onGround(controller, "Actualizar Home Point")) return;
                    controller.setHomeLocationUsingAircraftCurrentLocation(
                            error -> showResult("Actualizar Home Point", error));
                })
                .show();
    }

    private void confirmGoHome() {
        DJIFlightController controller = controller();
        if (controller == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Regresar al punto de origen")
                .setMessage("El Mini 2 iniciará RTH hacia el Home Point registrado. Comprueba que el punto sea correcto, que la altura RTH supere los obstáculos y que el área de retorno esté despejada.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("INICIAR RTH", (dialog, which) ->
                        controller.goHome(error -> showResult("Regreso RTH", error)))
                .show();
    }

    private void takePhoto() {
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) { setMessage("Conecta el Mini 2 para tomar una foto."); return; }
        DJICamera camera = aircraft.getCamera();
        if (camera == null) { setMessage("La cámara DJI no está disponible."); return; }
        try {
            camera.setMode(DJICameraSettingsDef.CameraMode.SHOOT_PHOTO, modeError -> {
                if (modeError != null) { showResult("Cambiar a modo foto", modeError); return; }
                camera.startShootPhoto(DJICameraSettingsDef.CameraShootPhotoMode.SINGLE,
                        error -> showResult("Foto en microSD", error));
            });
        } catch (RuntimeException | LinkageError error) {
            setMessage("No se pudo tomar la foto: " + safe(error.getMessage()));
        }
    }

    private void setVideoQuality(boolean fourK) {
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) { setMessage("Conecta el Mini 2 para configurar la cámara."); return; }
        DJICamera camera = aircraft.getCamera();
        if (camera == null) { setMessage("La cámara DJI no está disponible."); return; }
        DJICameraSettingsDef.CameraVideoResolution resolution = fourK
                ? DJICameraSettingsDef.CameraVideoResolution.Resolution_3840x2160
                : DJICameraSettingsDef.CameraVideoResolution.Resolution_1920x1080;
        DJICameraSettingsDef.CameraVideoFrameRate frameRate = fourK
                ? DJICameraSettingsDef.CameraVideoFrameRate.FrameRate_30FPS
                : DJICameraSettingsDef.CameraVideoFrameRate.FrameRate_60FPS;
        try {
            camera.setMode(DJICameraSettingsDef.CameraMode.RECORD_VIDEO, modeError -> {
                if (modeError != null) { showResult("Cambiar modo de video", modeError); return; }
                camera.setVideoResolutionAndFrameRate(resolution, frameRate,
                        error -> showResult(fourK ? "Configurar video 4K/30" : "Configurar video 1080p/60", error));
            });
        } catch (RuntimeException | LinkageError error) {
            setMessage("No se pudo cambiar la calidad: " + safe(error.getMessage()));
        }
    }

    private void toggleSdRecording() {
        if (commandPending) return;
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) { setMessage("Conecta el Mini 2 para grabar en la microSD."); return; }
        DJICamera camera = aircraft.getCamera();
        if (camera == null) { setMessage("La cámara DJI no está disponible."); return; }
        commandPending = true;
        if (sdRecording) {
            camera.stopRecordVideo(error -> runOnUiThread(() -> {
                commandPending = false;
                if (error == null) {
                    sdRecording = false;
                    sdRecordText.setText("Video nativo DJI: detenido");
                    sdRecordButton.setText("GRABAR EN MICROSD");
                }
                showResult("Detener video DJI", error);
            }));
            return;
        }
        camera.setMode(DJICameraSettingsDef.CameraMode.RECORD_VIDEO, modeError -> {
            if (modeError != null) {
                runOnUiThread(() -> { commandPending = false; showResult("Cambiar modo de video", modeError); });
                return;
            }
            camera.startRecordVideo(error -> runOnUiThread(() -> {
                commandPending = false;
                if (error == null) {
                    sdRecording = true;
                    sdRecordText.setText("Video nativo DJI: grabando en la microSD");
                    sdRecordButton.setText("DETENER VIDEO DJI");
                }
                showResult("Iniciar video DJI", error);
            }));
        });
    }

    private void stopSdRecording(boolean leavePage) {
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) {
            sdRecording = false;
            if (leavePage) finish();
            return;
        }
        DJICamera camera = aircraft.getCamera();
        if (camera == null) {
            sdRecording = false;
            if (leavePage) finish();
            return;
        }
        commandPending = true;
        camera.stopRecordVideo(error -> runOnUiThread(() -> {
            commandPending = false;
            if (error == null) {
                sdRecording = false;
                sdRecordText.setText("Video nativo DJI: detenido");
                sdRecordButton.setText("GRABAR EN MICROSD");
                showResult("Detener video DJI", null);
                if (leavePage) finish();
            } else {
                showResult("Detener video DJI", error);
            }
        }));
    }

    private void editNumber(String title, float current, float min, float max, String unit,
                            Consumer<Float> apply) {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setText(String.format(Locale.US, "%.0f", current));
        field.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(String.format(Locale.getDefault(),
                        "Valor actual: %.0f %s. Rango aceptado por esta pantalla: %.0f–%.0f %s. Ajusta según obstáculos y normativa local.",
                        current, unit, min, max, unit))
                .setView(field)
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("GUARDAR", (dialog, which) -> {
                    try {
                        float value = Float.parseFloat(field.getText().toString().trim());
                        if (value < min || value > max) {
                            setMessage("Valor fuera del rango " + min + "–" + max + " " + unit + ".");
                            return;
                        }
                        apply.accept(value);
                    } catch (NumberFormatException error) {
                        setMessage("Escribe un valor numérico válido.");
                    }
                })
                .show();
    }

    private void showResult(String operation, DJIError error) {
        runOnUiThread(() -> {
            setMessage(operation + (error == null ? ": operación aceptada por el SDK."
                    : " no completada: " + String.valueOf(error)));
        });
    }

    private void setMessage(String value) {
        if (actionText != null) actionText.setText(value);
    }

    private LinearLayout card() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(12), dp(14), dp(14));
        GradientDrawable background = new GradientDrawable();
        background.setColor(PANEL);
        background.setCornerRadius(dp(13));
        background.setStroke(dp(1), 0x335F8588);
        panel.setBackground(background);
        return panel;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private Button button(String label, Runnable action) {
        Button view = new Button(this);
        view.setText(label);
        view.setTextColor(TEXT);
        view.setTextSize(13);
        view.setAllCaps(false);
        view.setGravity(Gravity.CENTER);
        view.setBackground(roundRect(0xFF21434B, 0x334E6873));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private GradientDrawable roundRect(int color, int strokeColor) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(9));
        shape.setStroke(dp(1), strokeColor);
        return shape;
    }

    private LinearLayout.LayoutParams spaced(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(left, top, right, bottom);
        return params;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private String safe(Object value) {
        return value == null ? "—" : String.valueOf(value);
    }
}
