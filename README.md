# UhcCore

Plugin de Paper para organizar partidas competitivas de **Ultra Hardcore (UHC)** en un servidor: prepara el mundo, distribuye participantes, aplica reglas y escenarios, administra el combate y registra resultados. Está pensado para **una sola partida activa por servidor** y no necesita mods del lado del cliente.

## Producto esperado

El resultado es un JAR instalable en Paper 26.3 que ofrece a jugadores un UHC con pack de recursos obligatorio, paneles en español e inglés y HUD; y a administradores/staff herramientas para configurar, iniciar y moderar partidas. SQLite funciona por defecto. ViaVersion, ViaBackwards, LuckPerms, MySQL, Discord y un proxy son integraciones opcionales, no requisitos para arrancar en modo independiente.

> El cliente headless de CI verifica login 26.3, descarga/validación SHA-1 del pack y recepción del paquete de Dialog. No verifica la representación gráfica, los clics del menú ni una partida completa con clientes humanos. Consulta [límites de validación](docs/validacion-manual.md) antes de usarlo en una liga.

## Requisitos e instalación

- Paper **26.3**, build estable **200 o posterior**, con Paper API **26.3**.
- Java **25**.
- Puerto TCP **8088** accesible para descargas del pack (o el puerto configurado).

El descriptor declara `UhcCore` como nombre técnico y usa **UHC Core** como prefijo visible del plugin y nombre del producto; autor **Denvdrite** y `api-version: '26.3'`. Paper no admite espacios en el identificador del plugin. PacketEvents va sombreado dentro del JAR; no se instala como plugin aparte. ViaVersion, ViaBackwards y LuckPerms son integraciones opcionales. No uses `23.3`: el código y el pack están dirigidos a Paper/Minecraft **26.3**.

1. Copia el JAR en `plugins/` y arranca Paper.
2. Detén el servidor una vez para que se creen `plugins/UhcCore/settings.yml`, `database.yml`, `ranks.yml` y los archivos de idioma.
3. Configura `resource-pack.host-publico` con el DNS/IP pública del servidor y permite el puerto `resource-pack.puerto` en firewall/NAT. El pack es obligatorio; una IP detectada automáticamente puede no ser accesible desde Internet.
4. Arranca de nuevo Paper. Revisa la consola y el comando de información antes de preparar la primera partida.

SQLite es la base de datos predeterminada. Para MySQL, configura `database.yml` antes de iniciar. Si el primer contacto con MySQL falla, el plugin informa el fallback a SQLite; esa base local **no contiene automáticamente** los datos de MySQL.

### Topología de backend

- **Un solo backend:** deja `topologia: STANDALONE`. Los jugadores usan `/uhc join`; `/uhc start` dispersa únicamente a quienes están en cola. `/uhc leave` los quita.
- **Velocity con lobby y UHC separados:** configura `topologia: PROXY` en ambos Paper. En `settings.yml` del lobby usa `proxy-role: LOBBY`; en el backend de partida, `proxy-role: UHC`. Ambos deben tener los nombres de Velocity idénticos en `proxy-lobby` y `proxy-uhc`. `/uhc join` en el lobby envía una solicitud de conexión para ese jugador; el backend UHC lo añade a la cola automáticamente después de cargar el perfil (`proxy-auto-queue: true`, configurable). Una entrada manual con `/server uhc` también funciona. `/uhc start` se ejecuta en el backend UHC.
- Habilita el canal de plugin compatible (`bungee-plugin-message-channel = true`) en Velocity. `/uhc lobby` solicita el retorno al backend cuyo nombre está en `proxy-lobby`. Para compartir perfiles/rangos entre backends, configura ambos con la misma base MySQL; SQLite es local a cada servidor.
- UhcCore **no crea** backends ni una IP pública y no puede registrar automáticamente un hostname de duelos. Define las direcciones/IP, puertos y nombres de servidores en `velocity.toml` y en el hosting/DNS. El traslado automático cubre al jugador que ejecuta `/uhc join`; para transferir un grupo completo desde otro backend hace falta un sistema de party/cola del proxy.

## Compilar y comprobar

Necesita JDK 25. Desde la raíz del repositorio:

```bash
./gradlew test
./gradlew pitest
./gradlew build
python3 scripts/verify_artifacts.py build/libs/uhccore-1.2.0.jar
```

El JAR sombreado se genera en `build/libs/`. La CI ejecuta las pruebas, PIT, valida el JAR y los dos packs, arranca Paper 26.3 y ejecuta un cliente headless de protocolo para comprobar el pack obligatorio y la llegada del paquete Dialog. Es una comprobación automatizada de integración, no una certificación de PvP ni de GUI.

## Funciones

