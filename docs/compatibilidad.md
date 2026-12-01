# Compatibilidad

## Servidor y protocolo

UhcCore está compilado para Paper **26.3**, Java **25** y protocolo nativo **777**. El modo `ESTRICTO` es el predeterminado y acepta solo el protocolo nativo. Una actualización de Paper/protocolo requiere recompilar y volver a verificar el plugin y sus packs.

| Modo | Requisitos | Clientes aceptados |
|---|---|---|
| `ESTRICTO` | Ninguna integración adicional | Solo el protocolo nativo 777 |
| `FLEXIBLE` | ViaVersion; ViaBackwards para versiones anteriores a la nativa | Desde el piso configurado, nunca inferior a 755 (Java 1.17), hasta el protocolo nativo |

ViaVersion traduce paquetes; no añade al servidor objetos o mecánicas que no existan en esa versión. El modo flexible puede cambiar movimiento, hitboxes o timing. No se recomienda para competición oficial sin pruebas con las versiones de cliente que se usarán. ViaRewind/1.7 y Bedrock no están soportados.

La versión del cliente se comprueba poco después de entrar. Durante esa comprobación se bloquean sus acciones; después se permite o rechaza según la política configurada. Sin ViaVersion no se habilita la compatibilidad flexible. No se cambia la configuración propia de ViaVersion/ViaBackwards.

## Colisiones de proyectiles

UhcCore incluye una corrección experimental de ghosting para proyectiles contra jugadores: interpola cajas de colisión entre ticks, también comprueba cuando un jugador cruza un proyectil casi detenido y, si detecta un posible impacto, delega a Paper la ruta normal del golpe. No procesa ender pearls: el plugin de referencia tiene una incidencia abierta de pearl-catching. La geometría no añade margen de hitbox y una comprobación de rayo descarta candidatos ocultos por bloques; se valida la capacidad de impacto mediante Paper antes de invocar el golpe. El acceso a internals de Paper es reflexivo y no forma parte de una API estable: si el build no expone las clases/métodos esperados, la corrección se desactiva con un error explícito y no sustituye el daño manualmente. Cambiar de build de Paper exige repetir la validación en staging; CI solo prueba la interpolación, no el impacto real en un servidor.

## Packs y red

El pack nativo contiene el modelo de cabeza dorada y recursos de HUD para Minecraft 26.3. El pack legacy conserva la fuente de espacios negativos para versiones antiguas, sin el modelo moderno. El servidor sirve ambos ZIP y selecciona uno según el protocolo; su descarga es obligatoria.

Configura `resource-pack.host-publico` como DNS/IP alcanzable por los clientes y permite el puerto `resource-pack.puerto` (8088 por defecto) en firewall, NAT o proxy inverso. La detección automática de IP local solo es una ayuda y no garantiza conectividad externa. `url-externa` y `url-externa-legacy` son alternativas explícitas; deben servir los ZIP correspondientes sin alterarlos para que coincida el SHA-1 enviado al cliente.

## Estado de verificación

La CI ha comprobado la descarga del pack nativo, su SHA-1 y la selección del pack en el cliente headless nativo 26.3. No se han probado con clientes gráficos la aplicación visual, la aceptación/rechazo desde la pantalla de conexión ni el pack legacy a través de ViaVersion/ViaBackwards. Esas comprobaciones requieren clientes reales y un servidor de staging. Ver [cobertura y límites de pruebas](validacion-manual.md).
