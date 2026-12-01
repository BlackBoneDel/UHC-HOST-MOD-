# Cobertura y límites de las pruebas

## Comprobaciones automatizadas

La CI ejecuta pruebas JUnit/MockBukkit, PIT, build y validación del JAR/packs; arranca Paper 26.3 y verifica el registro del plugin/comando, SQLite, el host HTTP del pack y los comandos de pre-generación. La geometría de la corrección de projectile ghosting tiene pruebas unitarias, pero la integración NMS/reflexiva todavía requiere validación manual en un servidor Paper 26.3 real. El cliente headless de protocolo 26.3 inicia sesión en modo offline, descarga y valida el SHA-1 del pack, ejecuta `/uhc config` con permiso de operador, activa `cutclean` por `/uhc dialog scenario:cutclean` y comprueba que `settings.yml` persiste el cambio. También solicita `/uhc info` y confirma su Dialog.

La ruta de fallback para un Dialog API no disponible se cubre en MockBukkit: `/uhc config` debe invocar el inventario clásico y no lanzar una excepción. En Paper, la prueba de humo verifica que el comando llegó a su handler con permisos y que el cambio de escenario se persistió. Esto es evidencia de integración protocolaria y persistencia en CI, no de renderizado gráfico ni de una partida competitiva. MockBukkit comprueba lógica acotada —incluidos escenarios y persistencia— pero no reemplaza recorridos completos dentro de Paper.

## Aún requiere staging y/o clientes humanos

- Ver Dialogs, HUD, tablist y pack en clientes gráficos; interactuar con los botones, `/uhc top`, la actualización del leaderboard y probar rechazo del pack.
- Recorrer la cola `/uhc join`/`leave` y confirmar que `/uhc start` dispersa solo a los jugadores anotados; probar el autoqueue del backend UHC detrás de Velocity.
- Confirmar en un Paper real que el ajuste `mecanicas.regeneracion-natural-salud` aplica el gamerule en el mundo cargado y al reiniciar.
- Los modos nuevos de vetas y `mundo.cuevas.extra-por-chunk` se aplican únicamente en chunks aún no generados: comparar `VANILLA`, `LARGE`, `SMALL_BONUS` y 0/1/4 túneles extra en mundos desechables con la misma semilla, contar bloques/drop rates y comprobar límites de fluidos/superficie.
- Verificar en staging que el populator de Paper 26.3 corre por la ruta `LimitedRegion` sin deadlocks, errores de generación o cambios en chunks ya guardados, y medir el coste durante la pre-generación.
- Confirmar el ETA visible simultáneamente en el footer del TAB, el scoreboard lateral y la bossbar durante una tarea larga en curso y pausada.
- Probar clientes antiguos con ViaVersion/ViaBackwards, incluidos el pack legacy y las restricciones de protocolo.
- Ejecutar una partida completa con al menos dos clientes: scatter, cuenta atrás, PvP, borde, escenarios, eliminaciones, espectador, botín y resultado persistido.
- Probar la reanudación de pre-generación después de reiniciar Paper.
- Medir 100 o más conexiones, y validar MySQL, Discord y proxy con servicios reales.
- Verificar en clientes reales el proxy de combate, sus hitboxes y timing.
- Validar la corrección de proyectiles con dos clientes en Paper 26.3 build 200+: flecha quieto/móvil, disparo rápido de arco, ballesta, tridente, caña, tiro al shooter, invulnerabilidad/espectador, escudos, armadura, encantamientos, arcos con efectos, flechas perforantes, perlas y snowballs. Repetir con ping alto y TPS variable; confirmar que no hay daño duplicado, impactos falsos ni cambios en el comportamiento normal de eventos/escenarios. Confirmar que ender pearls siguen en la ruta vanilla (excluidas de la corrección), que crossbow carting no cambia —la corrección solo busca jugadores— y que en consola el adaptador de Paper no se desactivó por incompatibilidad.

El detalle de instalación, comandos y uso del plugin está en el [README principal](../README.md). Las pruebas pendientes deben hacerse en un servidor desechable de staging, no en una partida pública.
