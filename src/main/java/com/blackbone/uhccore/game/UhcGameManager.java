package com.blackbone.uhccore.game;

import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.db.Database;
import com.blackbone.uhccore.domain.BorderClamp;
import com.blackbone.uhccore.domain.BorderPhase;
import com.blackbone.uhccore.domain.BorderSchedule;
import com.blackbone.uhccore.domain.MatchClock;
import com.blackbone.uhccore.i18n.LocaleManager;
import com.blackbone.uhccore.mechanic.SpectatorManager;
import com.blackbone.uhccore.mechanic.CombatLoggerManager;
import com.blackbone.uhccore.mechanic.GoldenHeadManager;
import com.blackbone.uhccore.mechanic.RandomKillerManager;
import com.blackbone.uhccore.mechanic.TimeBombManager;
import com.blackbone.uhccore.mechanic.UhcFreezeManager;
import com.blackbone.uhccore.network.DiscordAnnouncer;
import com.blackbone.uhccore.stats.StatsManager;
import com.blackbone.uhccore.world.ScatterManager;
import com.blackbone.uhccore.world.WorldManager;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import java.time.Duration;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.Material;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;

/** One active match; rules and participants are snapshotted before scatter. */
public final class UhcGameManager implements Listener {
    public static final class ProfilesLoadingException extends IllegalStateException { }

    /** A failed scatter or shutdown during the countdown must not destroy lobby inventories. */
    private static final class PregamePlayer {
        final Location origin;
        final ItemStack[] inventory;
        final ItemStack[] enderChest;
        final List<PotionEffect> effects;
        final GameMode mode;
        final double health;
        final double absorption;
        final int food;
        final float saturation;
        final int level;
        final float experience;
        final int fireTicks;
        final int freezeTicks;
        final float fallDistance;
        final int air;
        final int noDamageTicks;

        PregamePlayer(Player player) {
            origin = player.getLocation().clone();
            inventory = copy(player.getInventory().getContents());
            enderChest = copy(player.getEnderChest().getContents());
            effects = List.copyOf(player.getActivePotionEffects());
            mode = player.getGameMode();
            health = player.getHealth(); absorption = player.getAbsorptionAmount();
            food = player.getFoodLevel(); saturation = player.getSaturation();
            level = player.getLevel(); experience = player.getExp();
            fireTicks = player.getFireTicks(); freezeTicks = player.getFreezeTicks();
            fallDistance = player.getFallDistance(); air = player.getRemainingAir();
            noDamageTicks = player.getNoDamageTicks();
        }

        private static ItemStack[] copy(ItemStack[] items) {
            ItemStack[] saved = items.clone();
            for (int i = 0; i < saved.length; i++) if (saved[i] != null) saved[i] = saved[i].clone();
            return saved;
        }

        void restore(Player player, boolean immediate) {
            player.setGameMode(mode);
            player.getInventory().setContents(copy(inventory));
            player.getEnderChest().setContents(copy(enderChest));
            player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
            for (PotionEffect effect : effects) player.addPotionEffect(effect);
            player.setHealth(Math.min(health, player.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()));
            player.setAbsorptionAmount(absorption);
            player.setFoodLevel(food); player.setSaturation(saturation);
            player.setLevel(level); player.setExp(experience);
            player.setFireTicks(fireTicks); player.setFreezeTicks(freezeTicks);
            player.setFallDistance(fallDistance); player.setRemainingAir(air);
            player.setNoDamageTicks(noDamageTicks);
            if (immediate) player.teleport(origin);
            else player.teleportAsync(origin);
        }
    }

