package justfatlard.illager_miners.hoard;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import justfatlard.illager_miners.IllagerMiners;
import justfatlard.illager_miners.miner.Digger;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The crews' hoard rooms, and the ore that slowly piles up in them while a crew is at work.
 *
 * <p><b>Running.</b> A hoard grows only while its mine is occupied and allowed to run: every chunk
 * the room stands in is loaded, the middle of it is entity-ticking (so its crew is actually alive
 * and moving, not frozen at the edge of what the server keeps), and at least one digger at work
 * ({@code Digger.atWork}: its foreman near, or dazed) is alive within {@link #CREW_RANGE} blocks of
 * the room. Kill the crew, or only its foreman, and it stops, until somebody brings a working digger
 * back.
 *
 * <p><b>Rate.</b> One block for about every {@link #INTERVAL} ticks the room has been running - five
 * minutes of play, give or take a quarter - into a free cell picked at random. Time the room spends
 * unloaded or crewless does not count, and nothing is caught up on afterwards. A room has
 * {@code MinerRoom.hoardCells()} cells, seventy-two, so a crew left alone fills its hoard in about
 * six hours of play. A free cell holds air or the room's own bare rock ({@link #ROCK}) and nobody is
 * standing in it: anything else a player has put there is left alone, and nothing is ever placed
 * outside the room.
 *
 * <p><b>What grows.</b> {@link HoardOre}, picked by weight, emeralds the commonest; deepslate ores
 * below y 0.
 *
 * <p><b>Kept</b> as saved data on the level, one record per room: its box, its cells, how long it has
 * run toward its next block and how many it has grown. Saved data rather than a block entity or the
 * structure piece because the room has to be found and ticked whether or not the chunk holding the
 * mineshaft's start is loaded (the piece lives there, and a hoard can be a hundred blocks from it),
 * without a new block a vanilla client cannot draw, and without a search of the structure data every
 * tick; and the count toward the next block has to survive a restart, which the blocks alone cannot
 * tell. The ore already grown is simply in the world.
 *
 * <p>Rooms are reported from worldgen, which runs off the server thread, so they wait in a queue that
 * the server thread empties into the saved data at the end of every tick and once more as the server
 * stops, before its last save.
 */
public final class Hoards extends SavedData {

	/** Ticks of running per block grown, before the quarter either way. */
	public static final int INTERVAL = 6000;
	/** How often rooms are looked at, in ticks: also how much running time each look adds. */
	static final int CHECK_EVERY = 20;
	/** How near the room a miner has to be for the room to count as crewed. */
	public static final int CREW_RANGE = 8;
	/** Ore a hoard room already has when it is found. */
	public static final int STARTING_ORE = 4;

	/** The bare rock a hoard room is walled in, which its ore may grow into. */
	public static final List<Block> ROCK = List.of(Blocks.STONE, Blocks.ANDESITE, Blocks.TUFF, Blocks.DEEPSLATE);

	/** Ticks per block, settable so a test does not wait real minutes. */
	private static volatile int interval = INTERVAL;

	/** Rooms worldgen has written since the server thread last looked. */
	private static final Queue<Found> FOUND = new ConcurrentLinkedQueue<>();

	private record Found(ServerLevel level, Hoard hoard) {}

	private static final Codec<Hoards> CODEC = Hoard.CODEC.listOf().optionalFieldOf("hoards", List.of()).codec()
		.xmap(Hoards::new, hoards -> hoards.hoards);
	private static final SavedDataType<Hoards> TYPE = new SavedDataType<>(IllagerMiners.id("hoards"), Hoards::new,
		CODEC, DataFixTypes.LEVEL);

	private final List<Hoard> hoards;

	private Hoards() {
		this(List.of());
	}

	private Hoards(List<Hoard> saved) {
		hoards = new ArrayList<>(saved);
	}

	/** One hoard room. */
	public static final class Hoard {
		static final Codec<Hoard> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BoundingBox.CODEC.fieldOf("box").forGetter(h -> h.box),
			BlockPos.CODEC.listOf().fieldOf("cells").forGetter(h -> h.cells),
			Codec.INT.optionalFieldOf("ran", 0).forGetter(h -> h.ran),
			Codec.INT.optionalFieldOf("spread", 100).forGetter(h -> h.spread),
			Codec.INT.optionalFieldOf("grown", 0).forGetter(h -> h.grown)
		).apply(instance, Hoard::new));

		private final BoundingBox box;
		private final List<BlockPos> cells;
		/** Ticks it has run toward its next block. */
		private int ran;
		/** This block's share of the interval, in percent: 75 to 125. */
		private int spread;
		/** Blocks grown so far, for a player who asks and a test that counts. */
		private int grown;

		private Hoard(BoundingBox box, List<BlockPos> cells, int ran, int spread, int grown) {
			this.box = box;
			this.cells = List.copyOf(cells);
			this.ran = ran;
			this.spread = spread;
			this.grown = grown;
		}

		public BoundingBox box() { return box; }

		public List<BlockPos> cells() { return cells; }

		public int grown() { return grown; }

		public int ran() { return ran; }
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Hoards::drain);
		ServerTickEvents.END_LEVEL_TICK.register(Hoards::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(Hoards::drain);
		// A world closed in singleplayer must not hand its rooms to the next one opened.
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FOUND.clear());
	}

	/** Called by the room as each chunk of it is written, on whatever thread worldgen is using. */
	public static void found(ServerLevel level, BoundingBox box, List<BlockPos> cells) {
		FOUND.add(new Found(level, new Hoard(box, cells, 0, 100, 0)));
	}

	/** The hoard room standing at {@code pos}, if there is one. */
	public static @Nullable Hoard at(ServerLevel level, BlockPos pos) {
		for (Hoard hoard : get(level).hoards) {
			if (hoard.box.isInside(pos)) return hoard;
		}
		return null;
	}

	/** Sets the ticks of running per block, for a test; returns what it was, to put back. */
	public static int useInterval(int ticks) {
		int was = interval;
		interval = Math.max(CHECK_EVERY, ticks);
		return was;
	}

	/** The ore that grows next, by weight; deepslate's own below the deepslate line. */
	public static Block pick(RandomSource random, boolean deep) {
		int roll = random.nextInt(HoardOre.TOTAL);
		for (HoardOre ore : HoardOre.values()) {
			roll -= ore.weight;
			if (roll < 0) return deep ? ore.deep : ore.plain;
		}
		return deep ? HoardOre.EMERALD.deep : HoardOre.EMERALD.plain;
	}

	/** Whether this room is occupied and allowed to run, as the class comment has it. */
	public static boolean running(ServerLevel level, Hoard hoard) {
		BoundingBox box = hoard.box;
		if (!level.hasChunksAt(box.minX(), box.minZ(), box.maxX(), box.maxZ())) return false;
		if (!level.isPositionEntityTicking(box.getCenter())) return false;
		return !level.getEntitiesOfClass(Mob.class, AABB.of(box).inflate(CREW_RANGE, 4, CREW_RANGE),
			mob -> mob instanceof Digger digger && digger.isAlive() && digger.atWork()).isEmpty();
	}

	public static Hoards get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(TYPE);
	}

	private static void drain(MinecraftServer server) {
		Found found;
		while ((found = FOUND.poll()) != null) {
			// Never let one bad record stop the rest, least of all from inside a stop handler.
			try {
				if (found.level.getServer() != server) continue;
				get(found.level).add(found.hoard);
			} catch (RuntimeException e) {
				IllagerMiners.LOGGER.error("Could not keep the hoard room at {}", found.hoard.box, e);
			}
		}
	}

	private void add(Hoard hoard) {
		for (Hoard known : hoards) {
			if (known.box.equals(hoard.box)) return;
		}
		hoard.spread = 75 + RandomSource.create(hoard.box.hashCode()).nextInt(51);
		hoards.add(hoard);
		setDirty();
	}

	private static void tick(ServerLevel level) {
		if (level.getGameTime() % CHECK_EVERY != 0) return;
		Hoards data = get(level);
		for (Hoard hoard : data.hoards) {
			if (!running(level, hoard)) continue;
			hoard.ran += CHECK_EVERY;
			data.setDirty();
			if (hoard.ran < (long) interval * hoard.spread / 100) continue;
			hoard.ran = 0;
			hoard.spread = 75 + level.getRandom().nextInt(51);
			grow(level, hoard);
		}
	}

	/** One more lump of ore in a free cell, if there is a free cell. */
	private static void grow(ServerLevel level, Hoard hoard) {
		List<BlockPos> free = new ArrayList<>();
		for (BlockPos cell : hoard.cells) {
			if (free(level, cell)) free.add(cell);
		}
		if (free.isEmpty()) return;
		RandomSource random = level.getRandom();
		BlockPos cell = free.get(random.nextInt(free.size()));
		BlockState ore = pick(random, cell.getY() < 0).defaultBlockState();
		level.setBlock(cell, ore, Block.UPDATE_ALL);
		hoard.grown++;
		BlockSoundSet sound = ore.getSounds(level);
		sound.placeSound().ifPresent(sfx -> level.playSound(null, cell, sfx.value(), SoundSource.BLOCKS,
			(sound.volume() + 1.0F) / 4.0F, sound.pitch() * 0.8F));
	}

	private static boolean free(ServerLevel level, BlockPos cell) {
		if (!level.hasChunkAt(cell)) return false;
		BlockState state = level.getBlockState(cell);
		if (!state.isAir() && ROCK.stream().noneMatch(state::is)) return false;
		return level.getEntitiesOfClass(Entity.class, new AABB(cell), entity -> !entity.isSpectator()).isEmpty();
	}

	/** Every hoard this level knows, for a test. */
	public static List<Hoard> all(ServerLevel level) {
		return List.copyOf(get(level).hoards);
	}

	/** This level's hoards written out and read back as the save does, for a test. */
	public static List<Hoard> roundTrip(ServerLevel level) {
		var ops = level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
		var tag = CODEC.encodeStart(ops, get(level)).getOrThrow();
		return CODEC.parse(ops, tag).getOrThrow().hoards;
	}
}
