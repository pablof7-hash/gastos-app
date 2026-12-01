# Reglas de R8 para Servicios.
# La app no usa reflexión propia; las bibliotecas (Material, AndroidX, corrutinas) traen sus reglas.
# Quitar del APK los mensajes de log de depuración que pudiera haber.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
