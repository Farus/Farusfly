package cl.farus.farusfly;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import java.util.Locale;

/**
 * Configurable shot-planning and practice studio.
 * Every path and gesture in this Activity is a local simulation; it never sends flight commands.
 */
public final class FlightStudioActivity extends Activity {
    private static final int BG = 0xFF0C232B;
    private static final int PANEL = 0xFF12313A;
    private static final int MINT = 0xFF8BE0CB;
    private static final int MUTED = 0xFFB7C9CB;
    private static final String[] SHOTS = {
            "Reverse Reveal AI (personalizado)", "Dronie", "Helix", "Rocket", "Circle", "Boomerang"
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable animation = this::advanceShot;
    private LinearLayout root;
    private TextView followSummary;
    private TextView shotSummary;
    private TextView exportSummary;
    private TextView gestureSummary;
    private TextView flightSummary;
    private TextView autonomousSummary;
    private FlightStudioPreview shotPreview;
    private FlightSimulatorView simulatorView;
    private SeekBar shotProgress;
    private Button playButton;
    private Spinner subjectSpinner;
    private SeekBar followDistance;
    private SeekBar followAltitude;
    private CheckBox verticalCheck;
    private CheckBox followAudioCheck;
    private CheckBox reverseCheck;
    private CheckBox reverseAudioCheck;
    private CheckBox exportVerticalCheck;
    private CheckBox export60Check;
    private CheckBox aiInterpolationCheck;
    private CheckBox aiAudioCheck;
    private float eastM;
    private float northM;
    private float altitudeM = 8f;
    private float stepM = 5f;
    private boolean playing;
    private final AutonomousFlightSimulator autonomousSimulator = new AutonomousFlightSimulator();
    private boolean autonomousPlaying;
    private Button autonomousButton;
    private final Runnable autonomousAnimation = this::advanceAutonomousSimulator;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(20), dp(18), dp(32));
        root.setBackgroundColor(BG);
        scroll.addView(root);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(scroll);

