package justfatlard.illager_miners.worldgen;

import java.util.ArrayList;
import java.util.List;
import justfatlard.illager_miners.IllagerMiners;
import justfatlard.illager_miners.hoard.Hoards;
import justfatlard.illager_miners.miner.MinerRole;
import justfatlard.illager_miners.miner.Miners;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

/**
 * One room a crew has dug off the side of a mineshaft corridor, written into the world a chunk at a
 * time.
 *
 * <p>Laid out in the piece's own frame: {@code x} across the room, {@code z} back from the corridor
 * (the wall at {@code z = 0} is the one with the way in), {@code y} up from the floor. Block states
 * are written facing that frame, south being toward the way in, and {@link StructurePiece#placeBlock}
 * turns them to wherever the room actually faces.
 *
 * <p>The room is walled, floored and roofed all round in its own materials, so it reads as dug and
 * shored up whatever it was cut into, cave or ore vein or aquifer: nothing gets in but through the
 * door. Every crew has its foreman with it, without whom its diggers do not work. Each miner and
 * each cart stands on one block, and one block is in one chunk, so each is put
 * there exactly once however many chunks the room spans.
 */
public class MinerRoom extends StructurePiece {

	private static final String TAG_KIND = "Kind";

	private final RoomKind kind;

	public MinerRoom(RoomKind kind, int genDepth, BoundingBox box, Direction facing) {
		super(MinerRooms.ROOM_PIECE, genDepth, box);
		this.kind = kind;
		setOrientation(facing);
	}

	public MinerRoom(CompoundTag tag) {
		super(MinerRooms.ROOM_PIECE, tag);
		this.kind = RoomKind.byId(tag.getStringOr(TAG_KIND, RoomKind.CAMP.id));
	}

	public RoomKind kind() {
		return kind;
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putString(TAG_KIND, kind.id);
	}

	/** Where the room's chest (or ore cart) stands, in the world; null for a room without one. */
	public @Nullable BlockPos chestPos() {
		return switch (kind) {
			case CAMP -> getWorldPos(7, 1, 7).immutable();
			case DEPOT -> getWorldPos(3, 1, 5).immutable();
			case OFFICE -> getWorldPos(4, 1, 9).immutable();
			case HOARD -> null;
		};
	}

	/**
	 * Where a hoard room's ore grows, in the world: the faces of its back and side walls up to the
	 * beams, the posts left out, and a row of heaps along the foot of those walls. The middle of the
	 * floor and the doorway stay clear, so the room can always be walked into and the crew can always
	 * get at the ore. Empty for every other kind.
	 */
	public List<BlockPos> hoardCells() {
		if (kind != RoomKind.HOARD) return List.of();
		int w = kind.width - 1;
		int d = kind.depth - 1;
		int h = kind.height - 1;
		List<BlockPos> cells = new ArrayList<>();
		for (int y = 1; y < h; y++) {
			for (int z = 1; z < d; z++) {
				if (z % 4 == 0) continue;
				cells.add(getWorldPos(0, y, z).immutable());
				cells.add(getWorldPos(w, y, z).immutable());
			}
			for (int x = 1; x < w; x++) cells.add(getWorldPos(x, y, d).immutable());
		}
		for (int x = 1; x < w; x++) cells.add(getWorldPos(x, 1, d - 1).immutable());
		for (int z = 3; z < d - 1; z++) {
			cells.add(getWorldPos(1, 1, z).immutable());
			cells.add(getWorldPos(w - 1, 1, z).immutable());
		}
		return cells;
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
			RandomSource random, BoundingBox chunkBB, ChunkPos chunkPos, BlockPos referencePos) {
		shell(level, random, chunkBB);
		switch (kind) {
			case CAMP -> camp(level, random, chunkBB);
			case DEPOT -> depot(level, random, chunkBB);
			case OFFICE -> office(level, random, chunkBB);
			case HOARD -> hoard(level, random, chunkBB);
		}
	}

	// The shell every room shares: floor, walls, roof, posts, beams and the way in.

