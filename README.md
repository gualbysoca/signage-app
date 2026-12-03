# Enterprise Digital Signage Player — Android TV (Xiaomi TV Box S)

Reproductor nativo **100% Offline-First**, resiliente 24/7 y optimizado específicamente para **Xiaomi TV Box S** (Google TV / Android TV, SoC Amlogic quad-core, ~2 GB RAM, ~5 GB almacenamiento libre utilizable, salida HDMI 4K 60fps y control remoto D-Pad).

## Arquitectura Modular (Clean Architecture + MVVM/MVI)

- `core/config` — Constantes tipadas (`AppConfig`), normalizador de URL (`CmsBaseUrlNormalizer`), logger con cola diagnóstica (`AndroidAppLogger`) y reloj monotónico sin pila CMOS (`ServerTimeSyncClock`).
- `core/designsystem` — Tokens semánticos Dark Slate sincronizados 1:1 con `signage-web` (`SignageColors`, `SignageTypography`, `SignageSpacing`, `SignageTvTheme`).
- `core/wrappers` — Interfaces y adaptadores agnósticos sobre **Media3 ExoPlayer**, **Coil**, **OkHttp** (descarga resumible + `SHA-256`), **Android Keystore**, **ZXing QR**, **PixelCopy**, **ConnectivityManager** y **StatFs/USB**.
- `data/remote` — Cliente **Retrofit2 + OkHttp + Kotlinx Serialization** consumiendo exclusivamente los DTOs e interfaces **autogenerados por `org.openapi.generator`**.
- `data/local` — **Room Database** (`ManifestDao`, `CachedMediaDao`, `TelemetryDao` con cola *Proof-of-Play* y errores diagnósticos) + **Preferences DataStore** (token cifrado por Keystore).
- `domain/` — Modelos, contratos y casos de uso en **Kotlin puro** (sin dependencias Android): *Dayparting* offline, resolución de prioridades (`EMERGENCY_OVERRIDE > SCHEDULED_CAMPAIGN > FALLBACK_BASE`), conmutación transaccional de playlists y recolección de basura (*active pinning*).
- `presentation/` — Pantalla de emparejamiento OTP + QR, motor de reproducción cero-flashes (`PlaybackStageController` / `PlayerScreen`) con rotación `0°/90°/180°/270°` y Menú Técnico Oculto 100% navegable con D-Pad.
- `service/` & `worker/` — `WatchdogForegroundService` (Heartbeat + Comandos Remotos + PoP + supervisión foreground), `BootCompletedReceiver`, `SignageDeviceAdminReceiver`, `CrashRecoveryHandler` (protección anti-boot-loop) y `WorkManager` (`MediaSyncWorker`, `ProofOfPlaySyncWorker`).

---

## Sincronización OpenAPI 3.1 y Compilación

El proyecto vincula `preBuild` con `openApiGenerate`, buscando el contrato en orden de prioridad:
1. Propiedad Gradle `-PopenapiSpecPath=/ruta/a/openapi.yaml`
2. `../cms/openapi.yaml`
3. `../signage-web/openapi.yaml`
4. Copia local sincronizada en `app/contracts/openapi.yaml`

```bash
# Regenerar cliente OpenAPI y compilar APK Debug apuntando al CMS en red local
./gradlew :app:assembleDebug \
  -PopenapiSpecPath=../signage-web/openapi.yaml \
  -Psignage.cmsBaseUrl=http://192.168.1.50:3001/
```

El APK generado queda en `app/build/outputs/apk/debug/app-debug.apk`.

---

## Guía de Aprovisionamiento en Tienda (Xiaomi TV Box S vía ADB)

### 1. Habilitar Depuración ADB e Instalar APK
1. En el Xiaomi TV Box S: **Ajustes → Sistema → Acerca de → Compilación del SO Android TV** (pulsar 7 veces para habilitar Opciones de Desarrollador).
2. Activar **Depuración por USB / Red** en Opciones de Desarrollador.
3. Conectar e instalar desde la PC de soporte:

