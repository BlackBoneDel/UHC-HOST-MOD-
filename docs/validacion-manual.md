# Cobertura y límites de las pruebas

## Comprobaciones automatizadas

La CI [46518844902](https://github.com/BlackBoneDel/UHC-HOST-MOD-/actions/runs/46518844902) pasó las pruebas JUnit/MockBukkit, PIT, build y validación de JAR/packs. Arrancó Paper 26.3 y comprobó registro del plugin/comando, SQLite, host HTTP del pack y comandos de control de pre-generación. Un cliente headless ProtoBot de protocolo 26.3 inició sesión en modo offline, descargó el pack obligatorio, verificó su SHA-1, envió estados de aceptación/carga y recibió el paquete Dialog al solicitar información.

Esto es evidencia de integración protocolaria en CI, no de experiencia gráfica ni de una partida competitiva. MockBukkit comprueba lógica acotada —incluidos escenarios y persistencia— pero no reemplaza recorridos completos dentro de Paper.

## Aún requiere staging y/o clientes humanos

- Ver Dialogs, HUD, tablist y pack en clientes gráficos; interactuar con los botones y probar rechazo del pack.
- Probar clientes antiguos con ViaVersion/ViaBackwards, incluidos el pack legacy y las restricciones de protocolo.
- Ejecutar una partida completa con al menos dos clientes: scatter, cuenta atrás, PvP, borde, escenarios, eliminaciones, espectador, botín y resultado persistido.
- Probar la reanudación de pre-generación después de reiniciar Paper.
- Medir 100 o más conexiones, y validar MySQL, Discord y proxy con servicios reales.
- Verificar en clientes reales el proxy de combate, sus hitboxes y timing.

El detalle de instalación, comandos y uso del plugin está en el [README principal](../README.md). Las pruebas pendientes deben hacerse en un servidor desechable de staging, no en una partida pública.
