package cl.farus.farusfly;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;
import dji.common.error.DJIError;
import dji.common.error.DJISDKError;
import dji.sdk.base.BaseProduct;
import dji.sdk.sdkmanager.DJISDKManager;
import dji.sdk.sdkmanager.DJISDKInitEvent;

/** Process-wide DJI V4 registration with activity-scoped status subscribers. */
public final class DjiConnection {
    public interface Listener { void onStatus(String message); }
    public interface ProductListener { void onConnectionChanged(boolean connected); }

    private static final Object SDK_LOCK = new Object();
    private static final Set<DjiConnection> CLIENTS = new CopyOnWriteArraySet<>();
    private static volatile Context sAppContext;
    private static volatile boolean sdkRegistering;
    private static volatile boolean sdkRegistered;

    private static final DJISDKManager.SDKManagerCallback SDK_CALLBACK =
            new DJISDKManager.SDKManagerCallback() {
        @Override public void onRegister(DJIError error) {
            if (error == DJISDKError.REGISTRATION_SUCCESS) {
                synchronized (SDK_LOCK) {
                    sdkRegistered = true;
                    sdkRegistering = false;
                }
                publishStage("enlace del SDK con el Mini 2");
                publishStatus("SDK DJI registrado. Buscando el Mini 2…");
                try {
                    DJISDKManager.getInstance().startConnectionToProduct();
                } catch (RuntimeException | LinkageError failure) {
                    publishStatus("SDK registrado; no se pudo iniciar la conexión DJI ("
                            + failure.getClass().getSimpleName() + ").");
                }
            } else {
                synchronized (SDK_LOCK) {
                    sdkRegistering = false;
                    sdkRegistered = false;
                }
                publishStatus(describeRegistrationError(error));
            }
        }

        @Override public void onProductDisconnect() {
            publishConnection(false);
            publishStatus("DJI desconectado. Revisa el cable USB y que el Mini 2 esté encendido.");
        }

        @Override public void onProductConnect(BaseProduct product) {
            if (product == null) return;
            publishStatus("DJI conectado: " + product.getModel() + ".");
            publishConnection(true);
        }

        @Override public void onProductChanged(BaseProduct product) {
            if (product != null && product.isConnected()) onProductConnect(product);
            else onProductDisconnect();
        }

        @Override public void onComponentChange(BaseProduct.ComponentKey key,
                dji.sdk.base.BaseComponent oldComponent,
                dji.sdk.base.BaseComponent newComponent) { }

        @Override public void onInitProcess(DJISDKInitEvent event, int totalProcess) { }

        @Override public void onDatabaseDownloadProgress(long current, long total) { }
    };

    private final Context context;
    private final Listener listener;
    private final ProductListener productListener;
    private final Consumer<String> stage;
    private volatile boolean closed;

    public DjiConnection(Context context, Listener listener, ProductListener productListener,
                         Consumer<String> stage) {
        this.context = context.getApplicationContext();
        sAppContext = this.context;
        this.listener = listener;
        this.productListener = productListener;
        this.stage = stage;
    }

    public void register() {
        if (closed) return;
        CLIENTS.add(this);

        boolean beginRegistration = false;
        boolean alreadyRegistered;
        synchronized (SDK_LOCK) {
            alreadyRegistered = sdkRegistered;
            if (!alreadyRegistered && !sdkRegistering) {
                sdkRegistering = true;
                beginRegistration = true;
            }
        }

        if (alreadyRegistered) {
            try {
                BaseProduct product = DJISDKManager.getInstance().getProduct();
                if (product != null && product.isConnected()) {
                    notifyConnection(true);
                    notifyStatus("DJI conectado: " + product.getModel() + ".");
                    return;
                }
                safeStage("reconexión del control DJI");
                context.sendBroadcast(new Intent(DJISDKManager.USB_ACCESSORY_ATTACHED)
                        .setPackage(context.getPackageName()));
                notifyStatus("SDK registrado y USB autorizado. Buscando el Mini 2…");
            } catch (RuntimeException | LinkageError failure) {
                notifyStatus("No se pudo consultar la conexión DJI ("
                        + failure.getClass().getSimpleName() + ").");
            }
            return;
        }

        if (!beginRegistration) {
            notifyStatus("Control DJI detectado. Registro DJI en curso…");
            return;
        }

        notifyStatus("Control DJI detectado. Registrando DJI SDK; mantén Internet activo…");
        safeStage("registro del SDK DJI");
        try {
            DJISDKManager.getInstance().registerApp(context, SDK_CALLBACK);
        } catch (RuntimeException | LinkageError failure) {
            synchronized (SDK_LOCK) {
                sdkRegistering = false;
            }
            notifyStatus("SDK no disponible: " + failure.getClass().getSimpleName()
                    + ": " + String.valueOf(failure.getMessage()));
        }
    }

    /** Remove this Activity's callbacks; the process-wide SDK registration stays alive. */
    public void close() {
        closed = true;
        CLIENTS.remove(this);
    }

    /**
     * Describes a registration failure without ever printing the app key.
     * DJI's server rejects a key that does not match the registered package name.
     */
    static String describeRegistrationError(DJIError error) {
        String detail = String.valueOf(error);
        Context context = sAppContext;
        if (context == null) return "Error de registro DJI: " + detail;
        return AppKeyDiagnostics.buildMessage(detail, context.getPackageName(), readAppKey(context));
    }

    private static String readAppKey(Context context) {
        try {
            ApplicationInfo info = context.getPackageManager()
                    .getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA);
            return info.metaData == null ? null : info.metaData.getString("com.dji.sdk.API_KEY");
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            return null;
        }
    }

    private void notifyStatus(String message) {
        if (closed || listener == null) return;
        try { listener.onStatus(message); } catch (RuntimeException ignored) { }
    }

    private void notifyConnection(boolean connected) {
        if (closed || productListener == null) return;
        try { productListener.onConnectionChanged(connected); } catch (RuntimeException ignored) { }
    }

    private void safeStage(String message) {
        if (closed || stage == null) return;
        try { stage.accept(message); } catch (RuntimeException ignored) { }
    }

    private static void publishStatus(String message) {
        for (DjiConnection client : CLIENTS) client.notifyStatus(message);
    }

    private static void publishConnection(boolean connected) {
        for (DjiConnection client : CLIENTS) client.notifyConnection(connected);
    }

    private static void publishStage(String message) {
        for (DjiConnection client : CLIENTS) client.safeStage(message);
    }
}
