package io.github.rakjsu.binnacle.land;

import io.github.rakjsu.binnacle.core.land.Land;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;

/** Stops what strangers, hostile creatures and things that move on their own would do on someone's land. */
public final class Guard {
    private Guard() {}

    static void listen(IEventBus bus) {
        bus.addListener(EventPriority.HIGH, Guard::breaks);
        bus.addListener(EventPriority.HIGH, Guard::places);
        bus.addListener(EventPriority.HIGH, Guard::tramples);
        bus.addListener(EventPriority.HIGH, Guard::clicks);
        bus.addListener(EventPriority.HIGH, Guard::hits);
        bus.addListener(EventPriority.HIGH, Guard::touches);
        bus.addListener(EventPriority.HIGH, Guard::touchesPart);
        bus.addListener(EventPriority.HIGH, Guard::attacks);
        bus.addListener(EventPriority.HIGH, Guard::hurts);
        bus.addListener(EventPriority.HIGH, Guard::shoots);
        bus.addListener(EventPriority.HIGH, Guard::explodes);
        bus.addListener(EventPriority.HIGH, Guard::pushes);
        bus.addListener(EventPriority.HIGH, Guard::grief);
        bus.addListener(EventPriority.HIGH, Guard::destroys);
        bus.addListener(EventPriority.LOW, Guard::ignites);
        bus.addListener(Guard::leaves);
        bus.addListener(EventPriority.HIGH, Guard::boards);
    }

    /** The block, or its other half: a double chest on the border belongs to whoever has either half. */
    private static boolean denies(Level level, BlockPos pos, Player who) {
        if (LandServer.denies(level, pos, who)) return true;
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE && LandServer.denies(level, pos.relative(ChestBlock.getConnectedDirection(state)), who);
    }

    private static boolean off() { return LandServer.get() == null; }

    /** Doors and buttons the owner left open to everyone. */
    private static boolean open(Level level, BlockPos pos) {
        Land.Plot p = LandServer.at(level, pos);
        if (p == null || !p.owner().open()) return false;
        var b = level.getBlockState(pos).getBlock();
        return b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock || b instanceof ButtonBlock || b instanceof LeverBlock || b instanceof BasePressurePlateBlock || b instanceof TripWireBlock;
    }

    /**
     * The check the game itself makes before almost anything a player does to a block, the same one that protects the spawn point.
     * Buckets, flint and steel, bone meal and many items from other mods go through here.
     */
    public static boolean mayInteract(Level level, BlockPos pos, Player who) {
        if (off() || !denies(level, pos, who)) return true;
        // with either rule off, each event decides, since it knows whether this is breaking or opening
        if (!LandRules.BLOCKS.get() || !LandRules.OPENING.get() || open(level, pos)) return true;
        tell(who, level, pos);
        return false;
    }

    private static final Map<Player, Long> TOLD = new WeakHashMap<>();

    /** "Land of Ana", above the hotbar, at most once a second. In English for players without the mod. */
    private static void tell(Player who, Level level, BlockPos pos) {
        if (!(who instanceof ServerPlayer p) || p.connection == null) return;
        long now = level.getGameTime();
        if (now - TOLD.getOrDefault(who, -100L) < 20) return;
        TOLD.put(who, now);
        Land.Plot plot = LandServer.at(level, pos);
        if (plot != null) p.displayClientMessage(Component.translatableWithFallback("binnacle.land.of", "Land of %s", plot.owner().name()), true);
    }

    private static void breaks(BlockEvent.BreakEvent e) {
        if (off() || !LandRules.BLOCKS.get() || !(e.getLevel() instanceof Level level) || !LandServer.denies(level, e.getPos(), e.getPlayer())) return;
        tell(e.getPlayer(), level, e.getPos());
        e.setCanceled(true);
    }

    private static void places(BlockEvent.EntityPlaceEvent e) {
        if (off() || !(e.getLevel() instanceof Level level) || !changes(level, e.getEntity())) return;
        List<BlockPos> all = e instanceof BlockEvent.EntityMultiPlaceEvent many ? many.getReplacedBlockSnapshots().stream().map(s -> s.getPos()).toList() : List.of(e.getPos());
        BlockState put = e.getPlacedBlock();
        // a chest against the neighbor's would become one with it, and open both
        if (put.getBlock() instanceof ChestBlock && put.getValue(ChestBlock.TYPE) != ChestType.SINGLE) all = List.of(e.getPos(), e.getPos().relative(ChestBlock.getConnectedDirection(put)));
        if (e.getEntity() instanceof Player p && LandRules.OPENING.get()) for (BlockPos pos : all) {
            BlockPos touched = taps(level, pos, level.getBlockState(pos), p);
            if (touched == null) continue;
            tell(p, level, touched);
            e.setCanceled(true);
            return;
        }
        for (BlockPos pos : all) if (LandServer.denies(level, pos, e.getEntity() instanceof Player p ? p : null)) {
            if (e.getEntity() instanceof Player p) tell(p, level, pos);
            e.setCanceled(true);
            return;
        }
    }