    private final Plugin plugin;
    private final Settings settings;
    private final WorldManager worlds;
    private final ScatterManager scatter;
    private final StatsManager stats;
    private final Database database;
    private final LocaleManager locales;
    private final TimeBombManager bombs;
    private final GoldenHeadManager heads;
    private final RandomKillerManager hunter;
    private final UhcFreezeManager freeze;
    private final DiscordAnnouncer discord;
    private final MatchClock clock = new MatchClock();
    private final Set<UUID> alive = new HashSet<>();
    private final Set<UUID> queued = new HashSet<>();
    private final Set<UUID> eliminated = new HashSet<>();
    private final Map<UUID, String> names = new HashMap<>();
    private final Map<UUID, PregamePlayer> pregamePlayers = new HashMap<>();
    private final List<UUID> eliminationOrder = new ArrayList<>();
    private final List<CompletableFuture<Void>> statsWrites = new ArrayList<>();
    private boolean resultConfirmed;
    private CompletableFuture<Void> pendingScatter;
    private CombatLoggerManager combat;
    private SpectatorManager spectators;
    private com.blackbone.uhccore.mechanic.ScenarioManager scenarios;
    private BorderSchedule border;
    private boolean scatterReady;
    private int borderPhase = -1;
    private long borderTransition;
    private long lastSecond = -1;
    private int lastCountdownSecond = -1;
    private long startedWall;
    private UUID matchId;

    public UhcGameManager(Plugin plugin, Settings settings, WorldManager worlds, ScatterManager scatter,
                          StatsManager stats, Database database, LocaleManager locales, TimeBombManager bombs,
                          GoldenHeadManager heads, RandomKillerManager hunter, UhcFreezeManager freeze,
                          DiscordAnnouncer discord) {
        this.plugin = plugin; this.settings = settings; this.worlds = worlds; this.scatter = scatter;
        this.stats = stats; this.database = database; this.locales = locales;
        this.bombs = bombs; this.heads = heads; this.hunter = hunter; this.freeze = freeze; this.discord = discord;
    }

    public void setCombat(CombatLoggerManager combat) { this.combat = combat; }
    public void setSpectators(SpectatorManager spectators) { this.spectators = java.util.Objects.requireNonNull(spectators); }
    public void setScenarios(com.blackbone.uhccore.mechanic.ScenarioManager scenarios) { this.scenarios = scenarios; }
    public MatchClock.State state() { return clock.state(); }
    public boolean running() { return clock.state() == MatchClock.State.RUNNING; }
    public boolean resultConfirmed() { return resultConfirmed; }
    public boolean editable() { return clock.state() == MatchClock.State.IDLE || clock.state() == MatchClock.State.FINISHED; }
    public boolean isAlive(UUID id) { return alive.contains(id); }
    public boolean isEliminated(UUID id) { return eliminated.contains(id); }
    public boolean isQueued(UUID id) { return queued.contains(id); }
    public int queuedCount() { return queued.size(); }

    public boolean queue(Player player) {
        if (clock.state() != MatchClock.State.IDLE || freeze.isFrozen(player.getUniqueId())
            || !player.hasPermission("uhccore.play") || !stats.ready(player.getUniqueId())) return false;
        return queued.add(player.getUniqueId());
    }

    public boolean unqueue(UUID id) {
        return !alive.contains(id) && queued.remove(id);
    }
    public boolean shouldSpectate(UUID id) {
        return eliminated.contains(id) || (state() != MatchClock.State.IDLE
            && (!alive.contains(id) || combat.hasProxy(id)));
    }
    public Set<UUID> alive() { return Set.copyOf(alive); }
    public BorderSchedule schedule() { return border == null ? settings.borderSchedule() : border; }
    public int borderPhase() { return borderPhase; }
    public int secondsRemaining() { return clock.remaining(now()); }
    public long elapsed() { return clock.elapsed(now()); }
    public String name(UUID uuid) { return names.getOrDefault(uuid, uuid.toString()); }

    private static long now() { return System.nanoTime() / 1_000_000L; }

