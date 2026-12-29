# AGENT.MD — Contexto y especificaciones de Sincro

> Documento de referencia principal para cualquier persona o agente que continúe desarrollando este repositorio. Mantenerlo actualizado cuando cambien las decisiones de producto, arquitectura o alcance.

## 1. Contexto y objetivo del proyecto

**Sincro** es un launcher para Android desarrollado en Kotlin y Jetpack Compose. Su objetivo es reemplazar la pantalla de inicio del sistema con una experiencia rápida, limpia, personalizable y estable, manteniendo también la posibilidad de abrirse como una aplicación Android convencional.

El proyecto debe evolucionar como un launcher real, no como una maqueta visual. Las interacciones del escritorio, el cajón de aplicaciones, los accesos directos y los ajustes deben ejecutar acciones reales del sistema Android.

El usuario busca una interfaz cuidada, moderna y consistente, con referencias de usabilidad de iOS (espaciado, jerarquía visual, superficies, animaciones y pulido), sin perder los patrones y capacidades esperables de Android.

### Principios del producto

- Rendimiento y fluidez antes que efectos visuales costosos.
- Interfaz minimalista, moderna y adaptable.
- Persistencia inmediata de las preferencias y del orden de las aplicaciones.
- Integración con los mecanismos oficiales de Android para lanzar, consultar, desinstalar y configurar aplicaciones.
- Privacidad: sin cuentas, telemetría, analítica ni conexiones de red innecesarias.
- Extensibilidad mediante módulos sin convertir el launcher en una aplicación monolítica.
- No bloquear el dispositivo ni interferir con el funcionamiento del sistema.

## 2. Herramientas y acciones que debe ofrecer la aplicación

Estas son las herramientas funcionales que deben estar disponibles desde la interfaz de Sincro. No son servicios externos simulados: cuando corresponda, deben abrir la actividad, pantalla o flujo oficial de Android.

### 2.1 Escritorio / pantalla de inicio

- Mostrar las aplicaciones seleccionadas por el usuario.
- Organizar los accesos en páginas horizontales con desplazamiento y ajuste (*snap*).
- Mostrar indicadores de página.
- Usar el wallpaper real configurado en Android; si no está disponible, mostrar un fondo degradado de respaldo.
- Mantener un dock inferior fijo con cuatro posiciones.
- Permitir abrir aplicaciones desde sus iconos reales.
- Permitir ocultar o mostrar los nombres de aplicaciones.
- Permitir personalizar el número de filas y columnas.
- Mantener los accesos seleccionados y su orden después de cerrar o reiniciar la aplicación.
- Actualizar la información al volver a primer plano, por ejemplo, después de instalar o desinstalar una aplicación.
- Mantener la orientación de la interfaz en vertical (*portrait*).

### 2.2 Cajón / biblioteca de aplicaciones

- Abrirse mediante un gesto de deslizamiento hacia arriba desde el escritorio.
- Mostrar las aplicaciones que Android expone como lanzables.
- Ordenar el listado alfabéticamente.
- Incluir búsqueda en vivo, filtrando mientras el usuario escribe.
- Permitir abrir una aplicación con un toque.
- Permitir acceder al menú contextual de una aplicación mediante pulsación prolongada.
- Cerrar el cajón al seleccionar una aplicación y lanzarla.
- Permitir regresar al escritorio con el botón o gesto Atrás.

### 2.3 Herramientas del menú contextual de aplicaciones

Al mantener pulsado un icono, mostrar las acciones compatibles:

1. **Información de la aplicación:** abrir los detalles del paquete en Ajustes de Android.
2. **Desinstalar:** iniciar el flujo de desinstalación del sistema. Sincro no debe intentar desinstalar paquetes silenciosamente.
3. **Añadir a Inicio / Quitar de Inicio:** modificar la selección persistente del escritorio.
4. **Añadir al dock / Quitar del dock:** gestionar los cuatro espacios del dock. No permitir más de cuatro accesos.

Las acciones deben cerrarse correctamente después de ejecutarse y manejar con seguridad los casos en que Android no encuentre una actividad de destino.

### 2.4 Herramientas del escritorio

Una pulsación prolongada sobre un área vacía del escritorio debe ofrecer:

