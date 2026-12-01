package com.blackbone.uhccore.hud;

import com.blackbone.uhccore.i18n.LocaleManager;
import com.blackbone.uhccore.permission.RankManager;
import com.blackbone.uhccore.stats.StatsManager;
import com.blackbone.uhccore.world.PregenerationManager;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerListHeaderAndFooter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;

/** One delta packet per batch, no scoreboard Teams, retaining signed skin texture properties. */
public final class TablistPackets {
    private record Snapshot(String rank, int ping, org.bukkit.GameMode mode, String stats) { }
    private final Map<UUID, Snapshot> previous = new HashMap<>();
    private final LocaleManager locales;
    private final RankManager ranks;
    private final StatsManager stats;
    private final PregenerationManager generation;

    public TablistPackets(LocaleManager locales, RankManager ranks, StatsManager stats) {
        this(locales, ranks, stats, null);
    }

    public TablistPackets(LocaleManager locales, RankManager ranks, StatsManager stats, PregenerationManager generation) {
        this.locales = locales; this.ranks = ranks; this.stats = stats; this.generation = generation;
    }

    public void update(List<Player> players) {
        Set<UUID> present = new HashSet<>();
        Set<UUID> newViewers = new HashSet<>();
        List<WrapperPlayServerPlayerInfoUpdate.PlayerInfo> added = new ArrayList<>();
        List<WrapperPlayServerPlayerInfoUpdate.PlayerInfo> changed = new ArrayList<>();
        for (Player player : players) {
            UUID uuid = player.getUniqueId(); present.add(uuid);
            String rank = ranks.prefix(player);
            Snapshot current = new Snapshot(rank, Math.max(0, player.getPing()), player.getGameMode(), statsSummary(player));
            Snapshot before = previous.put(uuid, current);
            if (before == null) { added.add(info(player, rank)); newViewers.add(uuid); }
            else if (!before.equals(current)) changed.add(info(player, rank));
        }
        List<UUID> removed = previous.keySet().stream().filter(id -> !present.contains(id)).toList();
        removed.forEach(previous::remove);
        PregenerationManager.Progress generationProgress = generation == null ? null : generation.progress();
        for (Player viewer : players) {
            // Wrappers are channel/version-specific after encoding: never reuse across viewers.
            List<WrapperPlayServerPlayerInfoUpdate.PlayerInfo> joinEntries = newViewers.contains(viewer.getUniqueId())
                ? players.stream().map(player -> info(player, ranks.prefix(player))).toList() : added;
            if (!joinEntries.isEmpty()) PacketEvents.getAPI().getPlayerManager().sendPacket(viewer,
                new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(
                    WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER,
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_DISPLAY_NAME,
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_GAME_MODE,
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LATENCY,
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_HAT), joinEntries));
            if (!changed.isEmpty()) PacketEvents.getAPI().getPlayerManager().sendPacket(viewer,
                new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_DISPLAY_NAME,
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_GAME_MODE,
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LATENCY), changed));
            if (!removed.isEmpty()) PacketEvents.getAPI().getPlayerManager().sendPacket(viewer,
                new WrapperPlayServerPlayerInfoRemove(removed));
            Component footer = locales.text(viewer, "hud.tab-footer");
            if (generationProgress != null && (generationProgress.state() == PregenerationManager.State.RUNNING
                || generationProgress.state() == PregenerationManager.State.PAUSED)) {
                footer = footer.append(Component.text("\n")).append(locales.text(viewer, "hud.tab-generation",
                    "done", String.valueOf(generationProgress.generated()),
                    "total", String.valueOf(generationProgress.total()),
                    "speed", String.format(java.util.Locale.ROOT, "%.1f", generationProgress.perSecond()),
                    "eta", generationProgress.etaSeconds() < 0 ? "-" : generationProgress.etaSeconds() + "s"));
            }
            PacketEvents.getAPI().getPlayerManager().sendPacket(viewer,
                new WrapperPlayServerPlayerListHeaderAndFooter(locales.text(viewer, "hud.tab-header"), footer));
        }
    }

    private String statsSummary(Player player) {
        if (!stats.ready(player.getUniqueId())) return "";
        var profile = stats.get(player.getUniqueId(), player.getName());
        return "K" + profile.kills() + " D" + profile.deaths() + " A" + profile.assists()
            + " W" + profile.wins() + " G" + profile.played() + " E" + profile.elo();
    }

    private WrapperPlayServerPlayerInfoUpdate.PlayerInfo info(Player player, String rank) {
        List<TextureProperty> textures = player.getPlayerProfile().getProperties().stream()
            .filter(property -> property.getName().equals("textures"))
            .map(property -> new TextureProperty(property.getName(), property.getValue(), property.getSignature()))
            .toList();
        UserProfile profile = new UserProfile(player.getUniqueId(), player.getName(), textures);
        Component display = locales.prefix(rank).append(Component.space())
            .append(Component.text(player.getName(), TextColor.fromHexString("#E8EDF3")));
        String counters = statsSummary(player);
        if (!counters.isEmpty()) display = display.append(Component.text(" · " + counters,
            TextColor.fromHexString("#B6C2D0")));
        return new WrapperPlayServerPlayerInfoUpdate.PlayerInfo(profile, true, Math.max(0, player.getPing()),
            com.github.retrooper.packetevents.protocol.player.GameMode.valueOf(player.getGameMode().name()),
            display, null, 0, true);
    }
}