	private void shell(WorldGenLevel level, RandomSource random, BoundingBox chunkBB) {
		int w = kind.width - 1;
		int d = kind.depth - 1;
		int h = kind.height - 1;

		for (int x = 0; x <= w; x++) {
			for (int z = 0; z <= d; z++) {
				placeBlock(level, floor(random), x, 0, z, chunkBB);
				placeBlock(level, ceiling(random), x, h, z, chunkBB);
				for (int y = 1; y < h; y++) {
					boolean wall = x == 0 || x == w || z == 0 || z == d;
					placeBlock(level, wall ? wall(random) : Blocks.CAVE_AIR.defaultBlockState(), x, y, z, chunkBB);
				}
			}
		}

		// Posts set into the walls, at the corners, either side of the way in and every four blocks
		// down the sides, and a beam across the roof over each pair: never inside the room, where a
		// post over a chest would keep its lid shut.
		BlockState post = timber().defaultBlockState();
		BlockState beam = post.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
		int mid = kind.width / 2;
		for (int y = 1; y < h; y++) {
			for (int z = 0; z <= d; z += 4) {
				placeBlock(level, post, 0, y, z, chunkBB);
				placeBlock(level, post, w, y, z, chunkBB);
			}
			placeBlock(level, post, 0, y, d, chunkBB);
			placeBlock(level, post, w, y, d, chunkBB);
			placeBlock(level, post, mid - 2, y, 0, chunkBB);
			placeBlock(level, post, mid + 2, y, 0, chunkBB);
		}
		for (int z = 4; z < d; z += 4) {
			for (int x = 1; x < w; x++) placeBlock(level, beam, x, h, z, chunkBB);
		}

		// The way in: three wide and two high, opening straight onto the corridor's own floor.
		for (int x = mid - 1; x <= mid + 1; x++) {
			for (int y = 1; y <= 2; y++) placeBlock(level, Blocks.CAVE_AIR.defaultBlockState(), x, y, 0, chunkBB);
			placeBlock(level, timber().defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), x, 3, 0, chunkBB);
		}
	}

	/** Whether this room is cut below the deepslate line, so it is walled, and its ore grows, in deepslate. */
	private boolean deep() {
		return boundingBox.minY() < 0;
	}

	private Block timber() {
		return kind == RoomKind.OFFICE ? Blocks.SPRUCE_LOG : Blocks.OAK_LOG;
	}

	private BlockState floor(RandomSource random) {
		return switch (kind) {
			case CAMP -> pick(random, Blocks.COARSE_DIRT, Blocks.COARSE_DIRT, Blocks.GRAVEL, Blocks.DIRT, Blocks.PACKED_MUD);
			case DEPOT -> pick(random, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.COBBLESTONE, Blocks.GRAVEL);
			case OFFICE -> Blocks.SPRUCE_PLANKS.defaultBlockState();
			case HOARD -> deep()
				? pick(random, Blocks.COBBLED_DEEPSLATE, Blocks.COBBLED_DEEPSLATE, Blocks.GRAVEL, Blocks.DEEPSLATE)
				: pick(random, Blocks.COBBLESTONE, Blocks.COBBLESTONE, Blocks.GRAVEL, Blocks.STONE);
		};
	}

	private BlockState wall(RandomSource random) {
		return switch (kind) {
			// Rough-hewn rock, with the odd seam of ore still showing: the camp is where they started digging.
			case CAMP -> {
				int roll = random.nextInt(100);
				if (roll < 5) yield Blocks.COAL_ORE.defaultBlockState();
				if (roll < 8) yield Blocks.COPPER_ORE.defaultBlockState();
				if (roll < 10) yield Blocks.IRON_ORE.defaultBlockState();
				yield pick(random, Blocks.STONE, Blocks.STONE, Blocks.COBBLESTONE, Blocks.ANDESITE, Blocks.TUFF);
			}
			case DEPOT -> pick(random, Blocks.COBBLESTONE, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.STONE_BRICKS);
			case OFFICE -> Blocks.SPRUCE_PLANKS.defaultBlockState();
			// Bare rock, which the ore grows into: only these are given over to it (Hoards.ROCK).
			case HOARD -> deep()
				? pick(random, Blocks.DEEPSLATE, Blocks.DEEPSLATE, Blocks.TUFF)
				: pick(random, Blocks.STONE, Blocks.STONE, Blocks.ANDESITE, Blocks.TUFF);
		};
	}

	private BlockState ceiling(RandomSource random) {
		return switch (kind) {
			case CAMP -> pick(random, Blocks.STONE, Blocks.COBBLESTONE, Blocks.ANDESITE);
			case DEPOT -> Blocks.OAK_PLANKS.defaultBlockState();
			case OFFICE -> Blocks.SPRUCE_PLANKS.defaultBlockState();
			case HOARD -> deep()
				? pick(random, Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE)
				: pick(random, Blocks.STONE, Blocks.COBBLESTONE);
		};
	}

	private static BlockState pick(RandomSource random, Block... blocks) {
		return blocks[random.nextInt(blocks.length)].defaultBlockState();
	}

	// The three rooms' furnishings.

	private void camp(WorldGenLevel level, RandomSource random, BoundingBox chunkBB) {
		placeBlock(level, Blocks.CAMPFIRE.defaultBlockState(), 4, 1, 5, chunkBB);
		// Bedrolls along the side walls.
		for (int z = 2; z <= 3; z++) {
			placeBlock(level, Blocks.CARPET.brown().defaultBlockState(), 2, 1, z, chunkBB);
			placeBlock(level, Blocks.CARPET.brown().defaultBlockState(), 6, 1, z, chunkBB);
		}
		placeBlock(level, Blocks.CARPET.lightGray().defaultBlockState(), 2, 1, 6, chunkBB);
		placeBlock(level, Blocks.CRAFTING_TABLE.defaultBlockState(), 1, 1, 7, chunkBB);
		placeBlock(level, Blocks.GRAVEL.defaultBlockState(), 7, 1, 2, chunkBB);
		placeBlock(level, Blocks.GRAVEL.defaultBlockState(), 7, 1, 3, chunkBB);
		placeBlock(level, Blocks.GRAVEL.defaultBlockState(), 7, 2, 2, chunkBB);
		placeBlock(level, hangingLantern(), 4, 3, 3, chunkBB);
		chest(level, random, chunkBB, 7, 1, 7, kind.loot);

		miner(level, random, chunkBB, MinerRole.DIGGER, 3, 1, 3);
		miner(level, random, chunkBB, MinerRole.DIGGER, 5, 1, 6);
		miner(level, random, chunkBB, MinerRole.LOOKOUT, 3, 1, 6);
		miner(level, random, chunkBB, MinerRole.FOREMAN, 5, 1, 3);
	}

	private void depot(WorldGenLevel level, RandomSource random, BoundingBox chunkBB) {
		BlockState rail = Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.EAST_WEST);
		for (int x = 1; x <= 9; x++) placeBlock(level, rail, x, 1, 5, chunkBB);
		cart(level, random, chunkBB, 3, 1, 5, kind.loot);
		cart(level, random, chunkBB, 7, 1, 5, null);

		// Ore waiting to be sorted, heaped against the back wall.
		placeBlock(level, Blocks.COAL_ORE.defaultBlockState(), 1, 1, 7, chunkBB);
		placeBlock(level, Blocks.COAL_ORE.defaultBlockState(), 2, 1, 7, chunkBB);
		placeBlock(level, Blocks.COAL_ORE.defaultBlockState(), 1, 2, 7, chunkBB);
		placeBlock(level, Blocks.COPPER_ORE.defaultBlockState(), 3, 1, 7, chunkBB);
		placeBlock(level, Blocks.COPPER_ORE.defaultBlockState(), 8, 1, 7, chunkBB);
		placeBlock(level, Blocks.IRON_ORE.defaultBlockState(), 9, 1, 7, chunkBB);
		placeBlock(level, Blocks.GRAVEL.defaultBlockState(), 9, 2, 7, chunkBB);
		placeBlock(level, Blocks.BARREL.defaultBlockState(), 9, 1, 2, chunkBB);
		placeBlock(level, Blocks.BARREL.defaultBlockState(), 9, 1, 3, chunkBB);
		placeBlock(level, Blocks.BARREL.defaultBlockState(), 9, 2, 2, chunkBB);
		placeBlock(level, hangingLantern(), 3, 4, 3, chunkBB);
		placeBlock(level, hangingLantern(), 7, 4, 3, chunkBB);
		placeBlock(level, hangingLantern(), 5, 4, 7, chunkBB);

		miner(level, random, chunkBB, MinerRole.DIGGER, 2, 1, 3);
		miner(level, random, chunkBB, MinerRole.DIGGER, 8, 1, 6);
		miner(level, random, chunkBB, MinerRole.LOOKOUT, 5, 1, 7);
		miner(level, random, chunkBB, MinerRole.FOREMAN, 5, 1, 3);
	}

	private void office(WorldGenLevel level, RandomSource random, BoundingBox chunkBB) {
		// The vault: stone behind a wall across the back, a door in the middle of it.
		for (int x = 1; x <= 7; x++) {
			for (int y = 1; y <= 4; y++) placeBlock(level, Blocks.STONE_BRICKS.defaultBlockState(), x, y, 7, chunkBB);
			for (int z = 8; z <= 9; z++) placeBlock(level, Blocks.STONE_BRICKS.defaultBlockState(), x, 0, z, chunkBB);
		}
		BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
		placeBlock(level, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 4, 1, 7, chunkBB);
		placeBlock(level, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 4, 2, 7, chunkBB);
		placeBlock(level, hangingLantern(), 4, 4, 9, chunkBB);
		placeBlock(level, Blocks.BARREL.defaultBlockState(), 2, 1, 9, chunkBB);
		placeBlock(level, Blocks.BARREL.defaultBlockState(), 6, 1, 9, chunkBB);
		chest(level, random, chunkBB, 4, 1, 9, kind.loot);

		// The office: the bell the foreman rings, a desk and a map table, shelves.
		placeBlock(level, Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.CEILING), 4, 4, 3, chunkBB);
		placeBlock(level, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, Direction.SOUTH), 2, 1, 5, chunkBB);
		placeBlock(level, Blocks.CARTOGRAPHY_TABLE.defaultBlockState(), 6, 1, 5, chunkBB);
		for (int y = 1; y <= 2; y++) {
			placeBlock(level, Blocks.BOOKSHELF.defaultBlockState(), 1, y, 3, chunkBB);
			placeBlock(level, Blocks.BOOKSHELF.defaultBlockState(), 7, y, 3, chunkBB);
		}
		placeBlock(level, hangingLantern(), 2, 4, 5, chunkBB);
		placeBlock(level, hangingLantern(), 6, 4, 5, chunkBB);

		miner(level, random, chunkBB, MinerRole.FOREMAN, 4, 1, 5);
		miner(level, random, chunkBB, MinerRole.LOOKOUT, 2, 1, 2);
		miner(level, random, chunkBB, MinerRole.DIGGER, 6, 1, 2);
	}

	/**
	 * The crew's pile: bare rock, a few lumps of ore already in it, two diggers working it, their
	 * foreman and a lookout on the door. The room is handed to {@link Hoards} every time a chunk of it is written,
	 * which keeps one record of it however many chunks it spans, and grows more ore from there.
	 */
	private void hoard(WorldGenLevel level, RandomSource random, BoundingBox chunkBB) {
		placeBlock(level, hangingLantern(), 4, 3, 2, chunkBB);
		placeBlock(level, hangingLantern(), 4, 3, 6, chunkBB);

		// What the crew had piled up before anybody came: drawn from the room itself, not the
		// chunk's random, so every chunk the room spans agrees on which cells they are.
		List<BlockPos> cells = hoardCells();
		RandomSource own = RandomSource.create(boundingBox.minX() * 341873128712L ^ boundingBox.minZ() * 132897987541L
			^ boundingBox.minY());
		for (int i = 0; i < Hoards.STARTING_ORE; i++) {
			BlockPos cell = cells.get(own.nextInt(cells.size()));
			BlockState ore = Hoards.pick(own, cell.getY() < 0).defaultBlockState();
			if (chunkBB.isInside(cell)) level.setBlock(cell, ore, Block.UPDATE_CLIENTS);
		}

		miner(level, random, chunkBB, MinerRole.DIGGER, 3, 1, 3);
		miner(level, random, chunkBB, MinerRole.DIGGER, 5, 1, 5);
		miner(level, random, chunkBB, MinerRole.LOOKOUT, 4, 1, 2);
		miner(level, random, chunkBB, MinerRole.FOREMAN, 3, 1, 5);

		Hoards.found(level.getLevel(), boundingBox, cells);
	}

	// Things put in the room.

	private static BlockState hangingLantern() {
		return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
	}

	/** A chest facing the way in, carrying its loot table unrolled, as every structure chest does. */
	private void chest(WorldGenLevel level, RandomSource random, BoundingBox chunkBB, int x, int y, int z,
			ResourceKey<LootTable> loot) {
		BlockState state = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH)
			.mirror(getMirror()).rotate(getRotation());
		createChest(level, chunkBB, random, getWorldPos(x, y, z), loot, state);
	}

	/** A minecart on the track, a chest one carrying the loot if {@code loot} is given. */
	private void cart(WorldGenLevel level, RandomSource random, BoundingBox chunkBB, int x, int y, int z,
			ResourceKey<LootTable> loot) {
		BlockPos pos = getWorldPos(x, y, z);
		if (!chunkBB.isInside(pos)) return;
		AbstractMinecart cart = loot == null
			? EntityTypes.MINECART.create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION)
			: EntityTypes.CHEST_MINECART.create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
		if (cart == null) return;
		cart.setInitialPos(pos.getX() + 0.5, pos.getY() + 0.0625, pos.getZ() + 0.5);
		if (cart instanceof MinecartChest chest && loot != null) chest.setLootTable(loot, random.nextLong());
		level.addFreshEntity(cart);
	}

	private void miner(WorldGenLevel level, RandomSource random, BoundingBox chunkBB, MinerRole role, int x, int y, int z) {
		BlockPos pos = getWorldPos(x, y, z);
		if (!chunkBB.isInside(pos)) return;
		try {
			Miners.spawn(level, role, pos, random, EntitySpawnReason.STRUCTURE);
		} catch (Exception e) {
			// A missing miner is a quieter room, not a broken chunk.
			IllagerMiners.LOGGER.error("Could not place a {} at {}", role.id, pos, e);
		}
	}
}
