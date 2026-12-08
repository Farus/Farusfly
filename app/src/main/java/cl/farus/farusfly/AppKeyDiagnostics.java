package cl.farus.farusfly;

/** Builds registration diagnostics that describe the key's shape, never its value. */
public final class AppKeyDiagnostics {
    private AppKeyDiagnostics() { }

    public static String describeKey(String key) {
        if (key == null || key.isEmpty()) return "ausente";
        if (key.matches("[0-9a-fA-F]{24}")) return "24 caracteres hexadecimales";
        if (key.trim().matches("[0-9a-fA-F]{24}")) {
            return "24 caracteres hexadecimales con espacios o saltos añadidos";
        }
        return key.length() + " caracteres, formato inesperado";
    }

    public static String buildMessage(String detail, String packageName, String key) {
        return "Error de registro DJI: " + detail
                + " | Paquete: " + packageName
                + " | App Key: " + describeKey(key)
                + ". Verifica en DJI Developer que el Package Name coincida, que la app sea "
                + "Mobile SDK/Android y que la cuenta esté verificada.";
    }
}
