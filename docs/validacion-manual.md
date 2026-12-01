# Cobertura y límites de las pruebas

## Comprobaciones automatizadas

La CI ejecuta pruebas JUnit/MockBukkit, PIT, build y validación del JAR/packs; arranca Paper 26.3 y verifica el registro del plugin/comando, SQLite, el host HTTP del pack y los comandos de pre-generación. El cliente headless de protocolo 26.3 inicia sesión en modo offline, descarga y valida el SHA-1 del pack, ejecuta `/uhc config` con permiso de operador, activa `cutclean` por `/uhc dialog scenario:cutclean` y comprueba que `settings.yml` persiste el cambio. También solicita `/uhc info` y confirma su Dialog.

La ruta de fallback para un Dialog API no disponible se cubre en MockBukkit: `/uhc config` debe invocar el inventario clásico y no lanzar una excepción. En Paper, la prueba de humo verifica que el comando llegó a su handler con permisos y que el cambio de escenario se persistió. Esto es evidencia de integración protocolaria y persistencia en CI, no de renderizado gráfico ni de una partida competitiva. MockBukkit comprueba lógica acotada —incluidos escenarios y persistencia— pero no reemplaza recorridos completos dentro de Paper.

## Aún requiere staging y/o clientes humanos

- Ver Dialogs, HUD, tablist y pack en clientes gráficos; interactuar con los botones y probar rechazo del pack.
- Probar clientes antiguos con ViaVersion/ViaBackwards, incluidos el pack legacy y las restricciones de protocolo.
- Ejecutar una partida completa con al menos dos clientes: scatter, cuenta atrás, PvP, borde, escenarios, eliminaciones, espectador, botín y resultado persistido.
- Probar la reanudación de pre-generación después de reiniciar Paper.
- Medir 100 o más conexiones, y validar MySQL, Discord y proxy con servicios reales.
- Verificar en clientes reales el proxy de combate, sus hitboxes y timing.

El detalle de instalación, comandos y uso del plugin está en el [README principal](../README.md). Las pruebas pendientes deben hacerse en un servidor desechable de staging, no en una partida pública.