- **Personalizar / Ajustes:** abrir la pantalla de ajustes de Sincro.
- **Cambiar fondo de pantalla:** abrir el selector o flujo de wallpaper del sistema Android.
- Dejar espacio para futuras opciones de personalización sin llenar el menú con funciones que todavía no existan.

### 2.5 Pantalla de ajustes

La pantalla de ajustes debe estar disponible desde un icono visible del launcher y ser invocable desde fuera de la app.

Debe incluir:

**Personalización**
- Tamaños de grilla: 4 × 5, 4 × 6 y 5 × 6.
- Mostrar u ocultar etiquetas.
- Tamaño de iconos: chico, medio y grande.
- Apariencia del dock: superficie/fondo translúcido configurable.
- Tema: sistema, claro y oscuro.
- El wallpaper del sistema como fondo del escritorio.

**Launcher predeterminado**
- Mostrar si Sincro es actualmente la aplicación de inicio predeterminada.
- Ofrecer un botón para abrir la pantalla del sistema donde el usuario elige la aplicación HOME.
- No intentar apropiarse del rol HOME sin intervención del usuario.

**Batería**
- Mostrar el estado de la optimización/exención de batería cuando Android lo permita.
- Solicitar la exención únicamente después de que el usuario pulse el botón correspondiente.
- La exención es opcional: las funciones actuales no deben depender de procesos persistentes en segundo plano.

**Módulos**
- Mostrar los módulos registrados en el registro de módulos.
- Mostrar título, descripción, estado e, idealmente, una acción para abrir el módulo cuando este proporcione un Intent.
- No mostrar módulos ficticios ni opciones que no tengan implementación.

**Diagnóstico**
- Versión instalada.
- applicationId.
- Cantidad de aplicaciones lanzables visibles.
- Versión y nivel API de Android.
- Información básica de pantalla.
- Indicar que no se solicita el permiso global para consultar todos los paquetes.

**Acerca de**
- Nombre y descripción breve de Sincro.

### 2.6 Herramientas para desarrollo y mantenimiento

- Acción de ajustes pública: `com.sincro.launcher.action.OPEN_SETTINGS`.
- Actividad de ajustes exportada para poder abrirla mediante ADB.
- Registro extensible `LauncherModule` / `ModuleRegistry`.
- Diagnóstico visible para facilitar pruebas y soporte.
- Workflow de GitHub Actions para compilar el APK Debug y publicar el artefacto.
- README con instrucciones de instalación, compilación, selección del launcher y renombrado.

Comando de referencia para abrir los ajustes instalados:

```bash
adb shell am start -n com.sincro.launcher/.SettingsActivity
```

Comando para abrir el selector de la pantalla de inicio:

```bash
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
```

## 3. Especificaciones técnicas obligatorias

| Área | Especificación |
|---|---|
| Lenguaje | Kotlin |
| UI | Jetpack Compose + Material 3 |
| Módulos Gradle | Un único módulo Android: `:app` |
| Gradle | Kotlin DSL (`.gradle.kts`) |
| JDK | 17 |
| Android Gradle Plugin | 8.5.2 |
| Kotlin / Compose plugin | 2.0.20 |
| Gradle | 8.7 |
| compileSdk | 34 |
| targetSdk | 34 |
| minSdk | 26 (Android 8.0) |
| namespace | `com.sincro.launcher` |
| applicationId inicial | `com.sincro.launcher` |
| Etiqueta inicial | `Sincro` |
| Orientación | Portrait |
| Almacenamiento de preferencias | SharedPreferences en la implementación actual |
| Identidad configurable | Variables `sincroLabel` y `sincroApplicationId` en `app/build.gradle.kts` |

### Identidad y renombrado

En `app/build.gradle.kts` deben existir dos variables de identidad:

- `sincroLabel`: nombre visible en Android.
- `sincroApplicationId`: ID de paquete instalado.

El `namespace` del código Kotlin permanece fijo en `com.sincro.launcher` para que los paquetes fuente y la generación de `BuildConfig` no se rompan al cambiar el applicationId. La etiqueta, el applicationId, los campos de BuildConfig y la acción pública de Ajustes deben derivarse de las dos variables anteriores.

No duplicar esos valores en múltiples archivos ni exigir mover los paquetes fuente para renombrar la app.

## 4. Arquitectura y organización