    public boolean begin() {
        if (clock.state() != MatchClock.State.IDLE) return false;
        List<Player> players = queued.stream().map(Bukkit::getPlayer).filter(java.util.Objects::nonNull)
            .filter(Player::isOnline).filter(player -> !freeze.isFrozen(player.getUniqueId()))
            .filter(player -> player.hasPermission("uhccore.play"))
            .toList();
        queued.removeIf(id -> Bukkit.getPlayer(id) == null || players.stream().noneMatch(p -> p.getUniqueId().equals(id)));
        if (players.size() < 2) throw new IllegalStateException("At least two eligible players must join the queue");
        if (players.stream().anyMatch(player -> !stats.ready(player.getUniqueId()))) {
            throw new ProfilesLoadingException();
        }
        border = settings.borderSchedule();
        borderTransition++; // invalidate delayed clamps left over from a prior match
        World world = worlds.ensureWorld();
        worlds.resetBorder();
        matchId = UUID.randomUUID();
        resultConfirmed = false;
        statsWrites.clear();
        alive.clear(); eliminated.clear(); names.clear(); eliminationOrder.clear(); pregamePlayers.clear();
        scatterReady = false; borderPhase = -1; lastSecond = -1; lastCountdownSecond = -1;
        clock.beginWaiting(settings.integer("pre-game-seconds"), now());
        try {
            for (Player player : players) {
                alive.add(player.getUniqueId()); names.put(player.getUniqueId(), player.getName());
                player.closeInventory();
                pregamePlayers.put(player.getUniqueId(), new PregamePlayer(player));
                player.getInventory().clear();
                if (scenarios != null) scenarios.giveStartKit(player);
                // The Ender chest is persistent across deaths and matches; leaving it intact
                // would allow equipment from an earlier UHC to enter a fresh ranked match.
                player.getEnderChest().clear();
                player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
                player.setGameMode(GameMode.SURVIVAL);
                player.setHealth(player.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
                player.setAbsorptionAmount(0);
                player.setFireTicks(0); player.setFreezeTicks(0); player.setFallDistance(0);
                player.setNoDamageTicks(0); player.setRemainingAir(player.getMaximumAir());
                player.setFoodLevel(20); player.setSaturation(20); player.setLevel(0); player.setExp(0);
            }
            int separation = settings.bool("mecanicas.scatter-seguro") ? settings.integer("mundo.min-distancia-scatter") : 16;
            pendingScatter = scatter.scatter(players, world, settings.integer("mundo.radio"),
                settings.scatterBorderInset(), separation);
            pendingScatter.whenComplete((ignored, error) -> {
                if (!plugin.isEnabled() || clock.state() != MatchClock.State.PREGAME) return;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (clock.state() != MatchClock.State.PREGAME) return;
                    if (error != null) {
                        plugin.getLogger().severe("Scatter failed: " + error.getMessage());
                        abortPregame();
                        for (Player player : Bukkit.getOnlinePlayers()) locales.send(player, "match.scatter-failed");
                        return;
                    }
                    if (!clock.startCountdown(now())) {
                        abortPregame();
                        return;
                    }
                    lastCountdownSecond = -1;
                    scatterReady = true;
                    for (UUID id : alive) {
                        Player participant = Bukkit.getPlayer(id);
                        if (participant != null) locales.send(participant, "match.pregame",
                            "seconds", String.valueOf(settings.integer("pre-game-seconds")));
                    }
                });
            });
            return true;
        } catch (RuntimeException ex) {
            abortPregame(true);
            throw ex;
        }
    }

    private void abortPregame() { abortPregame(false); }

    private void abortPregame(boolean immediate) {
        if (clock.state() != MatchClock.State.PREGAME) return;
        clock.reset();
        if (pendingScatter != null) pendingScatter.cancel(false);
        pendingScatter = null;
        for (Map.Entry<UUID, PregamePlayer> entry : pregamePlayers.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline()) entry.getValue().restore(player, immediate);
        }
        pregamePlayers.clear();
        if (spectators != null) spectators.restoreLateJoiners();
        alive.clear(); names.clear(); eliminationOrder.clear(); statsWrites.clear();
        border = null; scatterReady = false; matchId = null;
    }

    public void close() { abortPregame(true); }

    public void reset() {
        if (clock.state() != MatchClock.State.FINISHED) throw new IllegalStateException("Finish the match first");
        if (!resultConfirmed) throw new IllegalStateException("Ranked result NOT CONFIRMED in database; resolve persistence before reset");
        combat.clearRound();
        clock.reset(); hunter.reset(); resultConfirmed = false; statsWrites.clear();
        alive.clear(); names.clear(); eliminationOrder.clear();
        // Retain eliminated IDs until the next match starts: an offline player
        // may still have a pre-death inventory saved on disk and must be cleared
        // if they reconnect between reset and the next scatter.
        border = null; scatterReady = false;
        stats.discardOffline();
    }

    public void tick() {
        if (clock.state() == MatchClock.State.PREGAME && scatterReady && clock.ready(now())) {
            if (alive.size() < 2) {
                abortPregame();
                for (Player player : Bukkit.getOnlinePlayers()) locales.send(player, "match.scatter-failed");
                return;
            }
            clock.start(now());
            queued.removeAll(alive);
            pendingScatter = null;
            pregamePlayers.clear();
            startedWall = System.currentTimeMillis();
            // Gameplay has started now; player-facing feedback must not wait on a DB transaction.
            for (Player player : Bukkit.getOnlinePlayers()) locales.send(player, "match.started",
                "count", String.valueOf(alive.size()));
            UUID startedId = matchId;
            int participants = alive.size();
            discord.announce("UHC started: " + participants + " players. World: " + worlds.ensureWorld().getName());
            statsWrites.add(stats.participation(Bukkit.getOnlinePlayers().stream()
                .filter(p -> alive.contains(p.getUniqueId())).map(p -> (Player) p).toList())
                .whenComplete((ignored, error) -> {
                    if (error != null) {
                        plugin.getLogger().log(Level.SEVERE, "Match " + startedId + " participation NOT CONFIRMED", error);
                    }
                }));
        }
        if (clock.state() == MatchClock.State.PREGAME && scatterReady && !clock.ready(now())) {
            int remaining = clock.remaining(now());
            if (remaining > 0 && remaining <= 10 && remaining != lastCountdownSecond) {
                lastCountdownSecond = remaining;
                for (UUID id : alive) {
                    Player participant = Bukkit.getPlayer(id);
                    if (participant != null) participant.showTitle(Title.title(
                        Component.text(remaining, NamedTextColor.GOLD),
                        locales.text(participant, "match.countdown-title"),
                        Title.Times.times(Duration.ZERO, Duration.ofSeconds(1), Duration.ofMillis(100))));
                }
            }
        }
        if (!running()) return;
        long seconds = elapsed();
        if (seconds == lastSecond) return;
        lastSecond = seconds;
        if (seconds < settings.initialSaturationSeconds()) {
            for (UUID id : alive) {
                Player participant = Bukkit.getPlayer(id);
                if (participant != null && participant.getWorld() == worlds.world()) {
                    participant.setFoodLevel(20);
                    participant.setSaturation(20.0f);
                }
            }
        }
        for (int i = borderPhase + 1; i < border.phases().size(); i++) {
            BorderPhase phase = border.phases().get(i);
            if (seconds < phase.startSeconds()) break;
            borderPhase = i;
            World world = worlds.ensureWorld();
            if (world.getWorldBorder().getSize() / 2.0 > phase.targetRadius()) {
                shrinkBorder(world, phase.targetRadius(), phase.durationSeconds());
                for (Player player : Bukkit.getOnlinePlayers()) locales.send(player, "match.border-phase",
                    "radius", String.valueOf(phase.targetRadius()), "seconds", String.valueOf(phase.durationSeconds()));
            }
        }
        hunter.tick(seconds, alive);
    }

    public void manualBorder(int radius, int seconds) {
        if (!running() || radius < 5 || seconds < 1 || radius >= worlds.ensureWorld().getWorldBorder().getSize() / 2) {
            throw new IllegalArgumentException("Border must shrink during a running match");
        }
        shrinkBorder(worlds.ensureWorld(), radius, seconds);
    }

    private void shrinkBorder(World world, int radius, int durationSeconds) {
        long transition = ++borderTransition;
        // Paper's changeSize(double, long) overload takes ticks. Convert the
        // seconds from settings exactly once, and clamp only after the animation.
        long durationTicks = Math.multiplyExact((long) durationSeconds, 20L);
        world.getWorldBorder().changeSize(radius * 2.0, durationTicks);
        long delayTicks = Math.addExact(durationTicks, 1L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!running() || transition != borderTransition || !world.equals(worlds.world())) return;
            var border = world.getWorldBorder();
            var center = border.getCenter();
            double targetRadius = radius;
            for (Player player : world.getPlayers()) {
                Location current = player.getLocation();
                BorderClamp.Point point = BorderClamp.nearestInside(current.getX(), current.getZ(),
                    center.getX(), center.getZ(), targetRadius);
                if (Double.compare(point.x(), current.getX()) == 0
                    && Double.compare(point.z(), current.getZ()) == 0) continue;
                Location destination = current.clone();
                destination.setX(point.x());
                destination.setZ(point.z());
                if (!player.teleport(destination)) {
                    plugin.getLogger().warning("Could not move " + player.getName()
                        + " inside the completed world-border shrink");
                }
            }
        }, delayTicks);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void noPregameDamage(EntityDamageEvent event) {
        if (clock.state() == MatchClock.State.PREGAME && event.getEntity() instanceof Player player
            && alive.contains(player.getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void death(PlayerDeathEvent event) {
        Player victim = event.getPlayer();
        if (!running() || !alive.contains(victim.getUniqueId())) return;
        UUID killer = victim.getKiller() != null ? victim.getKiller().getUniqueId() : combat.killerFor(victim.getUniqueId());
        if (killer != null && !alive.contains(killer)) killer = null;
        List<ItemStack> loot = event.getDrops().stream().map(ItemStack::clone).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        if (scenarios != null) loot.addAll(scenarios.extraDeathLoot(victim));
        event.getDrops().clear();
        victim.getEnderChest().clear();
        if (settings.bool("mecanicas.golden-heads")
            && (scenarios == null || !scenarios.enabled("barebones"))
            && ThreadLocalRandom.current().nextDouble() < settings.decimal("mecanicas.golden-heads-probabilidad")) {
            loot.add(heads.create(victim));
        }
        ItemStack skull = skull(victim);
        int experience = event.getDroppedExp();
        event.setDroppedExp(0); event.setShowDeathMessages(false);
        bombs.create(victim.getName(), victim.getLocation(), skull, loot, experience);
        eliminate(victim.getUniqueId(), victim.getName(), killer, combat.assistsFor(victim.getUniqueId(), killer));
    }

    private ItemStack skull(Player player) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setPlayerProfile(player.getPlayerProfile());
        item.setItemMeta(meta);
        return item;
    }

    public void proxyDeath(UUID id, String name, org.bukkit.Location location, List<ItemStack> loot,
                           ItemStack head, UUID killer, Set<UUID> assists) {
        if (!running() || !alive.contains(id)) return;
        bombs.create(name, location, head, loot, 0);
        // Reconnect can race the proxy's death: a spectator may still have the
        // original inventory loaded from playerdata. Never leave two copies of
        // the loot (online player and the death drops) on that path.
        Player connected = Bukkit.getPlayer(id);
        if (connected != null && connected.isOnline()) {
            if (spectators != null) spectators.retireConnectedParticipant(connected);
            else {
                connected.getEnderChest().clear();
                connected.getInventory().clear();
                connected.setGameMode(GameMode.SPECTATOR);
            }
        }
        eliminate(id, name, killer != null && alive.contains(killer) ? killer : null, assists);
    }

    private void eliminate(UUID id, String name, UUID killer, Set<UUID> assists) {
        if (!alive.remove(id)) return;
        if (scenarios != null) scenarios.onKill(killer);
        eliminated.add(id); eliminationOrder.add(id);
        int bounty = hunter.bounty(id, killer);
        UUID eliminatedMatchId = matchId;
        int survivors = alive.size();
        String creditedName = killer == null ? "" : name(killer);
        statsWrites.add(stats.death(id, name, killer, creditedName, assists, bounty)
            .whenComplete((ignored, error) -> {
                if (error != null) {
                    plugin.getLogger().log(Level.SEVERE,
                        "Match " + eliminatedMatchId + " elimination of " + id + " NOT CONFIRMED", error);
                } else if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!eliminatedMatchId.equals(matchId)) return;
                    for (Player player : Bukkit.getOnlinePlayers()) locales.send(player, "match.eliminated",
                        "player", name, "alive", String.valueOf(survivors));
                    discord.announce("UHC elimination: " + name
                        + (creditedName.isBlank() ? "" : " by " + creditedName) + ". Alive: " + survivors);
                });
            }));
        maybeFinish();
    }

    public void forfeit(Player player) {
        if (!running() || !alive.contains(player.getUniqueId()) || combat.hasProxy(player.getUniqueId())) return;
        List<ItemStack> loot = new ArrayList<>();
        for (ItemStack item : player.getInventory().getContents()) if (item != null && !item.getType().isAir()) loot.add(item.clone());
        bombs.create(player.getName(), player.getLocation(), skull(player), loot, 0);
        // Player data is saved on logout. Without clearing it here the same items
        // survive in the offline inventory AND in the death chest/ground drops.
        player.getInventory().clear();
        player.getEnderChest().clear();
        player.setGameMode(GameMode.SPECTATOR);
        combat.forget(player.getUniqueId());
        eliminate(player.getUniqueId(), player.getName(), null, Set.of());
    }

    public void recheckWinner() { maybeFinish(); }

    private void maybeFinish() {
        if (alive.size() > 1 || !running()) return;
        UUID winner = alive.stream().findFirst().orElse(null);
        if (winner != null && combat.hasProxy(winner)) return;
        clock.finish();
        if (spectators != null) spectators.restoreLateJoiners();
        resultConfirmed = false;
        if (winner != null) statsWrites.add(stats.victory(winner, name(winner)));
        List<UUID> ranking = new ArrayList<>(alive);
        for (int i = eliminationOrder.size() - 1; i >= 0; i--) ranking.add(eliminationOrder.get(i));
        String standing = ranking.stream().limit(5).map(id -> name(id)).collect(java.util.stream.Collectors.joining(", "));
        UUID winningId = winner;
        UUID completedMatchId = matchId;
        long startedAt = startedWall;
        long endedAt = System.currentTimeMillis();
        String finalRanking = ranking.stream().map(UUID::toString).collect(java.util.stream.Collectors.joining(","));
        // Do not record or announce a ranked result unless every stats transaction succeeded.
        CompletableFuture.allOf(statsWrites.toArray(CompletableFuture[]::new))
            .thenCompose(ignored -> database.async(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO matches(id,started_ms,ended_ms,winner_uuid,ranking) VALUES(?,?,?,?,?)")) {
                    statement.setString(1, completedMatchId.toString()); statement.setLong(2, startedAt);
                    statement.setLong(3, endedAt);
                    statement.setString(4, winningId == null ? null : winningId.toString());
                    statement.setString(5, finalRanking);
                    statement.executeUpdate();
                }
                return null;
            }))
            .whenComplete((ignored, error) -> {
                if (error != null) {
                    plugin.getLogger().log(Level.SEVERE,
                        "Match " + completedMatchId + " result NOT CONFIRMED; reset blocked until repaired", error);
                } else if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!completedMatchId.equals(matchId) || state() != MatchClock.State.FINISHED) return;
                    resultConfirmed = true;
                    discord.announce("UHC finished. Winner: " + (winningId == null ? "none" : name(winningId))
                        + ". Ranking: " + standing);
                    for (Player player : Bukkit.getOnlinePlayers()) locales.send(player, "match.finished",
                        "winner", winningId == null ? "-" : name(winningId), "ranking", standing);
                });
            });
    }

    @EventHandler(priority = EventPriority.HIGHEST) public void quit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        queued.remove(player.getUniqueId());
        if (clock.state() == MatchClock.State.PREGAME) {
            alive.remove(player.getUniqueId());
            PregamePlayer original = pregamePlayers.get(player.getUniqueId());
            // Keep the snapshot until the match actually starts: a player can
            // reconnect during scatter and still needs rollback if it fails.
            if (original != null) original.restore(player, true);
            if (alive.size() < 2) abortPregame();
        } else forfeit(player);
    }

    @EventHandler public void join(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // SpectatorManager owns late-join inventory backup BEFORE equip/clear.
        // Only a still-living combat-logger with a proxy is handled here.
        if (alive.contains(player.getUniqueId()) && combat.hasProxy(player.getUniqueId())) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && combat.hasProxy(player.getUniqueId())) {
                    player.setGameMode(GameMode.SPECTATOR);
                }
            });
        }
    }
}
