# Reglas de R8 para TicketOCR.
# La app no usa reflexión propia; las bibliotecas (Material, AndroidX, CameraX, ML Kit) traen sus reglas.
# Quitar del APK los mensajes de log de depuración que pudiera haber.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