        addText(root, "FARUSFLY STUDIO", 13, MINT, true);
        addText(root, "Perfiles, QuickShots y práctica", 27, Color.WHITE, true);
        addText(root, "Ajusta una toma y ensáyala en pantalla. El Studio no transmite órdenes de vuelo.",
                15, MUTED, false);
        addSafetyNotice();
        buildFollowProfile();
        buildQuickShots();
        buildFlightSimulator();
        buildExportPlanner();
        buildOwnerAndGestureDemo();
    }

    private void addSafetyNotice() {
        TextView notice = addPanel(root);
        notice.setText("MODO PRÁCTICA · CONTROL DJI BLOQUEADO\n"
                + "DJI Mini 2 no tiene sensores frontales, traseros ni laterales para evitar obstáculos. "
                + "Las rutas aquí son ejemplos visuales; las funciones automáticas no despegan el dron.");
        notice.setTextColor(0xFFFFD99A);
        notice.setTextSize(14);
    }

    private void buildFollowProfile() {
        addHeader("1 · Seguimiento configurable");
        addText(root, "Perfil para bicicleta o motocicleta", 15, MUTED, false);
        subjectSpinner = new Spinner(this);
        subjectSpinner.setAdapter(adapter(new String[]{"Bicicleta", "Motocicleta"}));
        android.content.SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        subjectSpinner.setSelection(preferences.getInt("follow_subject", 0));
        addToRoot(subjectSpinner);
        int savedDistance = getPreferences(MODE_PRIVATE).getInt("follow_distance", 15);
        int savedAltitude = getPreferences(MODE_PRIVATE).getInt("follow_altitude", 8);
        followDistance = addRange("Separación horizontal objetivo", 5, 40, savedDistance,
                value -> refreshFollowSummary());
        followAltitude = addRange("Altura relativa al despegue", 0, 25, savedAltitude,
                value -> refreshFollowSummary());
        verticalCheck = new CheckBox(this);
        verticalCheck.setText("Planificar encuadre vertical 9:16");
        verticalCheck.setTextColor(Color.WHITE);
        verticalCheck.setChecked(preferences.getBoolean("follow_vertical", true));
        addToRoot(verticalCheck);
        followAudioCheck = new CheckBox(this);
        followAudioCheck.setText("Incluir micrófono del teléfono en el plan");
        followAudioCheck.setTextColor(Color.WHITE);
        followAudioCheck.setChecked(preferences.getBoolean("follow_audio", true));
        addToRoot(followAudioCheck);
        followSummary = addPanel(root);
        Button save = button("Guardar perfil de práctica", () -> saveFollowProfile());
        addToRoot(save);
        refreshFollowSummary();
        verticalCheck.setOnCheckedChangeListener((button, checked) -> refreshFollowSummary());
        followAudioCheck.setOnCheckedChangeListener((button, checked) -> refreshFollowSummary());
        subjectSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                refreshFollowSummary();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
    }

    private void refreshFollowSummary() {
        if (followSummary == null || followDistance == null || followAltitude == null) return;
        String subject = subjectSpinner == null || subjectSpinner.getSelectedItem() == null
                ? "objetivo" : subjectSpinner.getSelectedItem().toString().toLowerCase(Locale.ROOT);
        followSummary.setText(String.format(Locale.forLanguageTag("es-CL"),
                "PERFIL: %s\nSeparación de referencia: %d m horizontal · altura: %d m sobre el despegue\n"
                        + "Formato: %s · Micrófono: %s\n"
                        + "Estado: perfil guardado para simulación; no ejecuta seguimiento autónomo.",
                subject, followDistance.getProgress() + 5, followAltitude.getProgress(),
                verticalCheck != null && verticalCheck.isChecked() ? "9:16" : "16:9",
                followAudioCheck != null && followAudioCheck.isChecked() ? "incluido" : "desactivado"));
    }

    private void saveFollowProfile() {
        getPreferences(MODE_PRIVATE).edit()
                .putInt("follow_distance", followDistance.getProgress() + 5)
                .putInt("follow_altitude", followAltitude.getProgress())
                .putInt("follow_subject", subjectSpinner.getSelectedItemPosition())
                .putBoolean("follow_vertical", verticalCheck.isChecked())
                .putBoolean("follow_audio", followAudioCheck.isChecked())
                .apply();
        refreshFollowSummary();
        toast("Perfil guardado en este teléfono.");
    }

    private void buildQuickShots() {
        addHeader("2 · QuickShots con ejemplos");
        addText(root, "Elige una trayectoria y reprodúcela como simulación.", 15, MUTED, false);
        Spinner shotSpinner = new Spinner(this);
        shotSpinner.setAdapter(adapter(SHOTS));
        addToRoot(shotSpinner);

        shotPreview = new FlightStudioPreview(this);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(230));
        previewParams.topMargin = dp(8);
        previewParams.bottomMargin = dp(8);
        shotPreview.setBackgroundColor(PANEL);
        root.addView(shotPreview, previewParams);

        shotSummary = addPanel(root);
        shotProgress = new SeekBar(this);
        shotProgress.setMax(100);
        addToRoot(shotProgress);
        shotProgress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                updateShotPreview(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { pauseShot(); }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        playButton = button("▶ Reproducir ejemplo", () -> toggleShot());
        addToRoot(playButton);
        shotSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                pauseShot();
                shotProgress.setProgress(0);
                refreshShotSummary(SHOTS[position]);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        refreshShotSummary(SHOTS[0]);
    }

    private void refreshShotSummary(String selected) {
        if (shotSummary == null) return;
        boolean custom = selected.startsWith("Reverse Reveal");
        if (custom) {
            shotSummary.setText("REVERSE REVEAL AI · PERFIL SOLICITADO\n"
                    + "Inicio: 15 m horizontal / 8 m de altura · Final: 40 m / 25 m · Duración: 20 s\n"
                    + "Reproducción de video invertida: sí · Micrófono incluido: "
                    + (reverseAudioCheck == null || reverseAudioCheck.isChecked() ? "sí" : "no")
                    + "\nLa trayectoria se ensaya aquí. La inversión y mejora de audio requieren postproducción.");
            if (reverseCheck == null) {
                reverseCheck = new CheckBox(this);
                reverseCheck.setText("Marcar inversión de video para exportación");
                reverseCheck.setChecked(true);
                reverseCheck.setTextColor(Color.WHITE);
                addToRoot(reverseCheck);
                reverseAudioCheck = new CheckBox(this);
                reverseAudioCheck.setText("Marcar audio para mejora IA");
                reverseAudioCheck.setChecked(true);
                reverseAudioCheck.setTextColor(Color.WHITE);
                addToRoot(reverseAudioCheck);
                reverseCheck.setOnCheckedChangeListener((button, checked) -> refreshShotSummary(SHOTS[0]));
                reverseAudioCheck.setOnCheckedChangeListener((button, checked) -> refreshShotSummary(SHOTS[0]));
            }
            reverseCheck.setVisibility(View.VISIBLE);
            reverseAudioCheck.setVisibility(View.VISIBLE);
        } else {
            shotSummary.setText("QUICKSHOT OFICIAL · " + selected.toUpperCase(Locale.ROOT)
                    + "\nEjemplo didáctico de la trayectoria. Inícialo en DJI Fly si el firmware y las condiciones lo permiten."
                    + "\nEsta aplicación no inicia QuickShots ni controla el dron.");
            if (reverseCheck != null) {
                reverseCheck.setVisibility(View.GONE);
                reverseAudioCheck.setVisibility(View.GONE);
            }
        }
        updateShotPreview(shotProgress == null ? 0 : shotProgress.getProgress());
    }

    private void updateShotPreview(int progress) {
        if (shotPreview == null) return;
        String mode = SHOTS[0];
        if (root != null) {
            for (int i = 0; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                if (child instanceof Spinner && child != subjectSpinner) {
                    Object item = ((Spinner) child).getSelectedItem();
                    if (item != null) mode = item.toString();
                    break;
                }
            }
        }
        shotPreview.setScene(mode, progress / 100f);
    }

    private void toggleShot() {
        if (playing) { pauseShot(); return; }
        if (shotProgress.getProgress() >= 100) shotProgress.setProgress(0);
        playing = true;
        playButton.setText("Ⅱ Pausar ejemplo");
        handler.postDelayed(animation, 200);
    }

    private void advanceShot() {
        if (!playing || shotProgress == null) return;
        int next = shotProgress.getProgress() + 1;
        if (next >= 100) {
            shotProgress.setProgress(100);
            pauseShot();
            return;
        }
        shotProgress.setProgress(next);
        handler.postDelayed(animation, 200);
    }

    private void pauseShot() {
        playing = false;
        handler.removeCallbacks(animation);
        if (playButton != null) playButton.setText("▶ Reproducir ejemplo");
    }

    private void buildFlightSimulator() {
        addHeader("3 · Simulador de vuelo");
        addText(root, "Practica el movimiento en un plano local con medidas relativas al punto de despegue.",
                15, MUTED, false);
        simulatorView = new FlightSimulatorView(this);
        LinearLayout.LayoutParams mapParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(250));
        mapParams.topMargin = dp(8);
        mapParams.bottomMargin = dp(8);
        root.addView(simulatorView, mapParams);
        flightSummary = addPanel(root);
        addRange("Paso de práctica por toque", 1, 10, 5, value -> {
            stepM = value;
            refreshFlightSummary();
        });
        LinearLayout row1 = row();
        addButton(row1, "↑ Adelante", () -> { northM += stepM; refreshFlightSummary(); });
        addButton(row1, "↓ Atrás", () -> { northM -= stepM; refreshFlightSummary(); });
        addToRoot(row1);
        LinearLayout row2 = row();
        addButton(row2, "← Izquierda", () -> { eastM -= stepM; refreshFlightSummary(); });
        addButton(row2, "Derecha →", () -> { eastM += stepM; refreshFlightSummary(); });
        addToRoot(row2);
        LinearLayout row3 = row();
        addButton(row3, "Subir 1 m", () -> { altitudeM = Math.min(120, altitudeM + 1); refreshFlightSummary(); });
        addButton(row3, "Bajar 1 m", () -> { altitudeM = Math.max(0, altitudeM - 1); refreshFlightSummary(); });
        addButton(row3, "Reiniciar", () -> { eastM = 0; northM = 0; altitudeM = 8; refreshFlightSummary(); });
        addToRoot(row3);
        refreshFlightSummary();

        addText(root, "AUTONOMÍA VIRTUAL AISLADA", 15, MINT, true);
        addText(root, "Sigue un objetivo virtual a 5 m de altura y evita obstáculos conocidos del escenario. "
                        + "No usa cámara, GPS ni SDK DJI.", 14, MUTED, false);
        autonomousSummary = addPanel(root);
        autonomousButton = button("▶ Iniciar autonomía virtual", this::toggleAutonomousSimulator);
        addToRoot(autonomousButton);
        Button resetAutonomous = button("Reiniciar escenario virtual", this::resetAutonomousSimulator);
        addToRoot(resetAutonomous);
        showAutonomousState(autonomousSimulator.reset());
    }

    private void toggleAutonomousSimulator() {
        autonomousPlaying = !autonomousPlaying;
        autonomousButton.setText(autonomousPlaying
                ? "Ⅱ Pausar autonomía virtual" : "▶ Continuar autonomía virtual");
        handler.removeCallbacks(autonomousAnimation);
        if (autonomousPlaying) handler.post(autonomousAnimation);
    }

    private void advanceAutonomousSimulator() {
        if (!autonomousPlaying) return;
        showAutonomousState(autonomousSimulator.step(0.1));
        handler.postDelayed(autonomousAnimation, 100L);
    }

    private void resetAutonomousSimulator() {
        autonomousPlaying = false;
        handler.removeCallbacks(autonomousAnimation);
        if (autonomousButton != null) autonomousButton.setText("▶ Iniciar autonomía virtual");
        showAutonomousState(autonomousSimulator.reset());
    }

    private void showAutonomousState(AutonomousFlightSimulator.Snapshot snapshot) {
        if (simulatorView != null) simulatorView.setAutonomousState(snapshot);
        if (autonomousSummary != null) {
            autonomousSummary.setText(String.format(Locale.forLanguageTag("es-CL"),
                    "%s\nDron virtual N %.1f / E %.1f m · objetivo N %.1f / E %.1f m\n"
                            + "Separación mínima virtual %.1f m · colisión: %s\n"
                            + "SALIDA DJI: BLOQUEADA · simulación local únicamente.",
                    snapshot.state, snapshot.droneNorthM, snapshot.droneEastM,
                    snapshot.targetNorthM, snapshot.targetEastM,
                    snapshot.minimumClearanceM, snapshot.collision ? "SÍ" : "NO"));
        }
    }

    private void refreshFlightSummary() {
        float horizontal = (float) Math.hypot(eastM, northM);
        if (flightSummary != null) {
            flightSummary.setText(String.format(Locale.US,
                    "Dron virtual · distancia horizontal %.1f m · altura relativa %.1f m\n"
                            + "Coordenadas GPS reales: no usadas · órdenes al Mini 2: ninguna.",
                    horizontal, altitudeM));
        }
        if (simulatorView != null) simulatorView.setPosition(eastM, northM, altitudeM);
    }

    private void buildExportPlanner() {
        addHeader("4 · Vertical, 4K y cámara lenta");
        addText(root, "Configura un preset de edición para el video capturado. La selección no transforma ni guarda un archivo procesado.",
                15, MUTED, false);
        exportVerticalCheck = new CheckBox(this);
        exportVerticalCheck.setText("Preparar encuadre vertical 9:16");
        exportVerticalCheck.setChecked(true);
        exportVerticalCheck.setTextColor(Color.WHITE);
        addToRoot(exportVerticalCheck);
        export60Check = new CheckBox(this);
        export60Check.setText("Preparar salida a 60 fps");
        export60Check.setTextColor(Color.WHITE);
        addToRoot(export60Check);
        aiInterpolationCheck = new CheckBox(this);
        aiInterpolationCheck.setText("Solicitar interpolación IA 30 → 60 fps");
        aiInterpolationCheck.setTextColor(Color.WHITE);
        addToRoot(aiInterpolationCheck);
        aiAudioCheck = new CheckBox(this);
        aiAudioCheck.setText("Solicitar mejora IA de audio del micrófono");
        aiAudioCheck.setChecked(true);
        aiAudioCheck.setTextColor(Color.WHITE);
        addToRoot(aiAudioCheck);
        exportSummary = addPanel(root);
        View.OnClickListener refresh = view -> refreshExportSummary();
        exportVerticalCheck.setOnClickListener(refresh);
        export60Check.setOnClickListener(refresh);
        aiInterpolationCheck.setOnClickListener(refresh);
        aiAudioCheck.setOnClickListener(refresh);
        refreshExportSummary();
    }

    private void refreshExportSummary() {
        if (exportSummary == null) return;
        String aspect = exportVerticalCheck != null && exportVerticalCheck.isChecked()
                ? "9:16 (crop al centro; 4K horizontal no equivale a detalle nativo 4K vertical)" : "16:9";
        String fps = export60Check != null && export60Check.isChecked()
                ? (aiInterpolationCheck != null && aiInterpolationCheck.isChecked()
                    ? "60 fps solicitado con interpolación IA" : "60 fps solicitado")
                : "frecuencia original";
        exportSummary.setText("PRESET: " + aspect + " · " + fps
                + "\nLímite de cámara Mini 2: 4K y 2.7K hasta 30 fps; 1080p hasta 60 fps. "
                + "La captura MP4 actual guarda la vista previa a 1280×720 y 12 fps; no crea 4K vertical "
                + "ni interpola cuadros por IA. Para conservar la grabación 4K original, grábala en la microSD "
                + "del dron y procésala después.\n"
                + "Audio: " + (aiAudioCheck != null && aiAudioCheck.isChecked()
                    ? "se graba desde el micrófono del teléfono; reducción IA no instalada."
                    : "micrófono desactivado en el preset."));
    }

    private void buildOwnerAndGestureDemo() {
        addHeader("5 · Propietario y gestos");
        addText(root, "Ensaya el flujo sin cámara ni aeronave. Los gestos de prueba solo cambian el texto de esta pantalla.",
                15, MUTED, false);
        Button enroll = button("Preparar reconocimiento del propietario", () ->
                new AlertDialog.Builder(this)
                        .setTitle("Reconocimiento local")
                        .setMessage("Esta compilación no contiene identificación biométrica ni un modelo de gestos. "
                                + "El Mini 2 no recibirá comandos. Para uso real se requiere inscripción local con consentimiento, "
                                + "un modelo ejecutado en el teléfono y validación de pérdida de objetivo.")
                        .setPositiveButton("Entendido", null)
                        .show());
        addToRoot(enroll);
        gestureSummary = addPanel(root);
        addButton(root, "Simular gesto: palma abierta", () ->
                showGesture("Palma abierta", "Pausar o cancelar toma"), true);
        addButton(root, "Simular gesto: brazos extendidos", () ->
                showGesture("Brazos extendidos", "Iniciar perfil de seguimiento"), true);
        addButton(root, "Simular gesto: brazo elevado", () ->
                showGesture("Brazo elevado", "Solicitar ascenso y alejamiento"), true);
        gestureSummary.setText("Estado: gestos y propietario no reconocidos por cámara en esta versión.");
    }

    private void showGesture(String gesture, String action) {
        gestureSummary.setText("DEMO · gesto simulado: " + gesture + "\nAcción ilustrativa: " + action
                + "\nNo se detectó una mano y no se envió una orden de vuelo.");
    }

    private SeekBar addRange(String title, int min, int max, int initial,
                             java.util.function.IntConsumer onChanged) {
        TextView heading = addText(root, "", 14, Color.WHITE, false);
        SeekBar seek = new SeekBar(this);
        seek.setMax(max - min);
        seek.setProgress(Math.max(0, Math.min(max - min, initial - min)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        root.addView(seek, params);
        Runnable update = () -> {
            int value = seek.getProgress() + min;
            heading.setText(title + ": " + value + (title.contains("altura") ? " m" : " m"));
            onChanged.accept(value);
        };
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) { update.run(); }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        update.run();
        return seek;
    }

    private ArrayAdapter<String> adapter(String[] values) {
        ArrayAdapter<String> result = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, values);
        result.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return result;
    }

    private void addHeader(String title) {
        TextView header = addText(root, title, 20, MINT, true);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) header.getLayoutParams();
        params.topMargin = dp(22);
        header.setLayoutParams(params);
    }

    private TextView addPanel(LinearLayout parent) {
        TextView view = new TextView(this);
        view.setTextColor(Color.WHITE);
        view.setTextSize(14);
        view.setPadding(dp(13), dp(12), dp(13), dp(12));
        GradientDrawable background = new GradientDrawable();
        background.setColor(PANEL);
        background.setCornerRadius(dp(12));
        background.setStroke(dp(1), 0xFF35515C);
        view.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        params.bottomMargin = dp(4);
        parent.addView(view, params);
        return view;
    }

    private TextView addText(LinearLayout parent, String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        view.setPadding(0, dp(5), 0, dp(5));
        parent.addView(view);
        return view;
    }

    private Button button(String value, Runnable action) {
        Button button = new Button(this);
        button.setText(value);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private void addToRoot(View view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(4);
        root.addView(view, params);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        return row;
    }

    private void addButton(LinearLayout parent, String title, Runnable action) {
        Button button = button(title, action);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(dp(3), dp(3), dp(3), dp(3));
        parent.addView(button, params);
    }

    private void addButton(LinearLayout parent, String title, Runnable action, boolean fullWidth) {
        Button button = button(title, action);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                fullWidth ? LinearLayout.LayoutParams.MATCH_PARENT : 0,
                LinearLayout.LayoutParams.WRAP_CONTENT, fullWidth ? 0f : 1f);
        params.setMargins(dp(3), dp(3), dp(3), dp(3));
        parent.addView(button, params);
    }

    private void toast(String message) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onDestroy() {
        pauseShot();
        autonomousPlaying = false;
        handler.removeCallbacks(autonomousAnimation);
        super.onDestroy();
    }
}

