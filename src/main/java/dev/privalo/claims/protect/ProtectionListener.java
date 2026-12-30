package dev.privalo.claims.protect;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimFlag;
import dev.privalo.claims.claim.ClaimRole;
import dev.privalo.claims.util.Fx;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.entity.Wither;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerTakeLecternBookEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.bukkit.projectiles.ProjectileSource;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Every protection rule of a claim: building, containers, doors, redstone, entities, explosions, fire,
 * liquids from outside, pistons crossing borders, crop trampling, ender pearls / chorus fruit, mob spawning
 * and griefing. Members (MEMBER and up) can do everything; visitors depend on the claim flags.
 */
public final class ProtectionListener implements Listener {

    /** What a player is trying to do. */
    public enum Act {
        BUILD, CONTAINER, DOOR, REDSTONE, INTERACT, ENTITY, TRAMPLE
    }

    private static final Set<Material> FREE_STATIONS = EnumSet.of(Material.CRAFTING_TABLE, Material.ENCHANTING_TABLE,
            Material.ENDER_CHEST, Material.STONECUTTER, Material.LOOM, Material.GRINDSTONE, Material.SMITHING_TABLE,
            Material.CARTOGRAPHY_TABLE);
    private static final Set<Material> REDSTONE = EnumSet.of(Material.LEVER, Material.REPEATER, Material.COMPARATOR,
            Material.DAYLIGHT_DETECTOR, Material.NOTE_BLOCK, Material.BELL, Material.TRIPWIRE);
    private static final Set<Material> INTERACT = EnumSet.of(Material.CAKE, Material.FLOWER_POT, Material.JUKEBOX,
            Material.COMPOSTER, Material.RESPAWN_ANCHOR, Material.BEEHIVE, Material.BEE_NEST, Material.DRAGON_EGG,
            Material.SWEET_BERRY_BUSH, Material.CAVE_VINES, Material.CAVE_VINES_PLANT, Material.LODESTONE,
            Material.SCULK_SHRIEKER, Material.CHISELED_BOOKSHELF);
    private static final Set<CreatureSpawnEvent.SpawnReason> NATURAL_SPAWNS = EnumSet.of(CreatureSpawnEvent.SpawnReason.NATURAL,
            CreatureSpawnEvent.SpawnReason.PATROL, CreatureSpawnEvent.SpawnReason.REINFORCEMENTS,
            CreatureSpawnEvent.SpawnReason.VILLAGE_INVASION, CreatureSpawnEvent.SpawnReason.RAID,
            CreatureSpawnEvent.SpawnReason.JOCKEY, CreatureSpawnEvent.SpawnReason.MOUNT);

    private final RadiantClaims plugin;
    private final Map<UUID, Long> lastDeny = new HashMap<>();

    public ProtectionListener(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    // ── core decision ──

    private boolean flag(Claim claim, ClaimFlag flag) {
        return plugin.flags().value(claim, flag);
    }

    /** True when the player may do {@code act} at the location (no claim, member, bypass or flag allows it). */
    public boolean allowed(Player player, Location location, Act act) {
        Claim claim = plugin.claims().at(location);
        if (claim == null) {
            return true;
        }
        ClaimRole role = plugin.claims().role(player, claim);
        if (role.atLeast(ClaimRole.MEMBER)) {
            return true;
        }
        return switch (act) {
            case CONTAINER -> flag(claim, ClaimFlag.CONTAINER_ACCESS);
            case DOOR -> flag(claim, ClaimFlag.DOOR_USE);
            case REDSTONE -> flag(claim, ClaimFlag.REDSTONE_USE);
            case TRAMPLE -> flag(claim, ClaimFlag.CROP_TRAMPLE);
            case BUILD, INTERACT, ENTITY -> false;
        };
    }

    /** Checks and, when denied, sends the (throttled) action bar; returns true when the event must be cancelled. */
    private boolean deny(Player player, Location location, Act act) {
        if (allowed(player, location, act)) {
            return false;
        }
        long now = System.currentTimeMillis();
        Long last = lastDeny.get(player.getUniqueId());
        if (last == null || now - last > 1500) {
            lastDeny.put(player.getUniqueId(), now);
            Claim claim = plugin.claims().at(location);
            plugin.msg().sendBar(player, "denied-" + act.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'),
                    "owner", claim == null ? "?" : claim.ownerName(), "name", claim == null ? "?" : claim.name());
            Fx.sound(player, plugin.getConfig().getString("sounds.denied", ""));
        }
        return true;
    }

    private static Player playerOf(Entity entity) {
        if (entity instanceof Player player) {
            return player;
        }
        if (entity instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Player player) {
                return player;
            }
        }
        if (entity instanceof AreaEffectCloud cloud && cloud.getSource() instanceof Player player) {
            return player;
        }
        if (entity instanceof org.bukkit.entity.TNTPrimed tnt && tnt.getSource() instanceof Player player) {
            return player;
        }
        return null;
    }

