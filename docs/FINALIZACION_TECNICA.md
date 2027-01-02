# Sincro — correcciones de finalización

## Cambios incluidos en `fix-sincro-finalizacion`

1. **Foreground VPN:** se declara expresamente `FOREGROUND_SERVICE_SPECIAL_USE` y `foregroundServiceType="specialUse"` según la decisión del proyecto. Se declara `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`, el servicio entra en foreground con `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`, y la notificación indica que la VPN está activa. La autorización VPN sigue siendo solicitada al usuario mediante `VpnService.prepare()`; esa autorización es independiente del tipo foreground.
2. **Relay UDP:** se conecta `UdpRelay` al bucle TUN. UDP/53 continúa por el manejador DNS, UDP/443 conserva la política QUIC de rechazo, y el resto de UDP IPv4 se reenvía por sockets protegidos. El relay limita flujos, usa expiración y descarta fragmentos IPv4 que no puede reensamblar.
3. **Telemetría:** `NetBuffer` pasa a ser un outbox SQLite persistente. Cada evento obtiene `event_id` estable y no se elimina hasta un 2xx del endpoint `net-ingest`; los errores dejan el mismo lote disponible para reintento.
4. **ACK/capturas:** `CommandLedger` persiste ejecución, resultado y confirmación del ACK. Los comandos completados no repiten la acción y sus ACK se reintentan con el mismo `id`, `state`, `type` y `result`. El nombre del objeto de captura es determinista a partir del ID de comando.
5. **Timeout HTTP:** `Reporter` aplica `connectTimeout`, `readTimeout`, `writeTimeout` y `callTimeout` por llamada; la subida de captura tiene límites propios. Una respuesta 2xx vacía se reconoce como confirmación.
6. **Accesibilidad:** el recorrido consume un único presupuesto global de nodos, profundidad y caracteres; excluye texto de campos de contraseña y no usa el portapapeles como fallback de escritura.
7. **FCM:** se agrega Firebase Messaging, el servicio de mensajes y renovación de token. El token solo se considera sincronizado después de un poll HTTP satisfactorio. La inicialización se realiza después del enrolamiento y mantiene el polling HTTP como fallback.
8. **Reinicio:** se guarda la decisión explícita del usuario de mantener la VPN. `BOOT_COMPLETED` solo intenta restablecerla si la preferencia sigue activa y Android todavía concede el permiso VPN. No se inicia ni restaura MediaProjection tras reinicio.

## Límites de compatibilidad que requieren el backend

El ZIP no contiene la migración SQL `0016` ni las Edge Functions. El cliente mantiene el contrato de ACK existente (`id`, `state`, `type`, `result`) y no modifica tablas, RPC, restricciones ni políticas.

Para garantizar idempotencia extremo a extremo, el backend debe confirmar:

- `ack` acepta de manera idempotente el mismo `commands.id` y el mismo resultado.
- `upload-url` respeta el nombre determinista proporcionado y permite cargar/reintentar el mismo objeto de Storage (upsert o mecanismo equivalente).
- `net-ingest` acepta `event_id` estable y responde 2xx únicamente después de confirmar el lote.

Sin el contenido de `0016` y las funciones backend no se puede certificar esos contratos ni se inventa una migración.

## Configuración FCM

El repositorio no debe contener credenciales Firebase. Para habilitar FCM, añadir localmente `app/google-services.json` con el `applicationId` `com.sincro.launcher`. El plugin Google Services se aplica solo cuando ese archivo está presente. Sin él, la aplicación conserva el polling HTTP.

## Validación pendiente en dispositivos

La CI puede ejecutar pruebas unitarias y compilar, pero las pruebas físicas requieren un dispositivo real. Verificar en Android 14, 15 y 16:

- autorización VPN, tipo specialUse, notificación, cambios Wi-Fi/datos móviles y restauración después de reiniciar;
- DNS, UDP común, UDP/443 conforme a la política QUIC, y UDP fragmentado;
- consentimiento MediaProjection, revocación y ausencia de restauración automática;
- accesibilidad habilitada/deshabilitada, límite global, campos de contraseña y escritura sin portapapeles;
- renovación FCM, pérdida de conectividad y recuperación;
- telemetría/ACK con duplicados, fallos de red y reinicios.

Registrar modelo, versión Android, resultado y logs redactados. No registrar tokens, contenido sensible ni capturas de pantalla en logs.
