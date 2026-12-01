package com.blackbone.uhccore.mechanic;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.logging.Level;
import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Compensates for projectile/player collisions skipped between discrete entity ticks.
 * Collision detection is continuous and uses Bukkit geometry; actual hits are delegated
 * to Paper's own projectile hit path so normal damage, protection and hit events still run.
 * The latter is accessed reflectively to avoid compile-time NMS coupling.
 */
public final class ProjectileGhostingFix implements Listener {
    private static final int BASE_CUTS = 6;
    private static final int MAX_CUTS = 48;
    private static final double SEARCH_PADDING = 1.5;
    private static final double STATIONARY_SPEED_SQUARED = 0.0004;

    private final Plugin plugin;
    private final Set<Projectile> tracked = Collections.newSetFromMap(new WeakHashMap<>());
    private final Map<Projectile, Long> handledAtTick = new WeakHashMap<>();
    private long tick;
    private boolean warnedIncompatible;
    private boolean incompatiblePaper;

    public ProjectileGhostingFix(Plugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onServerTickStart(ServerTickStartEvent event) {
        tick();
    }

    /** Runs before vanilla entity movement, matching the interval being swept. */
    private void tick() {
        tick++;
        for (Projectile projectile : new ArrayList<>(tracked)) {
            if (!isUsable(projectile) || projectile.isOnGround()) continue;
            Vector velocity = projectile.getVelocity();
            if (velocity.lengthSquared() < 1.0e-8) continue;

            Box oldProjectile = Box.of(projectile.getBoundingBox());
            Box nextProjectile = oldProjectile.move(velocity.getX(), velocity.getY(), velocity.getZ());
            BoundingBox broadphase = oldProjectile.union(nextProjectile).bukkit().expand(SEARCH_PADDING);
            int cuts = cutsFor(velocity);
            Entity shooter = projectile.getShooter() instanceof Entity entity ? entity : null;
            List<TargetHit> possibleHits = new ArrayList<>();
            for (Entity candidate : projectile.getWorld().getNearbyEntities(broadphase,
                    entity -> entity instanceof Player player && !player.isDead())) {
                Player target = (Player) candidate;
                if (target.getGameMode() == GameMode.SPECTATOR
                        || (shooter != null && shooter.getUniqueId().equals(target.getUniqueId()))) continue;

                Vector targetVelocity = target.getVelocity();
                Box oldTarget = Box.of(target.getBoundingBox());
                Box nextTarget = oldTarget.move(targetVelocity.getX(), targetVelocity.getY(), targetVelocity.getZ());
                double progress = firstOverlap(oldProjectile, nextProjectile, oldTarget, nextTarget, cuts);
                if (progress >= 0) {
                    Box projectileAtHit = oldProjectile.lerp(nextProjectile, progress);
                    Box targetAtHit = oldTarget.lerp(nextTarget, progress);
                    if (clearPath(projectile.getWorld(), oldProjectile, projectileAtHit)
                            && clearPath(projectile.getWorld(), projectileAtHit, targetAtHit)) {
                        possibleHits.add(new TargetHit(target, progress));
                    }
                }
            }
            possibleHits.sort(Comparator.comparingDouble(TargetHit::progress));
            for (TargetHit possibleHit : possibleHits) {
                if (registerHit(projectile, possibleHit.target())) break;
            }
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.NORMAL)
    public void onSpawn(EntitySpawnEvent event) {
        // AntiProjectileGhosting reports a known pearl-catching regression; keep pearls on vanilla collision.
        if (event.getEntity() instanceof Projectile projectile && !(projectile instanceof EnderPearl)) {
            tracked.add(projectile);
        }
    }

    @EventHandler
    public void onRemove(EntityRemoveEvent event) {
        if (event.getEntity() instanceof Projectile projectile) {
            tracked.remove(projectile);
            handledAtTick.remove(projectile);
        }
    }

    /** Covers the complementary case: a player crosses a nearly stationary projectile. */
    @EventHandler(ignoreCancelled = true, priority = EventPriority.NORMAL)
    public void onPlayerMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || from.getWorld() == null || from.getWorld() != to.getWorld()
                || (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ())) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        Box currentPlayer = Box.of(player.getBoundingBox());
        Vector offset = from.toVector().subtract(to.toVector());
        Box previousPlayer = currentPlayer.move(offset.getX(), offset.getY(), offset.getZ());
        BoundingBox broadphase = previousPlayer.union(currentPlayer).bukkit().expand(SEARCH_PADDING);
        for (Entity entity : from.getWorld().getNearbyEntities(broadphase,
                candidate -> candidate instanceof Projectile)) {
            Projectile projectile = (Projectile) entity;
            if (!tracked.contains(projectile) || !isUsable(projectile) || projectile.isOnGround()
                    || projectile.getVelocity().lengthSquared() > STATIONARY_SPEED_SQUARED
                    || isShooter(projectile, player)) continue;
            Box projectileBox = Box.of(projectile.getBoundingBox());
            double progress = firstOverlap(projectileBox, projectileBox, previousPlayer, currentPlayer, BASE_CUTS);
            if (progress >= 0 && clearPath(from.getWorld(), projectileBox, previousPlayer.lerp(currentPlayer, progress))) {
                registerHit(projectile, player);
            }
        }
    }