```bash
adb connect <IP_DEL_XIAOMI_TV_BOX>:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 2. Evitar Apagados por Ahorro Energético y HDMI-CEC
En tiendas físicas, el HDMI-CEC o el protector de pantalla de Google TV puede apagar o suspender la caja si se apaga el televisor o tras inactividad:

```bash
# Mantener el SoC despierto mientras esté conectado a corriente AC
adb shell svc power stayon true

# Desactivar protector de pantalla (Ambient Mode / Daydream) y suspensión automática
adb shell settings put secure screensaver_enabled 0
adb shell settings put system screen_off_timeout 2147483647
adb shell settings put global stay_on_while_plugged_in 7

# Desactivar apagado automático por HDMI-CEC si el TV entra en standby
adb shell settings put global hdmi_control_enabled 0
adb shell settings put global hdmi_control_auto_device_off_enabled 0
```

### 3. Habilitar Inicio Automático tras Corte Eléctrico (`BootCompletedReceiver`)
En Android 10+ (Android TV 11/12/14 en Xiaomi TV Box S 2nd Gen), lanzar una `Activity` desde segundo plano al arrancar requiere el permiso `SYSTEM_ALERT_WINDOW`:

```bash
adb shell appops set com.signage.player SYSTEM_ALERT_WINDOW allow
adb shell dumpsys deviceidle whitelist +com.signage.player
```

### 4. Bloqueo Kiosk Total (Opcional — Device Owner)
Si el Xiaomi TV Box S es dedicado 100% a Digital Signage (sin cuentas Google personales añadidas en el sistema):

```bash
# Configurar la app como Device Owner para LockTask silencioso y reinicio remoto hardware
adb shell dpm set-device-owner com.signage.player/.service.SignageDeviceAdminReceiver
```

*(Para removerlo en laboratorio si se requiere desinstalar: `adb shell dpm remove-active-admin com.signage.player/.service.SignageDeviceAdminReceiver`, siempre que la app sea debuggable o tenga soporte de clearDeviceOwner).*

---

## Menú Técnico Oculto para Soporte en Tienda (Control Remoto D-Pad)

Durante la reproducción o vinculación, el técnico puede abrir el panel de diagnóstico ejecutando cualquiera de estas combinaciones en el control remoto Bluetooth/IR:
- Secuencia direccional: **`ARRIBA, ARRIBA, ABAJO, ABAJO, CENTRO (OK)`**
- **`5` pulsaciones rápidas en `CENTRO (OK)`** (en menos de 2.5 segundos)
- Mantener presionada la tecla **`MENU`**

Si el CMS tiene configurado `technician_pin` (por defecto `2580`), se solicitará mediante un teclado numérico 100% navegable con D-Pad.

---

## Publicar una Nueva Versión Firmada (Autoactualización OTA)

La app detecta versiones nuevas consultando `releases/version.json` en la rama `main` de GitHub (`https://raw.githubusercontent.com/gualbysoca/signage-app/main/releases/version.json`) **sin mostrar ningún banner sobre la publicidad comercial**:
- En la **Pantalla de Emparejamiento** y en el **Menú Técnico Oculto (D-Pad)** muestra la tarjeta de actualización y el botón **Actualizar App** (con descarga verificada por `SHA-256`).
- Si el Xiaomi TV Box S está aprovisionado como **Device Owner (modo Kiosk)**, aplica actualizaciones silenciosas desatendidas durante la ventana nocturna (`SLEEPING`) vía `PackageInstaller` y se auto-relanza con `ACTION_MY_PACKAGE_REPLACED`.

### Pasos para publicar una actualización:
1. Incrementa `versionCode` (y `versionName`) en `app/build.gradle.kts`.
2. Ejecuta `./scripts/publish-release.sh "Notas de la versión"`. Esto compila el APK release firmado y genera `releases/signage-<versión>.apk` + `releases/version.json`.
3. Haz commit y push de `releases/` a la rama `main` en GitHub.

> **Firma (`keystore.properties`):** Todas las versiones deben firmarse con la misma llave (`~/.signage/signage-release.jks`, credenciales en `keystore.properties`, excluido de Git). Respáldala en un lugar seguro: si cambia la firma, Android rechazará la actualización sobre equipos ya instalados. Al pasar por primera vez de un APK `debug` al APK `release` firmado, desinstala una sola vez la app anterior (`adb uninstall com.signage.player`).