- Mantener un único módulo Gradle `:app` salvo que exista una razón técnica clara y aprobada para cambiarlo.
- Mantener las actividades y componentes de launcher dentro del paquete `com.sincro.launcher`.
- Mantener preferencias y estado persistente en la capa `data`.
- Mantener el contrato y el registro de extensiones en `module`.
- Evitar mezclar consultas del sistema, almacenamiento, lógica de interacción y presentación en un único bloque innecesariamente grande.
- Reutilizar componentes Compose para iconos, accesos, filas de ajustes, tarjetas y elementos repetidos.
- Los cambios de ajustes deben reflejarse al volver a Inicio sin forzar al usuario a reiniciar manualmente el launcher.
- Usar APIs y contratos oficiales de Android; comprobar disponibilidad por versión cuando una API no exista en todos los niveles admitidos.

### Extensibilidad por módulos

El contrato actual es `LauncherModule` y el registro es `ModuleRegistry`. Un módulo debe implementar la interfaz y registrarse con una llamada equivalente a:

```kotlin
ModuleRegistry.register(MiModulo())
```

El registro debe permitir listar módulos de forma estable, ordenar por `order` y reemplazar una entrada cuando se registra otro módulo con el mismo ID. Los módulos deben ser independientes y no deben introducir permisos o tareas en segundo plano sin necesidad real.

## 5. Manifest, permisos y privacidad

- No solicitar `QUERY_ALL_PACKAGES`.
- Usar una declaración `<queries>` acotada a intents `ACTION_MAIN` + `CATEGORY_LAUNCHER` para descubrir aplicaciones lanzables.
- Mantener `MainActivity` con filtros para launcher convencional y rol HOME, exportada y con `singleTask`.
- Mantener `SettingsActivity` exportada y disponible mediante la acción pública de ajustes.
- No declarar `FLAG_SECURE`; el usuario no pidió bloquear capturas de pantalla.
- No añadir permisos de Internet, red, wake lock, servicios foreground, notificaciones o arranque automático mientras no exista una función implementada que los necesite.
- Los permisos reservados para módulos futuros pueden documentarse como comentarios, pero no deben activarse por anticipado.
- La exención de optimización de batería debe ser opt-in y activarse solo desde el botón de ajustes.
- No añadir cuentas, Firebase, analítica, telemetría, publicidad o dependencias de red sin un requerimiento explícito del usuario.

## 6. Rendimiento y estabilidad

El launcher debe seguir siendo utilizable en dispositivos con cientos de aplicaciones instaladas (objetivo de validación: alrededor de 300 apps).

- Ejecutar consultas de paquetes, lectura pesada y preparación de datos fuera del hilo principal cuando corresponda.
- Evitar polling, timers permanentes y servicios persistentes innecesarios.
- No bloquear el hilo UI ni realizar operaciones lentas dentro de composiciones repetitivas.
- Usar claves estables para listas Compose (por ejemplo, packageName).
- Evitar cargar repetidamente los mismos iconos o recalcular listados sin necesidad.
- Mantener las animaciones breves y no intrusivas.
- Manejar paquetes desinstalados, iconos ausentes, Intents no resolubles y fallos de wallpaper mediante fallbacks seguros.
- No sacrificar el rendimiento por blur real u otros efectos que eleven de forma importante el consumo; el aspecto translúcido es una alternativa aceptable mientras no exista una implementación eficiente.

## 7. Experiencia visual y comportamiento

- Estética minimalista, pulida y coherente, con inspiración de calidad visual iOS.
- Iconos reales de las aplicaciones, contorno squircle/rounded-square y sombra sutil.
- Etiquetas ocultas por defecto; respetar siempre el ajuste del usuario.
- Dock fijo inferior con cuatro slots translúcidos.
- Superficies, tipografía, radios, márgenes y estados interactivos consistentes.
- Soporte de tema claro, oscuro y sistema.
- Barras de estado y navegación transparentes o integradas visualmente sin ocultar contenido ni controles.
- Respetar insets del sistema y navegación por gestos.
- Mantener accesibilidad básica: descripciones de iconos, objetivos táctiles suficientes, contraste y textos legibles.
- No presentar controles visuales que no ejecuten una acción real.

## 8. Estado conocido: implementado y pendiente

Esta sección evita confundir código existente con funcionalidades completamente terminadas.

### Ya presente en el repositorio

