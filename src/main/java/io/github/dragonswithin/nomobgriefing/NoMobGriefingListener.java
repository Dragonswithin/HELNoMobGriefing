package io.github.dragonswithin.nomobgriefing;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.BreezeWindCharge;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Rabbit;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.Silverfish;
import org.bukkit.entity.SmallFireball;
import org.bukkit.entity.Snowman;
import org.bukkit.entity.SulfurCube;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WindCharge;
import org.bukkit.entity.Wither;
import org.bukkit.entity.WitherSkull;
import org.bukkit.entity.Zombie;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.entity.EntityBreakDoorEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;

/**
 * Stops the griefing that a world blocks. Each handler asks {@link GriefingConfig} whether its
 * {@link ProtectionKey} is allowed in the world of the event. Where it is not, the handler cancels the event,
 * clears the block list of an explosion so that the explosion itself stays, or removes a potion effect before the
 * death of a mob can spread it. Events that another plugin already cancelled are skipped.
 *
 * <p>{@link RuleCoverage} says in words what each rule stops and leaves, for server owners. A change to whom or
 * what a handler affects needs the same change there. Runs on the server thread and keeps no state; a world that
 * loads gets its settings through {@link GriefingConfig#addDefaultsForWorld(World)}.
 */
final class NoMobGriefingListener implements Listener {
    private final GriefingConfig config;

    NoMobGriefingListener(GriefingConfig config) {
        this.config = config;
    }