    /**
     * A cable, pipe or machine set down just outside, against one on someone's land: the two would join, and everything in there could be drained
     * without a single block being touched. Nobody is behind it later, so this is the moment to stop it. @return the block it would join, or null
     */
    private static BlockPos taps(Level level, BlockPos pos, BlockState put, Player who) {
        int x = pos.getX() & 15, z = pos.getZ() & 15;
        if (x > 0 && x < 15 && z > 0 && z < 15 || !works(put)) return null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = pos.relative(side);
            if (LandServer.denies(level, next, who) && works(level.getBlockState(next))) return next;
        }
        return null;
    }

    /** Holds or carries something: any block with an inner state, and blocks from other mods, whose cables often have none. */
    private static boolean works(BlockState state) { return !state.isAir() && (state.hasBlockEntity() || !BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft")); }

    /** Is this being subject to block protection? Players and hostile creatures are; harvesting villagers and snow golems are not. */
    private static boolean changes(Level level, Entity who) { return who instanceof Player ? LandRules.BLOCKS.get() : who instanceof Enemy && LandRules.MOBS.get(); }

    private static void tramples(BlockEvent.FarmlandTrampleEvent e) {
        if (e.getLevel() instanceof Level level && !mayStep(level, e.getPos(), e.getEntity())) e.setCanceled(true);
    }

    /** Stepping on crops and eggs. On a mount, the rider is the one stepping. */
    public static boolean mayStep(Level level, BlockPos pos, Entity who) {
        Entity mind = who.getControllingPassenger() instanceof Player rider ? rider : who;
        return off() || !changes(level, mind) || !LandServer.denies(level, pos, mind instanceof Player p ? p : null);
    }

    /** The bucket, and what is placed without clicking a block: what counts is where it lands. */
    public static boolean mayPour(Level level, BlockPos pos, Player who) {
        if (off() || !LandRules.BLOCKS.get() || !LandServer.denies(level, pos, who)) return true;
        tell(who, level, pos);
        return false;
    }

    private static void clicks(PlayerInteractEvent.RightClickBlock e) {
        if (off() || !denies(e.getLevel(), e.getPos(), e.getEntity())) return;
        boolean open = open(e.getLevel(), e.getPos());
        if (LandRules.OPENING.get() && !open) e.setUseBlock(TriState.FALSE);
        if (LandRules.BLOCKS.get()) e.setUseItem(TriState.FALSE);
        if (!open) tell(e.getEntity(), e.getLevel(), e.getPos());
    }

    private static void hits(PlayerInteractEvent.LeftClickBlock e) {
        if (!off() && LandRules.BLOCKS.get() && LandServer.denies(e.getLevel(), e.getPos(), e.getEntity())) {
            tell(e.getEntity(), e.getLevel(), e.getPos());
            e.setCanceled(true);
        }
    }

    /** Animal, villager, item frame, armor stand, vehicle. Players and hostile creatures are never protected, nor is the visitor's own pet. */
    private static boolean guarded(Entity e, Player who) {
        if (e instanceof Player || e instanceof Enemy || who != null && e instanceof OwnableEntity own && who.getUUID().equals(own.getOwnerUUID())) return false;
        return LandServer.denies(e.level(), e.blockPosition(), who);
    }

    private static void touches(PlayerInteractEvent.EntityInteract e) {
        if (off() || !LandRules.CREATURES.get() || !uses(e.getTarget(), e.getEntity())) return;
        tell(e.getEntity(), e.getLevel(), e.getTarget().blockPosition());
        e.setCancellationResult(InteractionResult.FAIL);
        e.setCanceled(true);
    }

    private static void touchesPart(PlayerInteractEvent.EntityInteractSpecific e) {
        if (off() || !LandRules.CREATURES.get() || !uses(e.getTarget(), e.getEntity())) return;
        e.setCancellationResult(InteractionResult.FAIL);
        e.setCanceled(true);
    }

    /** Getting into a boat or minecart is free, or anyone arriving by boat would be stuck; ones that hold items are not. */
    private static boolean uses(Entity e, Player who) { return guarded(e, who) && !(e instanceof VehicleEntity && !(e instanceof ContainerEntity)); }

    private static void attacks(AttackEntityEvent e) {
        if (off() || !LandRules.CREATURES.get() || !guarded(e.getTarget(), e.getEntity())) return;
        tell(e.getEntity(), e.getEntity().level(), e.getTarget().blockPosition());
        e.setCanceled(true);
    }

    /** A stranger's arrows, potions and fire. */
    private static void hurts(LivingIncomingDamageEvent e) {
        if (!off() && LandRules.CREATURES.get() && e.getSource().getEntity() instanceof Player p && guarded(e.getEntity(), p)) e.setCanceled(true);
    }

    private static final String FROM = "binnacle_from", BY = "binnacle_by";

    /** Projectiles and TNT remember the chunk they came from: it answers for them when no player is behind them. */
    private static void leaves(EntityJoinLevelEvent e) {
        if (off() || e.getLevel().isClientSide || e.loadedFromDisk() || !(e.getEntity() instanceof Projectile || e.getEntity() instanceof PrimedTnt || e.getEntity() instanceof AbstractMinecart) || e.getEntity().getPersistentData().contains(FROM)) return;
        e.getEntity().getPersistentData().putLong(FROM, e.getEntity().blockPosition().asLong());
    }

    /** Can the place this came from reach this other one? */
    private static boolean arrives(Entity e, BlockPos to) {
        BlockPos from = e.getPersistentData().contains(FROM) ? BlockPos.of(e.getPersistentData().getLong(FROM)) : e.blockPosition();
        return Land.flows(LandServer.at(e.level(), from), LandServer.at(e.level(), to));
    }

    public static void sign(Entity cart, Player who) { cart.getPersistentData().putUUID(BY, who.getUUID()); }

    /** May this minecart take what is here? Whoever put it down answers for it; if nobody did, the place it came from. A cart older than this rule is left alone. */
    public static boolean mayTake(Entity cart, BlockPos pos) {
        if (off() || !LandRules.OPENING.get()) return true;
        BlockState state = cart.level().getBlockState(pos);
        return takes(cart, pos) && (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE || takes(cart, pos.relative(ChestBlock.getConnectedDirection(state))));
    }

    private static boolean takes(Entity cart, BlockPos pos) {
        var data = cart.getPersistentData();
        return data.hasUUID(BY) ? mayChange(cart.level(), pos, data.getUUID(BY)) : !data.contains(FROM) || arrives(cart, pos);
    }

    /** Buttons, plates, tripwires and targets: feet, arrows and thrown items answer for whoever is behind them. */
    public static boolean mayPress(Level level, BlockPos pos, Entity what) {
        if (off() || level.isClientSide || !LandRules.OPENING.get() || LandServer.at(level, pos) == null || open(level, pos)) return true;
        Entity mind = what.getControllingPassenger() instanceof Player rider ? rider : what instanceof TraceableEntity t && t.getOwner() != null ? t.getOwner() : what;
        if (mind instanceof Player who) return !denies(level, pos, who);
        return !(what instanceof Projectile) || !LandRules.FLOWS.get() || arrives(what, pos);
    }

    /** May this person's food call this animal? */
    public static boolean mayLure(Entity animal, Entity who) { return off() || !(who instanceof Player p) || !LandRules.CREATURES.get() || !guarded(animal, p); }

    /** A boat or minecart picks up the animals it touches: a stranger's one leaves them where they are. */
    private static void boards(EntityMountEvent e) {
        Entity animal = e.getEntityMounting(), ride = e.getEntityBeingMounted();
        if (!e.isMounting() || off() || e.getLevel().isClientSide || !LandRules.CREATURES.get() || !(ride instanceof VehicleEntity) || animal instanceof Player || animal instanceof Enemy) return;
        if (ride.getFirstPassenger() instanceof Player driver ? guarded(animal, driver) : !takes(ride, animal.blockPosition())) e.setCanceled(true);
    }

    private static void shoots(ProjectileImpactEvent e) {
        if (off() || e.getProjectile().level().isClientSide) return;
        if (LandRules.FLOWS.get() && !(e.getProjectile().getOwner() instanceof Player)) {
            // from a dispenser, a creature, or a player who left: coming from outside, it vanishes on touching anyone's things
            boolean stop = e.getRayTraceResult() instanceof BlockHitResult block ? !arrives(e.getProjectile(), block.getBlockPos()) || !arrives(e.getProjectile(), block.getBlockPos().relative(block.getDirection()))
                : e.getRayTraceResult() instanceof EntityHitResult one && guarded(one.getEntity(), null) && !arrives(e.getProjectile(), one.getEntity().blockPosition());
            if (stop) {
                e.setCanceled(true);
                e.getProjectile().discard();        // only canceling would let the fireball keep flying
                return;
            }
        }
        if (!(e.getRayTraceResult() instanceof EntityHitResult hit)) return;
        if (LandRules.CREATURES.get() && e.getProjectile().getOwner() instanceof Player p && guarded(hit.getEntity(), p)) e.setCanceled(true);
        else if (LandRules.MOBS.get() && e.getProjectile().getOwner() instanceof Enemy && hit.getEntity() instanceof HangingEntity && guarded(hit.getEntity(), null)) e.setCanceled(true);
    }

    private static void explodes(ExplosionEvent.Detonate e) {
        if (off() || !LandRules.EXPLOSIONS.get() || e.getLevel().isClientSide) return;
        Player who = e.getExplosion().getIndirectSourceEntity() instanceof Player p ? p : null;
        // TNT lit by redstone has no author: the land it appeared on counts
        Entity tnt = who == null && e.getExplosion().getDirectSourceEntity() instanceof PrimedTnt t ? t : null;
        e.getAffectedBlocks().removeIf(pos -> LandServer.denies(e.getLevel(), pos, who) && (tnt == null || !arrives(tnt, pos)));
        e.getAffectedEntities().removeIf(x -> guarded(x, who) && (tnt == null || !arrives(tnt, x.blockPosition())));
    }

    /** The piston is on one land; what it pushes, pulls or crushes may be on another. */
    private static void pushes(PistonEvent.Pre e) {
        if (off() || !LandRules.FLOWS.get() || !(e.getLevel() instanceof Level level) || level.isClientSide || LandServer.get().realm(level).plots().isEmpty()) return;
        var moved = e.getStructureHelper();
        if (moved == null) return;
        moved.resolve();
        Land.Plot from = LandServer.at(level, e.getPos());
        Direction way = e.getPistonMoveType().isExtend ? e.getDirection() : e.getDirection().getOpposite();
        boolean stop = e.getPistonMoveType().isExtend && !Land.flows(from, LandServer.at(level, e.getFaceOffsetPos()));
        for (BlockPos p : moved.getToPush()) stop |= !Land.flows(from, LandServer.at(level, p)) || !Land.flows(from, LandServer.at(level, p.relative(way)));
        for (BlockPos p : moved.getToDestroy()) stop |= !Land.flows(from, LandServer.at(level, p));
        if (stop) e.setCanceled(true);
    }

    private static void grief(EntityMobGriefingEvent e) {
        // piglins use this same event to pick up gold; and endermen reach two blocks
        if (!off() && LandRules.MOBS.get() && e.getEntity() instanceof Enemy && !(e.getEntity() instanceof AbstractPiglin) && near(e.getEntity().level(), e.getEntity().blockPosition(), 2)) e.setCanGrief(false);
    }

    private static void destroys(LivingDestroyBlockEvent e) {
        if (!off() && LandRules.MOBS.get() && e.getEntity() instanceof Enemy && LandServer.at(e.getEntity().level(), e.getPos()) != null) e.setCanceled(true);
    }

    /** Liquid, fire or dispenser going from one block to another. Inside the same chunk, the answer is immediate. */
    public static boolean mayFlow(LevelAccessor in, BlockPos from, BlockPos to) {
        if (off() || from.getX() >> 4 == to.getX() >> 4 && from.getZ() >> 4 == to.getZ() >> 4 || !(in instanceof Level level) || !LandRules.FLOWS.get()) return true;
        return Land.flows(LandServer.at(level, from), LandServer.at(level, to));
    }

    /** Is there anyone's land at this distance? */
    private static boolean near(Level level, BlockPos pos, int far) {
        for (int x = -1; x < 2; x += 2) for (int z = -1; z < 2; z += 2) if (LandServer.at(level, pos.offset(x * far, 0, z * far)) != null) return true;
        return false;
    }

    /** Can something that acts around itself reach this far without entering someone else's land? */
    public static boolean mayReach(Level level, BlockPos pos, int far) {
        for (int x = -1; x < 2; x++) for (int z = -1; z < 2; z++) if (!mayFlow(level, pos, pos.offset(x * far, 0, z * far))) return false;
        return true;
    }

    // Still lava lights fire two blocks away, and the game ignores canceling this event
    private static void ignites(BlockEvent.FluidPlaceBlockEvent e) { if (!mayFlow(e.getLevel(), e.getLiquidPos(), e.getPos())) e.setNewState(e.getLevel().getBlockState(e.getPos())); }

    static boolean mayChange(Level level, BlockPos pos, UUID who) {
        Land.Plot p = LandServer.at(level, pos);
        return p == null || p.lets(who) || who != null && LandServer.get().bypass.contains(who);
    }
}
