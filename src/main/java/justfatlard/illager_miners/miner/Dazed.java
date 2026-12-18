package justfatlard.illager_miners.miner;

import java.util.ArrayList;
import java.util.List;
import justfatlard.illager_miners.hoard.Hoards;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * A digger fed a poisonous potato: dazed for good, working without a foreman, and piling what it
 * digs up in the room round it.
 *
 * <p><b>Piling.</b> For about every {@link #INTERVAL} ticks it spends out of a fight, a quarter either
 * way, one lump of {@code Hoards.pick} ore, emeralds the commonest, is set down in the air near it:
 * on a solid floor, against a wall or a pile already there, out of the sky, so it heaps up in a room
 * or a tunnel and never out in the open. A cell walled on two opposite sides is left free, which keeps
 * a doorway, a passage and a lane through the heaps open however full the room gets. Nothing is put
 * where anything stands. With nowhere left, it waits until there is somewhere.
 *
 * <p><b>Seen.</b> It goes for a player only once it has seen them break ore, within {@link #SIGHT}
 * blocks and in its line of sight, or when it is hit; never on sight, and it answers no crew's alarm.
 *
 * <p>It wears nausea that never runs out, for the swirl of it over its head, on every client.
 */
public final class Dazed {

	private Dazed() {}

	/** Ticks of work per lump of ore, before the quarter either way. */
	public static final int INTERVAL = 2400;
	/** How far across from its feet it piles. */
	static final int REACH = 6;
	/** How far off a dazed digger sees a player break ore. */
	public static final int SIGHT = 24;
	private static final int TRIES = 64;
	private static final int CHECK_EVERY = 20;

	/** Ticks per lump, settable so a test does not wait real minutes. */
	private static volatile int interval = INTERVAL;

	public static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (!(level instanceof ServerLevel server) || !state.is(MiningRoutineGoal.ORES)) return;
			if (player.isCreative() || player.isSpectator()) return;
			for (Digger digger : server.getEntitiesOfClass(Digger.class, player.getBoundingBox().inflate(SIGHT),
					digger -> digger.dazed() && digger.isAlive() && digger.hasLineOfSight(player))) {
				digger.caught(player);
			}
		});
	}

	/** Sets the ticks of work per lump, for a test; returns what it was, to put back. */
	public static int useInterval(int ticks) {
		int was = interval;
		interval = Math.max(CHECK_EVERY, ticks);
		return was;
	}

	static void show(Digger digger) {
		digger.addEffect(new MobEffectInstance(MobEffects.NAUSEA, MobEffectInstance.INFINITE_DURATION, 0, false, true));
	}

	static void tick(ServerLevel level, Digger digger) {
		if ((digger.tickCount + digger.getId()) % CHECK_EVERY != 0) return;
		if (!digger.hasEffect(MobEffects.NAUSEA)) show(digger);
		if (!digger.isAlive() || digger.isNoAi() || digger.getTarget() != null) return;
		int due = (int) ((long) interval * digger.pileSpread() / 100);
		int ran = Math.min(digger.piling() + CHECK_EVERY, due);
		if (ran < due) {
			digger.piling(ran, digger.pileSpread());
			return;
		}
		// Due: a lump down if there is somewhere for it, else held at due to try again next time.
		if (pile(level, digger)) {
			digger.piling(0, 75 + level.getRandom().nextInt(51));
		} else {
			digger.piling(due, digger.pileSpread());
		}
	}

	/** One lump of ore set down near the digger; false if there was nowhere to put it. */
	public static boolean pile(ServerLevel level, Digger digger) {
		BlockPos cell = pickCell(level, digger.blockPosition(), digger.getRandom());
		if (cell == null) return false;
		BlockState ore = Hoards.pick(level.getRandom(), cell.getY() < 0).defaultBlockState();
		level.setBlock(cell, ore, Block.UPDATE_ALL);
		digger.swingForAttack(InteractionHand.MAIN_HAND);
		BlockSoundSet sound = ore.getSounds(level);
		sound.placeSound().ifPresent(sfx -> level.playSound(null, cell, sfx.value(), SoundSource.BLOCKS,
			(sound.volume() + 1.0F) / 2.0F, sound.pitch() * 0.8F));
		return true;
	}

	/** The free cell best tucked against the walls, from a random look round {@code from}. */
	static @Nullable BlockPos pickCell(ServerLevel level, BlockPos from, RandomSource random) {
		List<BlockPos> best = new ArrayList<>();
		int bestWalls = 0;
		for (int i = 0; i < TRIES; i++) {
			BlockPos cell = from.offset(random.nextInt(REACH * 2 + 1) - REACH, random.nextInt(5) - 1,
				random.nextInt(REACH * 2 + 1) - REACH);
			int walls = walls(level, cell);
			if (walls <= 0 || walls < bestWalls) continue;
			if (walls > bestWalls) {
				best.clear();
				bestWalls = walls;
			}
			if (!best.contains(cell)) best.add(cell.immutable());
		}
		return best.isEmpty() ? null : best.get(random.nextInt(best.size()));
	}

	/**
	 * How many of the cell's four sides are solid, if ore may go there, or 0 if it may not: loaded,
	 * air, out of the sky, on a solid floor, against at least one side, not between two opposite ones,
	 * and with nothing standing in it.
	 */
	static int walls(ServerLevel level, BlockPos cell) {
		if (!level.hasChunkAt(cell) || !level.getBlockState(cell).isAir() || level.canSeeSky(cell)) return 0;
		BlockPos below = cell.below();
		if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) return 0;
		boolean north = solid(level, cell, Direction.NORTH);
		boolean south = solid(level, cell, Direction.SOUTH);
		boolean east = solid(level, cell, Direction.EAST);
		boolean west = solid(level, cell, Direction.WEST);
		if ((north && south) || (east && west)) return 0;
		int walls = (north ? 1 : 0) + (south ? 1 : 0) + (east ? 1 : 0) + (west ? 1 : 0);
		if (walls == 0) return 0;
		if (!level.getEntitiesOfClass(Entity.class, new AABB(cell), entity -> !entity.isSpectator()).isEmpty()) return 0;
		return walls;
	}

	private static boolean solid(ServerLevel level, BlockPos cell, Direction side) {
		BlockPos next = cell.relative(side);
		return level.hasChunkAt(next) && level.getBlockState(next).isFaceSturdy(level, next, side.getOpposite());
	}
}
