# Sincro — Android Launcher

Base inicial de un launcher Android en Kotlin + Jetpack Compose. Un único módulo Gradle (`:app`), sin servicios remotos ni SDKs de terceros.

## Requisitos
- Android Studio con Android Gradle Plugin 8.6.1
- JDK 17
- Android SDK Platform 34

## Compilación
El proyecto usa Gradle 8.7. Si tu entorno no incluye el wrapper binario, genéralo una vez:
```bash
gradle wrapper --gradle-version 8.7
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Launcher predeterminado
Selecciona Sincro en Ajustes del sistema → Apps predeterminadas → App de inicio. Para abrir el selector:
```bash
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
```
Ajustes por ADB: `adb shell am start -n com.sincro.launcher/.SettingsActivity`.
Acción pública: `com.sincro.launcher.action.OPEN_SETTINGS`.

## Renombrar
En `app/build.gradle.kts`, cambia solo `sincroLabel` (nombre visible) y `sincroApplicationId` (ID del paquete). Namespace, applicationId y BuildConfig se derivan de esos valores. Si cambias el ID, actualiza también la acción de Ajustes del manifest.

## Extensiones
Implementa `LauncherModule` y registra una instancia con `ModuleRegistry.register(MiModulo())`. La sección Módulos consulta el registro automáticamente.

## Base actual
Incluye manifest de launcher y launcher convencional, listado de apps, búsqueda, cajón, páginas básicas, dock de cuatro accesos, ajustes persistentes, selector de launcher predeterminado, acceso opcional a ajustes de batería, registro de módulos y diagnóstico.

## Pendientes conocidos
- Wallpaper real, posiciones persistentes, edición del dock y eliminación real de apps del escritorio.
- Paginación con snap/gestos robustos, animaciones y menú contextual completo.
- Refresco del estado de batería al volver de Ajustes y cobertura de pruebas.
- Generar wrapper binario y validar compilación con JDK 17 + SDK Android 34.
- Pruebas en Android 13 y 14, incluidos escenarios con cientos de apps.

**Estado:** prototipo inicial; todavía no verificado como build reproducible ni probado en dispositivos.
