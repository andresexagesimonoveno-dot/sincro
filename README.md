# Sincro — Android Launcher

Launcher Android en Kotlin y Jetpack Compose. El proyecto mantiene un único módulo Gradle (`:app`) y no depende de cuentas, red, Firebase, Google Play Services ni SDKs externos de analítica.

## Requisitos

- JDK 17
- Android SDK Platform 34 y Build Tools 34.0.0
- Gradle 8.7
- Android Gradle Plugin 8.5.2
- Kotlin 2.0.20 + Kotlin Compose plugin 2.0.20

## Compilar

Para generar el wrapper estándar si todavía no está disponible:

```bash
gradle wrapper --gradle-version 8.7
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

También puedes ejecutar directamente `gradle :app:assembleDebug` cuando Gradle 8.7 esté instalado. El workflow de GitHub Actions compila automáticamente el APK debug para los cambios en `main` y `develop`, y publica el APK como artifact del job.

## Usarlo como launcher

Abre Ajustes del sistema → Apps predeterminadas → Aplicación de inicio y selecciona Sincro. También puedes abrir el selector de launcher:

```bash
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
```

Abrir ajustes directamente:

```bash
adb shell am start -n com.sincro.launcher/.SettingsActivity
```

La actividad de ajustes también acepta la acción `com.sincro.launcher.action.OPEN_SETTINGS`.

## Renombrar

En `app/build.gradle.kts` cambia únicamente estas dos variables:

- `sincroLabel`: nombre mostrado en el sistema.
- `sincroApplicationId`: ID de paquete.

El namespace Kotlin permanece fijo en `com.sincro.launcher`; el `applicationId`, el nombre visible, BuildConfig y la acción pública de Ajustes se derivan de las dos variables. No necesitas editar el manifest ni mover los paquetes fuente para cambiar el ID.

## Módulos

Implementa `LauncherModule` y registra la instancia desde el punto de inicialización de tu módulo:

```kotlin
ModuleRegistry.register(MiModulo())
```

La sección Módulos de ajustes genera automáticamente su contenido desde `ModuleRegistry.list()`. El registro reemplaza por ID los módulos duplicados y los ordena por `order`.

## Funciones que ya están en la rama develop

- Launcher convencional y launcher de inicio (HOME), con `singleTask` y actualización al regresar a primer plano.
- Lectura de aplicaciones del sistema en un dispatcher de IO; iconos reales y fallback por inicial.
- Wallpaper actual del sistema, con degradado de respaldo cuando no está disponible.
- Páginas horizontales con snap, puntos indicadores y capacidad según grilla 4×5, 4×6 o 5×6.
- Cajón de aplicaciones con búsqueda en vivo y listado alfabético.
- Selección persistente de apps en inicio y cuatro slots de dock; el menú contextual permite fijar, quitar, añadir o quitar del dock.
- Accesos a información de aplicación y desinstalación mediante el flujo del sistema.
- Personalización de etiquetas, tamaño de iconos, dock y tema claro/oscuro/sistema.
- Estado del launcher predeterminado, diagnóstico y registro de módulos extensible.
- Exención de optimización de batería opcional, solicitada únicamente desde el botón de ajustes.

## Límites pendientes

- Falta completar las pruebas instrumentadas y de interacción en dispositivos Android 13/14 y distintos fabricantes.
- La apariencia/transparencia del dock no aplica desenfoque de fondo real; usa una superficie translúcida compatible con API 26+.
- El orden manual por arrastrar y soltar todavía no está implementado; el orden persistido actualmente se administra mediante la lista de selección.
- El wrapper binario debe generarse con `gradle wrapper --gradle-version 8.7` antes de compilar con `./gradlew` en un entorno nuevo.
- La compilación local de este entorno no se ha ejecutado; revisa el workflow de GitHub Actions para verificar el resultado de CI.

**Estado:** prototipo en desarrollo activo. La rama `develop` es la rama de trabajo; `main` se mantiene separada.
