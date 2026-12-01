package com.blackbone.uhccore.domain;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Tracks NoClean windows independently of Bukkit events so expiry and combat rules are testable. */
public final class NoCleanProtection {
    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private final Map<UUID, Long> expiresAt = new HashMap<>();

    public void protect(UUID player, int seconds, long nowNanos) {
        if (player == null || seconds < 1) throw new IllegalArgumentException("Player and positive duration are required");
        expiresAt.put(player, Math.addExact(nowNanos, Math.multiplyExact((long) seconds, NANOS_PER_SECOND)));
    }

    /** True only for damage received while protection is still active. */
    public boolean blocksIncoming(UUID player, long nowNanos) {
        Long expiration = expiresAt.get(player);
        if (expiration == null) return false;
        if (expiration > nowNanos) return true;
        expiresAt.remove(player);
        return false;
    }

    /** Any attack ends the remaining protection but leaves that attack itself valid. */
    public boolean endOnAttack(UUID player, long nowNanos) {
        Long expiration = expiresAt.remove(player);
        return expiration != null && expiration > nowNanos;
    }

    public void expire(long nowNanos) {
        expiresAt.entrySet().removeIf(entry -> entry.getValue() <= nowNanos);
    }

    public void clear() { expiresAt.clear(); }
}