| Función | Para qué sirve | Resultado esperado para el servidor/jugador |
|---|---|---|
| Gestión de partida | Elegibilidad, scatter seguro, cuenta atrás y cierre | El borde queda al menos a 64 bloques de cada posición por defecto; la cuenta atrás (10 s por defecto) comienza después del teletransporte |
| Mundo y pre-generación | Crea el mundo UHC, aplica semilla/radio y genera chunks con checkpoint | Menos generación durante la partida; permite pausar, reanudar o cancelar la tarea. La recuperación tras reinicio de Paper requiere prueba real adicional |
| Scatter y borde | Distribuye participantes y ejecuta fases de reducción del borde | Inicio separado; al acabar cada reducción, solo quien quedó fuera se desplaza al punto más cercano dentro del borde (arista/esquina), sin mover a quienes ya entraron |
| Escenarios configurables | Activa reglas individuales o preajustes UHC Run, Meetup, Caos y Vanilla+ | Cambios persistidos en `settings.yml`; modos de drops incompatibles entre sí se excluyen |
| Minería y recursos | CutClean, Hastey Boys, Timber, Double/Triple Ores, Double or Nothing, Blood Diamonds, Flower Power y Vanilla+ | Cambia drops, herramientas o interacción con recursos según los escenarios activos |
| Restricciones de equipo | Barebones, Diamondless, Goldless, Fireless, Cold Weapons, NoFall, Bowless, Horseless, Maceless y SpearLess | Limita materiales, crafteos, monturas o tipos de daño; Maceless/SpearLess bloquean craftear, no usar objetos ya existentes |
| Combate y botín | TimeBomb, NoClean, Golden Heads, Switcheroo y Bleeding Sweets | Golden Head se fabrica con 8 lingotes de oro alrededor de una cabeza de jugador; es comestible en 0,8 s (la mitad de una manzana dorada) y da Regeneración II durante 7,5 s (1,5× los 5 s de la manzana dorada), más Absorción I durante 2 min |
| Encantamiento | Infinite Enchanter | Entrega mesa, yunque, estanterías, lapislázuli y experiencia al iniciar |
| Combat logger | Mantiene un proxy zombie temporal si alguien se desconecta tras combatir | Permite resolver el combate según la política `AUTO_DEATH` o `FORFEIT` configurada |
| Espectadores y moderación | Freeze, mute, reportes, inspección de jugadores y herramientas staff | Separa tareas de supervisión de los permisos de participante; revisar la política de chat de congelados antes de liga |
| Paneles y HUD | Dialogs para información/administración y leaderboard, tablist y scoreboard | TAB y scoreboard muestran el ETA de pre-generación; tablist incluye rango/contadores, y `/uhc top` abre clasificación en Dialog |
| Estadísticas y persistencia | Perfil, Elo, leaderboard, reportes y checkpoints en SQLite o MySQL | Mantiene resultados entre reinicios de Paper; no recupera una partida activa que se interrumpió |
| Compatibilidad y packs | Política estricta nativa o modo flexible con ViaVersion/ViaBackwards; pack nativo/legacy | Pack obligatorio seleccionado por protocolo. La equivalencia de combate entre versiones no está garantizada |
| Idiomas, rangos y red | Español/inglés, permisos Bukkit/LuckPerms y transferencia compatible con Velocity | `PROXY` admite un backend lobby y otro UHC; `/uhc join` solicita trasladar al jugador y `/uhc lobby` lo devuelve |
| Anuncios | Webhook de Discord opcional | Anuncia eventos de partida si se proporciona un webhook válido |

### Escenarios disponibles

- **Minería:** CutClean, Hastey Boys, Timber, Double Ores, Triple Ores, Double or Nothing, Blood Diamonds, Flower Power y Vanilla+.
- **Combate/botín:** TimeBomb, NoClean, Golden Heads, Switcheroo y Bleeding Sweets.
- **Restricciones:** Barebones, Diamondless, Goldless, Fireless, Cold Weapons, NoFall, Bowless, Horseless, Maceless y SpearLess.
- **Utilidad:** Infinite Enchanter.

TimeBomb y Golden Heads también se pueden ajustar desde sus entradas en `mecanicas` dentro de `settings.yml`. Los preajustes son accesibles en el panel de configuración.

## Comandos y uso

Todos los comandos tienen el prefijo `/uhc` (también se registra `/uhccore`). Los comandos de jugador requieren estar conectado; las acciones administrativas aceptan consola cuando corresponde.