    private boolean registerHit(Projectile projectile, Player target) {
        if (incompatiblePaper || handledAtTick.getOrDefault(projectile, Long.MIN_VALUE) == tick) return false;
        try {
            if (!PaperHitInvoker.invoke(projectile, target)) return false;
            handledAtTick.put(projectile, tick);
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            incompatiblePaper = true;
            if (!warnedIncompatible) {
                warnedIncompatible = true;
                plugin.getLogger().log(Level.SEVERE,
                        "Projectile ghosting correction disabled: this Paper build does not expose the expected projectile hit internals. "
                                + "No manual damage fallback will be used.", exception);
            }
            return false;
        }
    }

    private static boolean isUsable(Projectile projectile) {
        return projectile.isValid() && !projectile.isDead();
    }

    private static boolean isShooter(Projectile projectile, Player player) {
        return projectile.getShooter() instanceof Entity shooter
                && shooter.getUniqueId().equals(player.getUniqueId());
    }

    static int cutsFor(Vector velocity) {
        return Math.max(BASE_CUTS, Math.min(MAX_CUTS,
                (int) Math.ceil(BASE_CUTS * Math.max(1.0, velocity.length() / 2.5))));
    }

    static boolean sweptOverlap(Box projectileStart, Box projectileEnd, Box targetStart, Box targetEnd, int cuts) {
        return firstOverlap(projectileStart, projectileEnd, targetStart, targetEnd, cuts) >= 0;
    }

    private static double firstOverlap(Box projectileStart, Box projectileEnd, Box targetStart, Box targetEnd, int cuts) {
        for (int cut = 0; cut <= cuts; cut++) {
            double progress = (double) cut / cuts;
            if (projectileStart.lerp(projectileEnd, progress).intersects(targetStart.lerp(targetEnd, progress))) {
                return progress;
            }
        }
        return -1;
    }