    @EventHandler(ignoreCancelled = true)
    public void onCreeperExplode(EntityExplodeEvent event) {
        if (event.getEntity() instanceof Creeper && denied(event.getLocation().getWorld(), ProtectionKey.CREEPER)) {
            event.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityDestroyEntity(EntityDamageByEntityEvent event) {
        Entity target = event.getEntity();
        if (target instanceof LivingEntity && !(target instanceof ArmorStand)) {
            return;
        }

        ProtectionKey key = damageSourceKey(event.getDamager());
        if (key != null && denied(target.getWorld(), key)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        Entity remover = event.getRemover();
        if (remover == null) {
            return;
        }

        ProtectionKey key = damageSourceKey(remover);
        if (key != null && denied(event.getEntity().getWorld(), key)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onZombieDoorBreak(EntityBreakDoorEvent event) {
        if (denied(event.getEntity().getWorld(), ProtectionKey.DOOR)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTurtleEggDestroy(EntityInteractEvent event) {
        if (event.getEntity() instanceof Zombie
                && event.getBlock().getType() == Material.TURTLE_EGG
                && denied(event.getEntity().getWorld(), ProtectionKey.TURTLE_EGG)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEndermanPickup(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof Enderman && denied(event.getEntity().getWorld(), ProtectionKey.ENDERMAN)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSheepEat(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof Sheep && denied(event.getEntity().getWorld(), ProtectionKey.SHEEP)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onRabbitEat(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof Rabbit && denied(event.getEntity().getWorld(), ProtectionKey.RABBIT)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onRavagerDestroy(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof Ravager && denied(event.getEntity().getWorld(), ProtectionKey.RAVAGER)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSnowGolemStep(EntityBlockFormEvent event) {
        if (event.getEntity() instanceof Snowman && denied(event.getEntity().getWorld(), ProtectionKey.SNOW_GOLEM)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onGhastBallExplode(EntityExplodeEvent event) {
        if (event.getEntity() instanceof LargeFireball && denied(event.getLocation().getWorld(), ProtectionKey.GHAST)) {
            event.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onWitherSkullExplode(EntityExplodeEvent event) {
        if ((event.getEntity() instanceof WitherSkull || event.getEntity() instanceof Wither)
                && denied(event.getLocation().getWorld(), ProtectionKey.WITHER)) {
            event.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onWitherDestroy(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof Wither && denied(event.getEntity().getWorld(), ProtectionKey.WITHER)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onWeavingCobwebChange(EntityChangeBlockEvent event) {
        if (event.getTo() == Material.COBWEB
                && event.getEntity() instanceof LivingEntity livingEntity
                && !(livingEntity instanceof Player)
                && livingEntity.hasPotionEffect(PotionEffectType.WEAVING)
                && denied(livingEntity.getWorld(), ProtectionKey.WEAVING)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEnderdragonBlockDestroy(EntityExplodeEvent event) {
        if (event.getEntity() instanceof EnderDragon && denied(event.getLocation().getWorld(), ProtectionKey.ENDER_DRAGON)) {
            event.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTntExplode(EntityExplodeEvent event) {
        if (event.getEntity() instanceof TNTPrimed && denied(event.getLocation().getWorld(), ProtectionKey.TNT)) {
            event.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTntMinecartExplode(EntityExplodeEvent event) {
        if (event.getEntity() instanceof ExplosiveMinecart && denied(event.getLocation().getWorld(), ProtectionKey.TNT_MINECART)) {
            event.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreezeWindChargeExplode(EntityExplodeEvent event) {
        if (event.getEntity() instanceof BreezeWindCharge && denied(event.getLocation().getWorld(), ProtectionKey.BREEZE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onWindChargedExplode(EntityExplodeEvent event) {
        if (event.getEntity() instanceof WindCharge
                && !(event.getEntity() instanceof BreezeWindCharge)
                && !isPlayerProjectile(event.getEntity())
                && denied(event.getLocation().getWorld(), ProtectionKey.WIND_CHARGED)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSulfurCubeExplode(EntityExplodeEvent event) {
        if (event.getEntity() instanceof SulfurCube && denied(event.getLocation().getWorld(), ProtectionKey.SULFUR_CUBE)) {
            event.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFarmlandTrample(EntityChangeBlockEvent event) {
        Block block = event.getBlock();
        if (block.getType() == Material.FARMLAND && denied(block.getWorld(), ProtectionKey.TRAMPLING)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSilverfishBlockEnter(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof Silverfish && denied(event.getEntity().getWorld(), ProtectionKey.SILVERFISH)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlazeFireballLightBlock(BlockIgniteEvent event) {
        if ((event.getIgnitingEntity() instanceof Blaze || isProjectileFrom(event.getIgnitingEntity(), Blaze.class))
                && denied(event.getBlock().getWorld(), ProtectionKey.BLAZE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiglinBarter(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Piglin
                && event.getItem().getItemStack().getType() == Material.GOLD_INGOT
                && denied(event.getEntity().getWorld(), ProtectionKey.PIGLIN)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSulfurCubeItemPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof SulfurCube && denied(event.getEntity().getWorld(), ProtectionKey.SULFUR_CUBE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobItemPickup(EntityPickupItemEvent event) {
        Entity entity = event.getEntity();
        Material itemType = event.getItem().getItemStack().getType();
        if (entity instanceof LivingEntity
                && !(entity instanceof Player)
                && !(entity instanceof Villager)
                && !(entity instanceof ArmorStand)
                && !usesDedicatedPickupRule(entity, itemType)
                && denied(entity.getWorld(), ProtectionKey.ITEM_PICKUP)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPotionDeathEffects(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity instanceof Player) {
            return;
        }

        if (entity.hasPotionEffect(PotionEffectType.WEAVING) && denied(entity.getWorld(), ProtectionKey.WEAVING)) {
            entity.removePotionEffect(PotionEffectType.WEAVING);
        }

        if (entity.hasPotionEffect(PotionEffectType.WIND_CHARGED) && denied(entity.getWorld(), ProtectionKey.WIND_CHARGED)) {
            entity.removePotionEffect(PotionEffectType.WIND_CHARGED);
        }
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        config.addDefaultsForWorld(event.getWorld());
    }

    private ProtectionKey damageSourceKey(Entity damager) {
        if (damager instanceof Creeper) {
            return ProtectionKey.CREEPER;
        }
        if (damager instanceof TNTPrimed) {
            return ProtectionKey.TNT;
        }
        if (damager instanceof ExplosiveMinecart) {
            return ProtectionKey.TNT_MINECART;
        }
        if (damager instanceof LargeFireball) {
            return ProtectionKey.GHAST;
        }
        if (damager instanceof Wither || damager instanceof WitherSkull) {
            return ProtectionKey.WITHER;
        }
        if (damager instanceof SulfurCube) {
            return ProtectionKey.SULFUR_CUBE;
        }
        return null;
    }

    private boolean denied(World world, ProtectionKey key) {
        return world != null && !config.isAllowed(world, key);
    }

    private boolean isProjectileFrom(Entity entity, Class<? extends Entity> shooterClass) {
        if (!(entity instanceof SmallFireball)) {
            return false;
        }

        ProjectileSource shooter = ((SmallFireball) entity).getShooter();
        return shooterClass.isInstance(shooter);
    }

    private boolean isPlayerProjectile(Entity entity) {
        if (!(entity instanceof WindCharge windCharge)) {
            return false;
        }

        return windCharge.getShooter() instanceof Player;
    }

    static boolean usesDedicatedPickupRule(Entity entity, Material itemType) {
        return entity instanceof SulfurCube
                || (entity instanceof Piglin && itemType == Material.GOLD_INGOT);
    }

}
