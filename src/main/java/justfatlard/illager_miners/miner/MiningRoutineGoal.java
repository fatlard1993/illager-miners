package justfatlard.illager_miners.miner;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import justfatlard.illager_miners.IllagerMiners;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A digger at work: it walks up to a face of rock or ore near where it started, squares up to it and
 * swings its pick, with the chips flying and the clink of the stone, stops for a breather, and moves
 * on to another face.
 *
 * <p>All show. Nothing is ever broken, cracked or taken: the block it swings at is exactly the block
 * it was, so a mine stays the shape it was built and nothing a player put down is at risk. A seam of
 * ore is picked over plain rock when there is one in reach, so a digger in a room with ore in it
 * is seen working the ore.
 *
 * <p>Only while it has nobody to fight: the moment it takes a target this gives way to the melee goal,
 * and it picks the routine up again a moment after the fight is over. And only while it is at work
 * ({@link Digger#atWork}): with no foreman near, a digger that is not dazed puts its tools down and
 * wanders.
 */
public final class MiningRoutineGoal extends Goal {

	/** What a digger will swing at: rock, earth and ore, never anything built or crafted. */
	public static final TagKey<Block> WORK_FACES = TagKey.create(Registries.BLOCK, IllagerMiners.id("work_faces"));
	/** Faces worth walking to first. */
	static final TagKey<Block> ORES = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "ores"));

	/** How far from where it started, across, a digger looks for a face to work. */
	static final int SEARCH = 6;
	/** Random spots looked at per search: enough to find a wall in a room, cheap enough to do often. */
	private static final int TRIES = 48;
	/** How long it may take to walk to a face before giving it up. */
	private static final int WALK_LIMIT = 160;
	/** From its feet to the middle of the face, squared: about arm's length. */
	private static final double REACH_SQR = 2.6 * 2.6;

	private enum Stage { WALK, WORK, REST }

	private final PathfinderMob digger;
	/** Where it was first set to work, which it keeps coming back to: its room, near enough. */
	private @Nullable BlockPos home;
	private @Nullable BlockPos face;
	private @Nullable BlockPos lastFace;
	private Direction side = Direction.NORTH;
	private BlockPos stand = BlockPos.ZERO;
	private Stage stage = Stage.WALK;
	private int timer;
	private int workFor;
	private int restFor;
	private int nextSwing;
	private long nextTry;
	private int swings;

	public MiningRoutineGoal(PathfinderMob digger) {
		this.digger = digger;
		setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	/** How many times this digger has swung at a face, for a test to watch the routine run. */
	public int swings() {
		return swings;
	}

	/** The face it is working now, if any. */
	public @Nullable BlockPos face() {
		return face;
	}

	@Override
	public boolean canUse() {
		if (digger.getTarget() != null || !(digger.level() instanceof ServerLevel level)) return false;
		if (digger instanceof Digger crew && !crew.atWork()) return false;
		if (level.getGameTime() < nextTry) return false;
		if (home == null) home = digger.blockPosition();
		// Wandered off after somebody: work from wherever it is if home is out of reach.
		BlockPos from = home.distSqr(digger.blockPosition()) > 12 * 12 ? digger.blockPosition() : home;
		if (!pickFace(level, from)) {
			nextTry = level.getGameTime() + 40 + digger.getRandom().nextInt(40);
			return false;
		}
		return true;
	}

	@Override
	public void start() {
		RandomSource random = digger.getRandom();
		stage = Stage.WALK;
		timer = 0;
		workFor = 60 + random.nextInt(80);
		restFor = 30 + random.nextInt(50);
		nextSwing = 0;
		digger.getNavigation().moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 0.6);
	}

	@Override
	public boolean canContinueToUse() {
		if (face == null || digger.getTarget() != null) return false;
		if (digger instanceof Digger crew && !crew.atWork()) return false;
		if (!digger.level().hasChunkAt(face)) return false;
		return digger.level().getBlockState(face).is(WORK_FACES);
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void tick() {
		if (face == null || !(digger.level() instanceof ServerLevel level)) return;
		timer++;
		Vec3 centre = Vec3.atCenterOf(face);
		switch (stage) {
			case WALK -> {
				digger.getLookControl().setLookAt(centre.x, centre.y, centre.z, 30.0F, 30.0F);
				if (digger.position().distanceToSqr(centre) <= REACH_SQR) {
					digger.getNavigation().stop();
					digger.setAggressive(true);
					stage = Stage.WORK;
					timer = 0;
				} else if (timer > WALK_LIMIT || digger.getNavigation().isDone()) {
					face = null;
				}
			}
			case WORK -> {
				digger.getLookControl().setLookAt(centre.x, centre.y, centre.z, 30.0F, 30.0F);
				if (timer >= nextSwing) {
					strike(level, face);
					nextSwing = timer + 8 + digger.getRandom().nextInt(7);
				}
				if (timer >= workFor) {
					digger.setAggressive(false);
					stage = Stage.REST;
					timer = 0;
				}
			}
			case REST -> {
				if (timer >= restFor) face = null;
			}
		}
	}

	@Override
	public void stop() {
		if (digger.getTarget() == null) digger.setAggressive(false);
		digger.getNavigation().stop();
		lastFace = face;
		face = null;
		nextTry = digger.level().getGameTime() + 10 + digger.getRandom().nextInt(30);
	}

	/** One blow of the pick: the swing, the chips off the face, the sound of the stone. Nothing breaks. */
	private void strike(ServerLevel level, BlockPos at) {
		BlockState state = level.getBlockState(at);
		digger.swingForAttack(InteractionHand.MAIN_HAND);
		swings++;
		Vec3 hit = Vec3.atCenterOf(at).add(side.getStepX() * 0.55, 0.0, side.getStepZ() * 0.55);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), hit.x, hit.y, hit.z,
			6, 0.12, 0.2, 0.12, 0.05);
		BlockSoundSet sound = state.getSounds(level);
		sound.hitSound().ifPresent(sfx -> level.playSound(null, at, sfx.value(), SoundSource.HOSTILE,
			(sound.volume() + 1.0F) / 4.0F, sound.pitch() * 0.8F));
	}

	/**
	 * A face within {@link #SEARCH} of {@code from} with somewhere to stand in front of it, an ore one
	 * if any turns up, and never the one it has just finished. Only loaded blocks are looked at.
	 */
	private boolean pickFace(ServerLevel level, BlockPos from) {
		RandomSource random = digger.getRandom();
		List<Spot> rock = new ArrayList<>();
		List<Spot> ore = new ArrayList<>();
		for (int i = 0; i < TRIES; i++) {
			BlockPos candidate = from.offset(random.nextInt(SEARCH * 2 + 1) - SEARCH, random.nextInt(4) - 1,
				random.nextInt(SEARCH * 2 + 1) - SEARCH);
			if (candidate.equals(lastFace) || !level.hasChunkAt(candidate)) continue;
			BlockState state = level.getBlockState(candidate);
			if (!state.is(WORK_FACES)) continue;
			for (Direction direction : Direction.Plane.HORIZONTAL) {
				BlockPos front = candidate.relative(direction);
				// Faces at the feet and at head height both do; nothing higher, which would look silly.
				BlockPos feet = standable(level, front) ? front : standable(level, front.below()) ? front.below() : null;
				if (feet == null) continue;
				(state.is(ORES) ? ore : rock).add(new Spot(candidate.immutable(), feet.immutable(), direction));
				break;
			}
		}
		List<Spot> pool = ore.isEmpty() ? rock : ore;
		if (pool.isEmpty()) return false;
		Spot chosen = pool.get(random.nextInt(pool.size()));
		face = chosen.face();
		stand = chosen.feet();
		side = chosen.side();
		return true;
	}

	/** A face, where to stand to work it, and which of its sides that is. */
	private record Spot(BlockPos face, BlockPos feet, Direction side) {}

	/** Room to stand at {@code feet}: two clear blocks on something solid. */
	private static boolean standable(ServerLevel level, BlockPos feet) {
		BlockPos below = feet.below();
		BlockPos head = feet.above();
		if (!level.hasChunkAt(below) || !level.hasChunkAt(head)) return false;
		return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
			&& level.getBlockState(head).getCollisionShape(level, head).isEmpty()
			&& level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
	}
}
