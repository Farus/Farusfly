package cl.farus.farusfly;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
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
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.graphics.drawable.GradientDrawable;
import java.io.File;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.io.InputStream;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;
import java.util.function.Consumer;

import androidx.core.content.FileProvider;

import dji.common.battery.BatteryState;
import dji.common.camera.SettingsDefinitions;
import dji.common.camera.ResolutionAndFrameRate;
import dji.common.error.DJIError;
import dji.common.flightcontroller.FlightControllerState;
import dji.common.model.LocationCoordinate2D;
import dji.common.util.CommonCallbacks;
import dji.sdk.base.BaseProduct;
import dji.sdk.battery.Battery;
import dji.sdk.camera.Camera;
import dji.sdk.flightcontroller.Compass;
import dji.sdk.flightcontroller.FlightController;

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
    private boolean flightCommandPending;
    private FlightController activeController;
    private Battery activeBattery;
    private volatile FlightControllerState latestState;
    private volatile BatteryState latestBattery;
    private final BatteryState.Callback batteryCallback = new BatteryState.Callback() {
        @Override public void onUpdate(BatteryState state) {
            latestBattery = state;
        }
    };
    private TextView routeSummary;
    private TextView logText;
    private RoutePreviewView routePreview;
    private final List<RoutePoint> routePoints = new ArrayList<>();
    private static final int REQUEST_GPX = 740;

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

        LinearLayout flightCard = card();
        flightCard.addView(text("VUELO MANUAL", 13, MINT, true));
        flightCard.addView(text("Comandos reales al Mini 2. Cada uno pide confirmación. El pilotaje manual se hace con los sticks del RC-N1; la IA solo avisa y no controla el dron.", 12, MUTED, false),
                spaced(0, dp(6), 0, dp(8)));
        flightCard.addView(button("DESPEGAR", this::confirmTakeOff),
                spaced(0, 0, 0, dp(7)));
        flightCard.addView(button("ATERRIZAR", this::confirmLanding),
                spaced(0, 0, 0, dp(7)));
        flightCard.addView(button("REGRESAR AL PUNTO DE ORIGEN (RTH)", this::confirmGoHome),
                spaced(0, 0, 0, dp(7)));
        flightCard.addView(button("CANCELAR RTH", this::confirmCancelGoHome));
        root.addView(flightCard, spaced(0, 0, 0, dp(12)));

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
        safetyCard.addView(button("ACTUALIZAR PUNTO DE ORIGEN", this::confirmSetHome));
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

        LinearLayout routeCard = card();
        routeCard.addView(text("RUTA GPS · ARCHIVO GPX", 13, MINT, true));
        routeCard.addView(text("Importa una ruta de bici ya grabada y revisa su trazado antes del vuelo.", 12, MUTED, false),
                spaced(0, dp(6), 0, dp(8)));
        routeCard.addView(button("IMPORTAR RUTA GPX", this::chooseGpx),
                spaced(0, 0, 0, dp(8)));
        routeSummary = text("Sin ruta cargada", 12, TEXT, false);
        routeCard.addView(routeSummary, spaced(0, 0, 0, dp(8)));
        routePreview = new RoutePreviewView();
        routeCard.addView(routePreview, new LinearLayout.LayoutParams(-1, dp(180)));
        routeCard.addView(text("En el Mini 2, esta vista sirve para revisar la ruta. El SDK V4 no admite misiones Waypoint para este modelo; la ruta no se envía como piloto automático.", 12, MUTED, false),
                spaced(0, dp(8), 0, 0));
        root.addView(routeCard, spaced(0, 0, 0, dp(12)));

        LinearLayout logCard = card();
        logCard.addView(text("REGISTRO DE SESIÓN", 13, MINT, true));
        logCard.addView(text("Evidencia local de la sesión en JSONL (inicio, conexión, eventos de la IA). No incluye video ni la clave DJI. Puedes compartir el último archivo con tu PC o correo.", 12, MUTED, false),
                spaced(0, dp(6), 0, dp(8)));
        logText = text("Comprobando registros guardados…", 12, TEXT, false);
        logCard.addView(logText, spaced(0, 0, 0, dp(8)));
        logCard.addView(button("COMPARTIR ÚLTIMO REGISTRO", this::shareLatestSession));
        root.addView(logCard, spaced(0, 0, 0, dp(12)));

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
        updateLogSummary();
        handler.removeCallbacks(refreshTask);
        handler.post(refreshTask);
    }

    private void updateLogSummary() {
        if (logText == null) return;
        logText.setText(SessionFiles.describe(SessionRecorder.sessionsFolder(this)));
    }

    private void shareLatestSession() {
        File folder = SessionRecorder.sessionsFolder(this);
        File latest = SessionFiles.latest(folder);
        if (latest == null) {
            updateLogSummary();
            logText.setText("Aún no hay registros de sesión guardados.");
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", latest);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.putExtra(Intent.EXTRA_SUBJECT, "Registro de sesión FarusFly · " + latest.getName());
            send.putExtra(Intent.EXTRA_TEXT,
                    "Registro local de sesión FarusFly (JSONL). Sin video ni clave DJI.");
            send.setClipData(android.content.ClipData.newUri(getContentResolver(), "sesión", uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Compartir registro de sesión"));
        } catch (RuntimeException error) {
            String detail = error.getMessage() == null
                    ? error.getClass().getSimpleName() : error.getMessage();
            logText.setText("No se pudo compartir el registro: " + detail
                    + "\nPuedes copiar la carpeta Android/data/cl.farus.farusfly/files/sessions/ por USB.");
        }
    }

    @Override protected void onPause() {
        handler.removeCallbacks(refreshTask);
        if (activeController != null) {
            try { activeController.setStateCallback(null); } catch (RuntimeException ignored) { }
            activeController = null;
            latestState = null;
        }
        if (activeBattery != null) {
            try { activeBattery.setStateCallback(null); } catch (RuntimeException ignored) { }
            activeBattery = null;
            latestBattery = null;
        }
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
            FlightController controller = aircraft.getFlightController();
            if (controller == null) {
                connectionText.setText("Controlador de vuelo no disponible.");
                return;
            }
            if (activeController != controller) {
                if (activeController != null) {
                    try { activeController.setStateCallback(null); } catch (RuntimeException ignored) { }
                }
                activeController = controller;
                controller.setStateCallback(new FlightControllerState.Callback() {
                    @Override public void onUpdate(FlightControllerState state) {
                        latestState = state;
                    }
                });
            }
            Battery battery = aircraft.getBattery();
            if (battery != null && activeBattery != battery) {
                if (activeBattery != null) {
                    try { activeBattery.setStateCallback(null); } catch (RuntimeException ignored) { }
                }
                activeBattery = battery;
                battery.setStateCallback(batteryCallback);
            }
            FlightControllerState state = latestState;
            if (state == null) {
                connectionText.setText("Conectado: " + String.valueOf(aircraft.getModel()));
                telemetryText.setText("Esperando telemetría GPS del Mini 2…");
                return;
            }
            double altitude = state.getAircraftLocation() == null
                    ? 0.0 : state.getAircraftLocation().getAltitude();
            double distance = 0.0;
            try {
                LocationCoordinate2D home = state.getHomeLocation();
                if (state.getAircraftLocation() != null && home != null && state.isHomeLocationSet()) {
                    distance = GeoMath.distanceMeters(home.getLatitude(), home.getLongitude(),
                            state.getAircraftLocation().getLatitude(),
                            state.getAircraftLocation().getLongitude());
                }
            } catch (RuntimeException ignored) { }
            float speed = FlightTelemetry.horizontalSpeed(state.getVelocityX(), state.getVelocityY());
            BatteryState batteryState = latestBattery;
            int batteryPercent = batteryState == null ? -1 : batteryState.getChargeRemainingInPercent();
            String rth = state.isGoingHome()
                    ? "RTH ACTIVO (" + safe(state.getGoHomeExecutionState()) + ")" : "inactivo";
            Compass compass = controller.getCompass();
            String heading = compass == null ? "—"
                    : String.format(Locale.getDefault(), "%.0f°", compass.getHeading());
            String compassState = compass == null ? "no disponible"
                    : String.valueOf(compass.getCalibrationState());
            connectionText.setText("Conectado: " + String.valueOf(aircraft.getModel()));
            telemetryText.setText(String.format(Locale.getDefault(),
                    "%s   ·   GPS: %s (%d satélites)   ·   Altura: %.1f m%nDistancia a Home: %.0f m   ·   Velocidad: %.1f m/s%nModo: %s   ·   Vuelo: %s   ·   Motores: %s%nBrújula: %s%nRTH: %s",
                    FlightTelemetry.batteryLabel(batteryPercent), safe(state.getGPSSignalLevel()),
                    state.getSatelliteCount(), altitude, distance, speed,
                    safe(state.getFlightModeString()), state.isFlying() ? "sí" : "no",
                    state.areMotorsOn() ? "encendidos" : "apagados",
                    compassState + " / " + heading, rth));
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

    private FlightController controller() {
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) {
            setMessage("No hay Mini 2 conectado. Enlázalo desde la pantalla de cámara.");
            return null;
        }
        return aircraft.getFlightController();
    }

    private boolean onGround(FlightController controller, String operation) {
        FlightControllerState state = latestState;
        if (state == null) {
            setMessage(operation + " bloqueada: aún no llega la telemetría del controlador.");
            return false;
        }
        if (state.isFlying() || state.areMotorsOn()) {
            setMessage(operation + " bloqueada: los motores están encendidos o el dron está en vuelo.");
            return false;
        }
        return true;
    }

    private void confirmCompassCalibration() {
        FlightController controller = controller();
        if (controller == null || !onGround(controller, "Calibración de brújula")) return;
        new AlertDialog.Builder(this)
                .setTitle("Calibrar brújula")
                .setMessage("Hazlo solo en tierra y si es necesario. Aléjate de autos, imanes y estructuras metálicas. Tras iniciar, gira el Mini 2 horizontalmente y luego verticalmente siguiendo las indicaciones de DJI. No enciendas los motores.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("INICIAR", (dialog, which) -> {
                    try {
                        Compass compass = controller.getCompass();
                        if (compass == null) {
                            setMessage("El SDK no expone la brújula de este producto.");
                            return;
                        }
                        compass.startCalibration(error -> showResult("Calibración de brújula", error));
                        setMessage("Solicitud de calibración de brújula enviada al Mini 2.");
                    } catch (RuntimeException | LinkageError error) {
                        setMessage("No se pudo iniciar la calibración: " + safe(error.getMessage()));
                    }
                })
                .show();
    }

    private void confirmImuCalibration() {
        FlightController controller = controller();
        if (controller == null || !onGround(controller, "Calibración IMU")) return;
        new AlertDialog.Builder(this)
                .setTitle("Calibrar IMU")
                .setMessage("Solo si el estado DJI lo recomienda. Asegura batería sobre 50%, motores apagados y el dron completamente quieto sobre una superficie nivelada. Puede tardar 5–10 minutos. No muevas ni interrumpas el proceso.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("INICIAR", (dialog, which) -> {
                    try {
                        controller.startIMUCalibration(error -> showResult("Calibración IMU", error));
                        setMessage("Solicitud de calibración IMU enviada. Mantén el Mini 2 inmóvil hasta que termine.");
                    } catch (RuntimeException | LinkageError error) {
                        setMessage("No se pudo iniciar la calibración IMU: " + safe(error.getMessage()));
                    }
                })
                .show();
    }

    private void editRthAltitude() {
        FlightController controller = controller();
        if (controller == null) return;
        controller.getGoHomeHeightInMeters(new CommonCallbacks.CompletionCallbackWith<Integer>() {
            @Override public void onSuccess(Integer value) {
                runOnUiThread(() -> editNumber("Altura de regreso RTH (m)", value, 20, 500,
                        "m", next -> controller.setGoHomeHeightInMeters(Math.round(next),
                                error -> showResult("Altura RTH", error))));
            }
            @Override public void onFailure(DJIError error) { showResult("Leer altura RTH", error); }
        });
    }

    private void editMaxHeight() {
        FlightController controller = controller();
        if (controller == null) return;
        controller.getMaxFlightHeight(new CommonCallbacks.CompletionCallbackWith<Integer>() {
            @Override public void onSuccess(Integer value) {
                runOnUiThread(() -> editNumber("Límite de altura (m)", value, 20, 500,
                        "m", next -> controller.setMaxFlightHeight(Math.round(next),
                                error -> showResult("Límite de altura", error))));
            }
            @Override public void onFailure(DJIError error) { showResult("Leer límite de altura", error); }
        });
    }

    private void editMaxRadius() {
        FlightController controller = controller();
        if (controller == null) return;
        controller.getMaxFlightRadius(new CommonCallbacks.CompletionCallbackWith<Integer>() {
            @Override public void onSuccess(Integer value) {
                runOnUiThread(() -> editNumber("Límite de distancia desde Home (m)", value, 15, 8000,
                        "m", next -> controller.setMaxFlightRadius(Math.round(next),
                                error -> showResult("Límite de distancia", error))));
            }
            @Override public void onFailure(DJIError error) { showResult("Leer límite de distancia", error); }
        });
    }

    private void setRadiusLimit(boolean enabled) {
        FlightController controller = controller();
        if (controller == null) return;
        if (enabled) {
            controller.setMaxFlightRadiusLimitationEnabled(true,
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
                    FlightController controller = controller();
                    if (controller != null) controller.setMaxFlightRadiusLimitationEnabled(false,
                            error -> showResult("Desactivar límite de distancia", error));
                })
                .show();
    }

    private void confirmSetHome() {
        FlightController controller = controller();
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

    private void confirmTakeOff() {
        if (flightCommandPending) { setMessage("Espera a que termine el comando de vuelo anterior."); return; }
        Aircraft aircraft = connectedAircraft();
        FlightController controller = aircraft == null ? null : aircraft.getFlightController();
        FlightControllerState state = latestState;
        String blocked = FlightTelemetry.takeoffBlockReason(controller != null, state != null,
                state != null && state.isFlying(), state != null && state.areMotorsOn());
        if (blocked != null) { setMessage("Despegue bloqueado: " + blocked); return; }
        int satellites = state.getSatelliteCount();
        new AlertDialog.Builder(this)
                .setTitle("Despegar el Mini 2")
                .setMessage("El Mini 2 encenderá los motores y despegará hasta unos 1,2 m. Confirma que el área está despejada, sin personas cerca, con GPS estable (" + satellites + " satélites) y que la normativa local permite el vuelo. Ten el RC-N1 listo para pilotar manualmente.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("DESPEGAR", (dialog, which) -> {
                    if (flightCommandPending) return;
                    flightCommandPending = true;
                    setMessage("Enviando despegue al Mini 2…");
                    try {
                        controller.startTakeoff(error -> runOnUiThread(() -> {
                            flightCommandPending = false;
                            showResult("Despegue", error);
                        }));
                    } catch (RuntimeException | LinkageError error) {
                        flightCommandPending = false;
                        setMessage("No se pudo enviar el despegue: " + safe(error.getMessage()));
                    }
                })
                .show();
    }

    private void confirmLanding() {
        if (flightCommandPending) { setMessage("Espera a que termine el comando de vuelo anterior."); return; }
        Aircraft aircraft = connectedAircraft();
        FlightController controller = aircraft == null ? null : aircraft.getFlightController();
        FlightControllerState state = latestState;
        String blocked = FlightTelemetry.landingBlockReason(controller != null, state != null,
                state != null && state.isFlying(), state != null && state.areMotorsOn());
        if (blocked != null) { setMessage("Aterrizaje bloqueado: " + blocked); return; }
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
                    setMessage(confirmationNeeded
                            ? "Confirmando aterrizaje en el Mini 2…"
                            : "Enviando aterrizaje al Mini 2…");
                    try {
                        if (confirmationNeeded) {
                            controller.confirmLanding(error -> runOnUiThread(() -> {
                                flightCommandPending = false;
                                showResult("Confirmar aterrizaje", error);
                            }));
                        } else {
                            controller.startLanding(error -> runOnUiThread(() -> {
                                flightCommandPending = false;
                                showResult("Aterrizaje", error);
                            }));
                        }
                    } catch (RuntimeException | LinkageError error) {
                        flightCommandPending = false;
                        setMessage("No se pudo enviar el aterrizaje: " + safe(error.getMessage()));
                    }
                })
                .show();
    }

    private void confirmGoHome() {
        if (flightCommandPending) { setMessage("Espera a que termine el comando de vuelo anterior."); return; }
        Aircraft aircraft = connectedAircraft();
        FlightController controller = aircraft == null ? null : aircraft.getFlightController();
        FlightControllerState state = latestState;
        String blocked = FlightTelemetry.rthBlockReason(controller != null, state != null,
                state != null && state.isFlying(), state != null && state.isGoingHome());
        if (blocked != null) { setMessage("RTH bloqueado: " + blocked); return; }
        new AlertDialog.Builder(this)
                .setTitle("Regresar al punto de origen")
                .setMessage("El Mini 2 iniciará RTH hacia el Home Point registrado. Comprueba que el punto sea correcto, que la altura RTH supere los obstáculos y que el área de retorno esté despejada.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("INICIAR RTH", (dialog, which) -> {
                    if (flightCommandPending) return;
                    flightCommandPending = true;
                    setMessage("Enviando regreso RTH al Mini 2…");
                    try {
                        controller.startGoHome(error -> runOnUiThread(() -> {
                            flightCommandPending = false;
                            showResult("Regreso RTH", error);
                        }));
                    } catch (RuntimeException | LinkageError error) {
                        flightCommandPending = false;
                        setMessage("No se pudo enviar el RTH: " + safe(error.getMessage()));
                    }
                })
                .show();
    }

    private void confirmCancelGoHome() {
        if (flightCommandPending) { setMessage("Espera a que termine el comando de vuelo anterior."); return; }
        Aircraft aircraft = connectedAircraft();
        FlightController controller = aircraft == null ? null : aircraft.getFlightController();
        boolean goingHome = latestState != null && latestState.isGoingHome();
        String blocked = FlightTelemetry.cancelRthBlockReason(controller != null, goingHome);
        if (blocked != null) { setMessage("Cancelar RTH: " + blocked); return; }
        new AlertDialog.Builder(this)
                .setTitle("Cancelar regreso RTH")
                .setMessage("El Mini 2 detendrá el regreso automático y quedará bajo tu control con el RC-N1 en la posición y altura actuales. Confirma que tienes control visual y estás listo para pilotar.")
                .setNegativeButton("NO CANCELAR", null)
                .setPositiveButton("CANCELAR RTH", (dialog, which) -> {
                    if (flightCommandPending) return;
                    flightCommandPending = true;
                    setMessage("Cancelando regreso RTH…");
                    try {
                        controller.cancelGoHome(error -> runOnUiThread(() -> {
                            flightCommandPending = false;
                            showResult("Cancelar RTH", error);
                        }));
                    } catch (RuntimeException | LinkageError error) {
                        flightCommandPending = false;
                        setMessage("No se pudo cancelar el RTH: " + safe(error.getMessage()));
                    }
                })
                .show();
    }

    private void takePhoto() {
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) { setMessage("Conecta el Mini 2 para tomar una foto."); return; }
        Camera camera = aircraft.getCamera();
        if (camera == null) { setMessage("La cámara DJI no está disponible."); return; }
        try {
            camera.setMode(SettingsDefinitions.CameraMode.SHOOT_PHOTO, modeError -> {
                if (modeError != null) { showResult("Cambiar a modo foto", modeError); return; }
                camera.startShootPhoto(error -> showResult("Foto en microSD", error));
            });
        } catch (RuntimeException | LinkageError error) {
            setMessage("No se pudo tomar la foto: " + safe(error.getMessage()));
        }
    }

    private void setVideoQuality(boolean fourK) {
        Aircraft aircraft = connectedAircraft();
        if (aircraft == null) { setMessage("Conecta el Mini 2 para configurar la cámara."); return; }
        Camera camera = aircraft.getCamera();
        if (camera == null) { setMessage("La cámara DJI no está disponible."); return; }
        SettingsDefinitions.VideoResolution resolution = fourK
                ? SettingsDefinitions.VideoResolution.RESOLUTION_3840x2160
                : SettingsDefinitions.VideoResolution.RESOLUTION_1920x1080;
        SettingsDefinitions.VideoFrameRate frameRate = fourK
                ? SettingsDefinitions.VideoFrameRate.FRAME_RATE_30_FPS
                : SettingsDefinitions.VideoFrameRate.FRAME_RATE_60_FPS;
        try {
            camera.setMode(SettingsDefinitions.CameraMode.RECORD_VIDEO, modeError -> {
                if (modeError != null) { showResult("Cambiar a modo de video", modeError); return; }
                camera.setVideoResolutionAndFrameRate(new ResolutionAndFrameRate(resolution, frameRate),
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
        Camera camera = aircraft.getCamera();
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
        camera.setMode(SettingsDefinitions.CameraMode.RECORD_VIDEO, modeError -> {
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
        Camera camera = aircraft.getCamera();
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

    private void chooseGpx() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "application/gpx+xml", "application/xml", "text/xml", "application/octet-stream"
        });
        startActivityForResult(intent, REQUEST_GPX);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_GPX || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            List<RoutePoint> parsed = parseGpx(uri);
            if (parsed.size() < 2) throw new IllegalArgumentException("El GPX debe contener al menos dos puntos de ruta.");
            routePoints.clear();
            routePoints.addAll(parsed);
            double km = routeDistanceKm(parsed);
            routeSummary.setText(String.format(Locale.getDefault(),
                    "%s%n%d puntos GPS · %.2f km",
                    safe(getContentResolver().getType(uri)), parsed.size(), km));
            routePreview.invalidate();
            setMessage("Ruta GPX cargada para revisión. No se ha enviado ningún comando de vuelo.");
        } catch (Exception error) {
            setMessage("No pude leer el GPX: " + safe(error.getMessage()));
        }
    }

    private List<RoutePoint> parseGpx(Uri uri) throws Exception {
        ArrayList<RoutePoint> points = new ArrayList<>();
        InputStream stream = getContentResolver().openInputStream(uri);
        if (stream == null) throw new IllegalArgumentException("No se pudo abrir el archivo.");
        try {
            XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
            parser.setInput(stream, "UTF-8");
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT && points.size() < 50000) {
                if (event == XmlPullParser.START_TAG && ("trkpt".equals(parser.getName()) || "rtept".equals(parser.getName()))) {
                    String latText = parser.getAttributeValue(null, "lat");
                    String lonText = parser.getAttributeValue(null, "lon");
                    if (latText != null && lonText != null) {
                        double lat = Double.parseDouble(latText);
                        double lon = Double.parseDouble(lonText);
                        if (lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180) {
                            points.add(new RoutePoint(lat, lon));
                        }
                    }
                }
                event = parser.next();
            }
        } finally {
            stream.close();
        }
        return points;
    }

    private double routeDistanceKm(List<RoutePoint> points) {
        double meters = 0;
        for (int i = 1; i < points.size(); i++) {
            RoutePoint a = points.get(i - 1), b = points.get(i);
            meters += GeoMath.distanceMeters(a.lat, a.lon, b.lat, b.lon);
        }
        return meters / 1000.0;
    }

    private static final class RoutePoint {
        final double lat, lon;
        RoutePoint(double lat, double lon) { this.lat = lat; this.lon = lon; }
    }

    private final class RoutePreviewView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        RoutePreviewView() { super(FlightToolsActivity.this); setBackground(roundRect(0xFF0A1B20, 0x335F8588)); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            paint.setColor(0x335F8588); paint.setStrokeWidth(dp(1)); paint.setStyle(Paint.Style.STROKE);
            for (int i = 1; i < 4; i++) {
                float x = w * i / 4f, y = h * i / 4f;
                canvas.drawLine(x, 0, x, h, paint); canvas.drawLine(0, y, w, y, paint);
            }
            if (routePoints.size() < 2) {
                paint.setStyle(Paint.Style.FILL); paint.setTextSize(dp(13)); paint.setColor(MUTED);
                canvas.drawText("La ruta GPX aparecerá aquí", dp(18), h / 2f, paint);
                return;
            }
            double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
            for (RoutePoint p : routePoints) {
                minLat = Math.min(minLat, p.lat); maxLat = Math.max(maxLat, p.lat);
                minLon = Math.min(minLon, p.lon); maxLon = Math.max(maxLon, p.lon);
            }
            double latSpan = Math.max(0.00001, maxLat - minLat), lonSpan = Math.max(0.00001, maxLon - minLon);
            float pad = dp(20);
            Path path = new Path();
            for (int i = 0; i < routePoints.size(); i++) {
                RoutePoint p = routePoints.get(i);
                float x = pad + (float)((p.lon - minLon) / lonSpan) * (w - pad * 2);
                float y = h - pad - (float)((p.lat - minLat) / latSpan) * (h - pad * 2);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(2)); paint.setColor(MINT);
            canvas.drawPath(path, paint);
            RoutePoint first = routePoints.get(0), last = routePoints.get(routePoints.size() - 1);
            float sx = pad + (float)((first.lon - minLon) / lonSpan) * (w - pad * 2);
            float sy = h - pad - (float)((first.lat - minLat) / latSpan) * (h - pad * 2);
            float ex = pad + (float)((last.lon - minLon) / lonSpan) * (w - pad * 2);
            float ey = h - pad - (float)((last.lat - minLat) / latSpan) * (h - pad * 2);
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF69E0A4); canvas.drawCircle(sx, sy, dp(5), paint);
            paint.setColor(0xFFFF8C82); canvas.drawCircle(ex, ey, dp(5), paint);
        }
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