| Comando | Acceso | Uso |
|---|---|---|
| `/uhc help` | Todos | Muestra ayuda |
| `/uhc info` | Jugador | Abre la información pública de la partida |
| `/uhc config` | `uhccore.admin` | Abre ajustes, escenarios, preajustes y controles de mundo |
| `/uhc staff` | `uhccore.staff` | Abre herramientas de moderación |
| `/uhc reports` | `uhccore.staff` | Revisa la cola de reportes |
| `/uhc join` / `/uhc leave` | Jugador | En STANDALONE se anota o sale de la cola; `/uhc start` solo incluye a quienes siguen en ella. En un lobby PROXY, `/uhc join` solicita traslado al backend UHC configurado |
| `/uhc start` | `uhccore.admin` | Inicia si hay al menos dos jugadores aptos en cola y el estado del mundo permite jugar |
| `/uhc reset` | `uhccore.admin` | Prepara el gestor para otra partida finalizada; no restablece el terreno |
| `/uhc pregenerate start\|pause\|resume\|cancel` | `uhccore.admin` | Controla la pre-generación del radio configurado |
| `/uhc border set <radio>` | `uhccore.admin` | Establece el radio inicial exacto y actualiza el borde cargado; solo con partida inactiva |
| `/uhc border <radio> <segundos>` y `/uhc border confirm` | `uhccore.staff` | Programa una reducción manual; confirma dentro de 10 segundos |
| `/uhc freeze <jugador>` / `/uhc unfreeze <jugador\|UUID>` | `uhccore.staff` | Congela o libera un jugador |
| `/uhc mute <jugador>` | `uhccore.staff` | Alterna el mute local de staff |
| `/uhc report <jugador> <motivo>` | Jugador | Envía un reporte de 5–255 caracteres |
| `/uhc top` | Todos | Abre el Dialog de clasificación con rango y contadores K/D/A/victorias/partidas/Elo; en consola lista las mismas estadísticas |
| `/uhc lang es\|en` | Jugador | Cambia el idioma de la interfaz |
| `/uhc rank <jugador> <rango>` | `uhccore.admin` | Asigna un rango fallback |
| `/uhc seed <entero>` | `uhccore.admin` | Define la semilla para un mundo que aún no se haya creado |
| `/uhc lobby` | Jugador | Solicita transferencia al lobby si topología `PROXY` está configurada |

Permisos por defecto: `uhccore.play` para todos; `uhccore.staff`, `uhccore.admin` y `uhccore.proxy` para operadores. LuckPerms es opcional. `/uhc config` requiere `uhccore.admin` (por defecto, operador). Para servidores con LuckPerms, concede `uhccore.admin` explícitamente. Si el Dialog API no puede construir el panel, `/uhc config` abre el inventario clásico de administración y ofrece ejemplos de comandos para escenarios; no falla en silencio. Los cambios guardan `settings.yml`. Las reglas solo se editan cuando la partida está inactiva.

`/uhc pregenerate start` genera el mundo configurado en `mundo.nombre`, usando `mundo.semilla` si aún no existe, hasta cubrir el área del borde de `mundo.radio`; el radio de la tarea se registra y puede pausarse/reanudarse con checkpoint. Si cambias el mundo o el radio con una tarea pendiente, cancélala y comienza otra para evitar reanudar un área distinta. El terreno base usa el generador NORMAL de Minecraft y la semilla solo afecta mundos nuevos. `mundo.venas.modo` permite conservar vetas vanilla, ampliar vetas reales (`LARGE`) o reducirlas y multiplicar drops (`SMALL_BONUS`). El ajuste se aplica solo a chunks que todavía no se hayan generado; configura el modo antes de iniciar la pre-generación. `double-ores`/`triple-ores` se multiplican además del bonus de `SMALL_BONUS`. `mundo.cuevas.extra-por-chunk` permite agregar de 0 a 4 túneles cortos por chunk nuevo (0 conserva solo las cuevas vanilla); el generador evita mineral y bloques fluidos cercanos. `mecanicas.regeneracion-natural-salud` es independiente, por defecto `false`, y también se puede alternar desde el Dialog de administración. `pre-game-seconds` define la cuenta atrás (10 s por defecto), que empieza **después** de terminar el scatter; `mundo.margen-seguridad-borde` define el margen de teletransporte (64 bloques por defecto), y `mecanicas.saturacion-inicial-segundos` el tiempo que se mantiene comida y saturación al máximo (480 s por defecto). Las fases `borde.fases` y `/uhc border` usan duraciones en **segundos**; al terminar cada reducción, los jugadores que sigan fuera se mueven al punto válido más cercano del cuadrado (borde o esquina), conservando altura y orientación. Quienes estén dentro no se teletransportan.

## Límites operativos

- El plugin administra una partida y un mundo UHC a la vez. Para otra partida competitiva, usa un mundo nuevo o restaura uno limpio con su backup.
- Un reinicio durante una partida activa no la reanuda. Los perfiles, reportes y checkpoints de pre-generación sí persisten.
- `ESTRICTO` (predeterminado) acepta el protocolo nativo 777 de Minecraft 26.3. `FLEXIBLE` requiere ViaVersion y ViaBackwards para clientes antiguos, con piso mínimo 755 (1.17); las traducciones pueden alterar hitboxes y timing. No se recomienda FLEXIBLE para competición oficial sin pruebas.
- La corrección experimental de projectile ghosting usa geometría de Paper y llama por reflexión a la ruta interna de impacto de Paper; no depende de ProtocolLib. Esa llamada está acoplada a internals y, si no coincide con el build del servidor, se desactiva de forma segura sin aplicar daño manual. Debe validarse en staging con el build exacto antes de PvP competitivo.

## Documentación adicional

- [Política de compatibilidad y packs](docs/compatibilidad.md)
- [Alcance futuro, no incluido](docs/roadmap.md)
- [Cobertura de pruebas y verificaciones pendientes](docs/validacion-manual.md)
- [Licencia](LICENSE) · [Avisos de dependencias](NOTICE)