    private static boolean clearPath(World world, Box projectile, Box target) {
        double startX = (projectile.minX + projectile.maxX) / 2;
        double startY = (projectile.minY + projectile.maxY) / 2;
        double startZ = (projectile.minZ + projectile.maxZ) / 2;
        double endX = clamp(startX, target.minX, target.maxX);
        double endY = clamp(startY, target.minY, target.maxY);
        double endZ = clamp(startZ, target.minZ, target.maxZ);
        Vector direction = new Vector(endX - startX, endY - startY, endZ - startZ);
        double distanceSquared = direction.lengthSquared();
        if (distanceSquared < 1.0e-8) return true;
        double distance = Math.sqrt(distanceSquared);
        var hit = world.rayTraceBlocks(new Location(world, startX, startY, startZ), direction,
                distance, FluidCollisionMode.NEVER, true);
        return hit == null || hit.getHitPosition().distanceSquared(new Vector(startX, startY, startZ))
                >= distanceSquared - 0.01;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private record TargetHit(Player target, double progress) { }

    record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        static Box of(BoundingBox box) {
            return new Box(box.getMinX(), box.getMinY(), box.getMinZ(),
                    box.getMaxX(), box.getMaxY(), box.getMaxZ());
        }

        Box move(double x, double y, double z) {
            return new Box(minX + x, minY + y, minZ + z, maxX + x, maxY + y, maxZ + z);
        }

        Box union(Box other) {
            return new Box(Math.min(minX, other.minX), Math.min(minY, other.minY), Math.min(minZ, other.minZ),
                    Math.max(maxX, other.maxX), Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
        }

        Box lerp(Box other, double delta) {
            return new Box(mix(minX, other.minX, delta), mix(minY, other.minY, delta), mix(minZ, other.minZ, delta),
                    mix(maxX, other.maxX, delta), mix(maxY, other.maxY, delta), mix(maxZ, other.maxZ, delta));
        }

        boolean intersects(Box other) {
            return minX <= other.maxX && maxX >= other.minX
                    && minY <= other.maxY && maxY >= other.minY
                    && minZ <= other.maxZ && maxZ >= other.minZ;
        }

        BoundingBox bukkit() {
            return new BoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
        }

        private static double mix(double first, double second, double delta) {
            return first + (second - first) * delta;
        }
    }

    /** Small runtime bridge to Paper's native hit routine, resolved lazily for each server classloader. */
    private static final class PaperHitInvoker {
        private PaperHitInvoker() { }

        static boolean invoke(Projectile bukkitProjectile, Player bukkitTarget) throws ReflectiveOperationException {
            Object projectileHandle = handle(bukkitProjectile);
            Object targetHandle = handle(bukkitTarget);
            ClassLoader loader = projectileHandle.getClass().getClassLoader();
            Class<?> entityClass = Class.forName("net.minecraft.world.entity.Entity", true, loader);
            Class<?> hitResultClass = Class.forName("net.minecraft.world.phys.HitResult", true, loader);
            Class<?> vec3Class = Class.forName("net.minecraft.world.phys.Vec3", true, loader);
            Class<?> entityHitClass = Class.forName("net.minecraft.world.phys.EntityHitResult", true, loader);

            Method canHit = findMethod(projectileHandle.getClass(), "canHitEntityPublic", entityClass);
            Method position = findMethod(projectileHandle.getClass(), "position");
            Method preHit = findCompatibleMethod(projectileHandle.getClass(), "preHitTargetOrDeflectSelf", hitResultClass);
            Field needsSync = findField(projectileHandle.getClass(), "needsSync");
            if (!Modifier.isPublic(needsSync.getModifiers()) && !needsSync.trySetAccessible()) {
                throw new IllegalAccessException("Paper projectile needsSync field is inaccessible");
            }
            if (!(Boolean) canHit.invoke(projectileHandle, targetHandle)) return false;

            Constructor<?> hitConstructor = entityHitClass.getConstructor(entityClass, vec3Class);
            Object hitResult = hitConstructor.newInstance(targetHandle, position.invoke(projectileHandle));
            preHit.invoke(projectileHandle, hitResult);
            needsSync.setBoolean(projectileHandle, true);
            return true;
        }

        private static Object handle(Object bukkitEntity) throws ReflectiveOperationException {
            Method method = findMethod(bukkitEntity.getClass(), "getHandle");
            return method.invoke(bukkitEntity);
        }

        private static Method findMethod(Class<?> type, String name, Class<?>... parameters) throws NoSuchMethodException {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                try {
                    Method method = current.getDeclaredMethod(name, parameters);
                    if (!method.trySetAccessible() && !Modifier.isPublic(method.getModifiers())) {
                        throw new NoSuchMethodException("Inaccessible method " + name);
                    }
                    return method;
                } catch (NoSuchMethodException ignored) {
                    // Check the next superclass.
                }
            }
            throw new NoSuchMethodException(type.getName() + "#" + name);
        }

        private static Method findCompatibleMethod(Class<?> type, String name, Class<?> parameter)
                throws NoSuchMethodException {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                for (Method method : current.getDeclaredMethods()) {
                    if (method.getName().equals(name) && method.getParameterCount() == 1
                            && method.getParameterTypes()[0].isAssignableFrom(parameter)) {
                        if (!method.trySetAccessible() && !Modifier.isPublic(method.getModifiers())) {
                            throw new NoSuchMethodException("Inaccessible method " + name);
                        }
                        return method;
                    }
                }
            }
            throw new NoSuchMethodException(type.getName() + "#" + name);
        }

        private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                try {
                    Field field = current.getDeclaredField(name);
                    if (field.getType() != boolean.class) throw new NoSuchFieldException(name + " is not boolean");
                    return field;
                } catch (NoSuchFieldException ignored) {
                    // Check the next superclass.
                }
            }
            throw new NoSuchFieldException(type.getName() + "#" + name);
        }
    }
}