- Proyecto Kotlin + Compose de un módulo.
- Manifest con entradas LAUNCHER y HOME.
- Pantalla de Inicio y actividad de Ajustes.
- Consulta de aplicaciones lanzables, iconos, grilla paginada y cajón.
- Búsqueda de aplicaciones.
- Wallpaper del sistema y fallback visual.
- Preferencias persistentes para grilla, etiquetas, dock, tamaño de iconos y tema.
- Selección de aplicaciones de Inicio y dock.
- Acciones contextuales de información, desinstalación y fijación/quitar accesos.
- Estado del launcher predeterminado, batería, módulos, diagnóstico y acerca de.
- Registro extensible de módulos.
- Barras del sistema adaptadas al tema.
- Reordenamiento de Inicio por arrastrar y soltar (pendiente de validar en dispositivo).
- Wrapper de Gradle incluido y pruebas unitarias del reordenamiento.
- Workflow de CI para producir APK Debug.

### Pendientes que deben abordarse sin afirmar que ya están resueltos

- Reordenar el dock mediante arrastre y crear páginas nuevas al arrastrar.
- Evaluar e implementar desenfoque real del dock si es compatible con API 26+ y no perjudica el rendimiento; hasta entonces mantener la superficie translúcida y describirla como tal.
- Validar `./gradlew` desde un clon limpio.
- Añadir pruebas instrumentadas y de interacción.
- Probar en dispositivos o emuladores Android 8, Android 13 y Android 14, así como distintas densidades y tamaños de pantalla.
- Validar comportamiento en instalaciones con alrededor de 300 aplicaciones.
- Revisar accesibilidad, navegación por gestos, ciclos de vida y restauración de estado.
- Resolver cualquier fallo adicional que revele CI o las pruebas reales.

La lista de pendientes debe actualizarse cuando una función se implemente y se valide. No marcar como terminado un efecto visual o una integración si solo existe un control de interfaz sin comportamiento real.

## 9. Reglas para agentes y colaboradores

Antes de modificar código:

1. Leer este archivo y el README.
2. Revisar la implementación actual; no asumir que la documentación sustituye al código.
3. Identificar si el cambio afecta manifest, permisos, ciclo de vida, persistencia o comportamiento HOME.
4. Mantener compatibilidad con minSdk 26 y las versiones SDK configuradas.
5. Evitar añadir dependencias, permisos o servicios no solicitados.

Al realizar cambios:

- Preferir cambios pequeños y coherentes con la arquitectura existente.
- No eliminar funcionalidades existentes para resolver un problema visual.
- No añadir funciones ficticias, botones decorativos o datos simulados.
- Mantener nombres y textos de interfaz en español, salvo identificadores técnicos.
- Actualizar README y este documento cuando cambie la funcionalidad o la configuración.
- No cambiar `applicationId`, `namespace`, SDKs ni identidad sin una razón concreta.
- No incorporar secretos, tokens, claves privadas ni datos personales al repositorio.
- No modificar otros repositorios o proyectos ajenos a Sincro.

Antes de considerar un cambio listo:

1. Ejecutar `gradle :app:assembleDebug` o `./gradlew :app:assembleDebug` cuando el wrapper esté completo.
2. Ejecutar las pruebas disponibles.
3. Revisar el resultado de GitHub Actions del commit exacto.
4. Inspeccionar el APK o probar la interacción afectada cuando sea posible.
5. Informar claramente qué se validó y qué queda pendiente.

**No declarar “compila” por haber editado Gradle o por iniciar CI.** La compilación solo se considera verificada cuando el job de build del commit correspondiente termina con éxito. Una compilación exitosa tampoco sustituye las pruebas en dispositivos reales.

## 10. Criterio de aceptación de una entrega

Una entrega de Sincro está lista cuando:

- El código y los recursos están versionados en el repositorio.
- El proyecto mantiene la configuración técnica indicada.
- Las funciones modificadas se comportan como se describe aquí.
- No se han añadido permisos o servicios innecesarios.
- El APK Debug compila correctamente en CI.
- Las pruebas aplicables pasan.
- La documentación refleja el estado real de la implementación.
- Los pendientes y limitaciones conocidos se declaran sin ocultarlos.

---

**Repositorio:** `andresexagesimonoveno-dot/sincro`  
**Rama principal:** `main`  
**Nombre de la aplicación:** Sincro  
**applicationId inicial:** `com.sincro.launcher`