    /** Entities claims protect from visitors and explosions (not monsters, not players). */
    private static boolean protectedEntity(Entity entity) {
        return !(entity instanceof Player) && !(entity instanceof Enemy) && !(entity instanceof EnderDragon)
                && (entity instanceof org.bukkit.entity.LivingEntity || entity instanceof org.bukkit.entity.Hanging
                || entity instanceof org.bukkit.entity.Vehicle);
    }

    private boolean isProtector(Block block) {
        return plugin.claims().protectorAt(block) != null;
    }

    // ── blocks ──

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (deny(event.getPlayer(), event.getBlock().getLocation(), Act.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (deny(event.getPlayer(), event.getBlock().getLocation(), Act.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (deny(event.getPlayer(), event.getBlock().getLocation(), Act.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (deny(event.getPlayer(), event.getBlockClicked().getLocation(), Act.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent event) {
        if (event.getPlayer() != null && deny(event.getPlayer(), event.getBlock().getLocation(), Act.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onLectern(PlayerTakeLecternBookEvent event) {
        if (deny(event.getPlayer(), event.getLectern().getLocation(), Act.CONTAINER)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        Player player = event.getPlayer();
        if (event.getAction() == Action.PHYSICAL) {
            Material type = block.getType();
            Act act = type == Material.FARMLAND || type == Material.TURTLE_EGG ? Act.TRAMPLE
                    : Tag.PRESSURE_PLATES.isTagged(type) || type == Material.TRIPWIRE ? Act.REDSTONE : null;
            if (act != null && !allowed(player, block.getLocation(), act)) {
                event.setCancelled(true);
            }
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Act act = classify(block, event.getItem(), player.isSneaking());
        if (act != null && deny(player, block.getLocation(), act)) {
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            event.setCancelled(true);
        }
    }

    /** What right-clicking this block (with this item) means; null when harmless. */
    private static Act classify(Block block, ItemStack item, boolean sneaking) {
        Material type = block.getType();
        if (FREE_STATIONS.contains(type)) {
            return null;
        }
        if (!sneaking || item == null || item.getType().isAir()) {
            if (Tag.DOORS.isTagged(type) || Tag.TRAPDOORS.isTagged(type) || Tag.FENCE_GATES.isTagged(type)) {
                return Act.DOOR;
            }
            if (Tag.BUTTONS.isTagged(type) || REDSTONE.contains(type)) {
                return Act.REDSTONE;
            }
            BlockState state = block.getState(false);
            if (state instanceof InventoryHolder) {
                return Act.CONTAINER;
            }
            if (INTERACT.contains(type) || Tag.BEDS.isTagged(type) || Tag.ANVIL.isTagged(type) || Tag.ALL_SIGNS.isTagged(type)
                    || Tag.CANDLE_CAKES.isTagged(type) || Tag.CANDLES.isTagged(type) || Tag.CAULDRONS.isTagged(type)
                    || Tag.CAMPFIRES.isTagged(type) || Tag.FLOWER_POTS.isTagged(type)) {
                return Act.INTERACT;
            }
        }
        if (item != null && !item.getType().isAir()) {
            String name = item.getType().name();
            if (name.endsWith("_HOE") || name.endsWith("_AXE") || name.endsWith("_SHOVEL") || name.endsWith("_SPAWN_EGG")
                    || name.endsWith("_DYE") || name.endsWith("INK_SAC") || item.getType() == Material.HONEYCOMB
                    || item.getType() == Material.BONE_MEAL || item.getType() == Material.BRUSH
                    || item.getType() == Material.FLINT_AND_STEEL || item.getType() == Material.FIRE_CHARGE
                    || item.getType() == Material.ARMOR_STAND || item.getType() == Material.END_CRYSTAL
                    || item.getType() == Material.SHEARS || item.getType() == Material.GLASS_BOTTLE) {
                return Act.BUILD;
            }
        }
        return null;
    }

    // ── fire ──

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        Block block = event.getBlock();
        if (event.getPlayer() != null) {
            if (deny(event.getPlayer(), block.getLocation(), Act.BUILD)) {
                event.setCancelled(true);
            }
            return;
        }
        if (event.getCause() == BlockIgniteEvent.IgniteCause.SPREAD || event.getCause() == BlockIgniteEvent.IgniteCause.LAVA
                || event.getCause() == BlockIgniteEvent.IgniteCause.LIGHTNING) {
            Claim claim = plugin.claims().at(block.getLocation());
            if (claim != null && !flag(claim, ClaimFlag.FIRE_SPREAD)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent event) {
        if (event.getSource().getType() != Material.FIRE && event.getSource().getType() != Material.SOUL_FIRE) {
            return;
        }
        Claim claim = plugin.claims().at(event.getBlock().getLocation());
        if (claim != null && !flag(claim, ClaimFlag.FIRE_SPREAD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        Claim claim = plugin.claims().at(event.getBlock().getLocation());
        if ((claim != null && !flag(claim, ClaimFlag.FIRE_SPREAD)) || isProtector(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    // ── explosions ──

    private void filterExplosion(List<Block> blocks) {
        blocks.removeIf(block -> {
            if (isProtector(block)) {
                return true;
            }
            Claim claim = plugin.claims().at(block.getLocation());
            return claim != null && !flag(claim, ClaimFlag.EXPLOSIONS);
        });
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        filterExplosion(event.blockList());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        filterExplosion(event.blockList());
    }

    // ── entities ──

    private boolean pvpDenied(Player attacker, Player target) {
        if (attacker.equals(target)) {
            return false;
        }
        Claim at = plugin.claims().at(target.getLocation());
        Claim from = plugin.claims().at(attacker.getLocation());
        return (at != null && !flag(at, ClaimFlag.PVP)) || (from != null && !flag(from, ClaimFlag.PVP));
    }

    private static boolean harmful(Collection<PotionEffect> effects) {
        for (PotionEffect effect : effects) {
            if (effect.getType().getCategory() == PotionEffectTypeCategory.HARMFUL) {
                return true;
            }
        }
        return false;
    }

    /** Poison, slowness... are not damage events: harmful splash potions are filtered here. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent event) {
        if (!(event.getPotion().getShooter() instanceof Player attacker) || !harmful(event.getPotion().getEffects())) {
            return;
        }
        for (org.bukkit.entity.LivingEntity entity : new ArrayList<>(event.getAffectedEntities())) {
            if (entity instanceof Player target && pvpDenied(attacker, target)) {
                event.setIntensity(target, 0);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCloud(AreaEffectCloudApplyEvent event) {
        AreaEffectCloud cloud = event.getEntity();
        if (!(cloud.getSource() instanceof Player attacker)) {
            return;
        }
        List<PotionEffect> effects = new ArrayList<>(cloud.getCustomEffects());
        if (cloud.getBasePotionType() != null) {
            effects.addAll(cloud.getBasePotionType().getPotionEffects());
        }
        if (harmful(effects)) {
            event.getAffectedEntities().removeIf(entity -> entity instanceof Player target && pvpDenied(attacker, target));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Entity victim = event.getEntity();
        Player attacker = playerOf(event.getDamager());
        if (victim instanceof Player target) {
            if (attacker == null && event.getDamageSource().getCausingEntity() instanceof Player causing) {
                attacker = causing; // end crystals and other explosions a player set off
            }
            if (attacker != null && pvpDenied(attacker, target)) {
                event.setCancelled(true);
                plugin.msg().sendBar(attacker, "pvp-denied");
            }
            return;
        }
        if (!protectedEntity(victim)) {
            return;
        }
        if (attacker != null) {
            if (deny(attacker, victim.getLocation(), Act.ENTITY)) {
                event.setCancelled(true);
            }
            return;
        }
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            Claim claim = plugin.claims().at(victim.getLocation());
            if (claim != null && !flag(claim, ClaimFlag.EXPLOSIONS)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockDamageEntity(EntityDamageEvent event) {
        if (event instanceof EntityDamageByEntityEvent || !protectedEntity(event.getEntity())) {
            return;
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            Claim claim = plugin.claims().at(event.getEntity().getLocation());
            if (claim != null && !flag(claim, ClaimFlag.EXPLOSIONS)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent event) {
        if (event instanceof HangingBreakByEntityEvent byEntity) {
            Player remover = playerOf(byEntity.getRemover());
            if (remover != null) {
                if (deny(remover, event.getEntity().getLocation(), Act.ENTITY)) {
                    event.setCancelled(true);
                }
                return;
            }
        }
        if (event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION) {
            Claim claim = plugin.claims().at(event.getEntity().getLocation());
            if (claim != null && !flag(claim, ClaimFlag.EXPLOSIONS)) {
                event.setCancelled(true);
            }
        } else if (event.getCause() == HangingBreakEvent.RemoveCause.ENTITY && plugin.claims().at(event.getEntity().getLocation()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (event.getPlayer() != null && deny(event.getPlayer(), event.getEntity().getLocation(), Act.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (event.getPlayer() != null && deny(event.getPlayer(), event.getEntity().getLocation(), Act.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Entity entity = event.getRightClicked();
        if (entity instanceof Villager || entity instanceof WanderingTrader || !protectedEntity(entity)) {
            return;
        }
        if (deny(event.getPlayer(), entity.getLocation(), Act.ENTITY)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (deny(event.getPlayer(), event.getRightClicked().getLocation(), Act.ENTITY)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        Player attacker = playerOf(event.getAttacker());
        if (attacker != null && deny(attacker, event.getVehicle().getLocation(), Act.ENTITY)) {
            event.setCancelled(true);
        }
    }

    // ── mobs ──

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (!(event.getEntity() instanceof Enemy) || !NATURAL_SPAWNS.contains(event.getSpawnReason())) {
            return;
        }
        Claim claim = plugin.claims().at(event.getLocation());
        if (claim != null && !flag(claim, ClaimFlag.MOB_SPAWNING)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent event) {
        Entity entity = event.getEntity();
        Block block = event.getBlock();
        if (entity instanceof Player || entity instanceof FallingBlock) {
            return;
        }
        if (isProtector(block)) {
            event.setCancelled(true);
            return;
        }
        Claim claim = plugin.claims().at(block.getLocation());
        if (claim == null) {
            return;
        }
        if (block.getType() == Material.FARMLAND) {
            if (!flag(claim, ClaimFlag.CROP_TRAMPLE)) {
                event.setCancelled(true);
            }
            return;
        }
        if ((entity instanceof Enemy || entity instanceof Wither || entity instanceof EnderDragon || entity instanceof Ravager)
                && !flag(claim, ClaimFlag.MOB_GRIEFING)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityTrample(EntityInteractEvent event) {
        if (event.getBlock().getType() != Material.FARMLAND && event.getBlock().getType() != Material.TURTLE_EGG) {
            return;
        }
        Claim claim = plugin.claims().at(event.getBlock().getLocation());
        if (claim != null && !flag(claim, ClaimFlag.CROP_TRAMPLE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onLeaves(LeavesDecayEvent event) {
        Claim claim = plugin.claims().at(event.getBlock().getLocation());
        if (claim != null && !flag(claim, ClaimFlag.LEAF_DECAY)) {
            event.setCancelled(true);
        }
    }

    // ── liquids, pistons, dispensers, growth ──

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        Block from = event.getBlock();
        Block to = event.getToBlock();
        Claim target = plugin.claims().at(to.getLocation());
        if (target == null || target == plugin.claims().at(from.getLocation())) {
            return;
        }
        Material liquid = from.getType();
        ClaimFlag flag = liquid == Material.LAVA ? ClaimFlag.LAVA_FLOW : liquid == Material.WATER ? ClaimFlag.WATER_FLOW : null;
        if (flag != null && !flag(target, flag)) {
            event.setCancelled(true);
        }
    }

    /** Hoppers (blocks or minecarts) outside a claim cannot empty its containers through the border. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHopper(InventoryMoveItemEvent event) {
        Claim source = plugin.claims().at(event.getSource().getLocation());
        if (source == null) {
            return;
        }
        Claim target = plugin.claims().at(event.getDestination().getLocation());
        if (target == source || (target != null && target.owner().equals(source.owner()))
                || flag(source, ClaimFlag.CONTAINER_ACCESS)) {
            return;
        }
        event.setCancelled(true);
    }

    private boolean crosses(Block piston, List<Block> blocks, BlockFace direction) {
        Claim home = plugin.claims().at(piston.getLocation());
        for (Block block : blocks) {
            if (isProtector(block)) {
                return true;
            }
            Claim source = plugin.claims().at(block.getLocation());
            Claim target = plugin.claims().at(block.getRelative(direction).getLocation());
            if ((source != null && source != home) || (target != null && target != home)) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        Block head = event.getBlock().getRelative(event.getDirection());
        Claim home = plugin.claims().at(event.getBlock().getLocation());
        Claim headClaim = plugin.claims().at(head.getLocation());
        if ((headClaim != null && headClaim != home) || crosses(event.getBlock(), event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (crosses(event.getBlock(), event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        Block block = event.getBlock();
        if (!(block.getBlockData() instanceof Directional directional)) {
            return;
        }
        Claim target = plugin.claims().at(block.getRelative(directional.getFacing()).getLocation());
        if (target != null && target != plugin.claims().at(block.getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGrow(StructureGrowEvent event) {
        Claim origin = plugin.claims().at(event.getLocation());
        Player player = event.getPlayer();
        event.getBlocks().removeIf(state -> {
            Claim claim = plugin.claims().at(state.getLocation());
            if (claim == null || claim == origin) {
                return false;
            }
            return player == null || !allowed(player, state.getLocation(), Act.BUILD);
        });
    }

    // ── ender pearls / chorus fruit ──

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        PlayerTeleportEvent.TeleportCause cause = event.getCause();
        // CHORUS_FRUIT up to 1.21.4, CONSUMABLE_EFFECT from 1.21.5: compared by name to support both
        if (cause != PlayerTeleportEvent.TeleportCause.ENDER_PEARL && !cause.name().equals("CHORUS_FRUIT")
                && !cause.name().equals("CONSUMABLE_EFFECT")) {
            return;
        }
        Claim claim = plugin.claims().at(event.getTo());
        if (claim == null || flag(claim, ClaimFlag.ENDER_PEARL)) {
            return;
        }
        Player player = event.getPlayer();
        if (!plugin.claims().role(player, claim).atLeast(ClaimRole.MEMBER)) {
            event.setCancelled(true);
            plugin.msg().sendBar(player, "pearl-denied", "name", claim.name());
            Fx.sound(player, plugin.getConfig().getString("sounds.denied", ""));
        }
    }
}
