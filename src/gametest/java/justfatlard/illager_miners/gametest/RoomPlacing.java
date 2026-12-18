package justfatlard.illager_miners.gametest;

import static justfatlard.illager_miners.gametest.MinerBehaviour.check;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import justfatlard.illager_miners.miner.Miner;
import justfatlard.illager_miners.miner.MinerRole;
import justfatlard.illager_miners.worldgen.MinerRoom;
import justfatlard.illager_miners.worldgen.RoomKind;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftPieces;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.phys.AABB;

/**
 * The rooms: each kind built where it stands, with its chest carrying a loot table and no items -
 * an ordinary loot chest, which Loot Ender rolls per player - that rolls to something, and its crew
 * inside; and vanilla mineshafts, laid out by the game itself through the mixin, coming
 * out with rooms attached to their corridors, touching no other piece, the same rooms every time for
 * the same seed.
 */
public final class RoomPlacing implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "illager-miners-justfatlard", session -> {
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				BlockPos here = session.player().blockPosition();
				Direction[] facings = {Direction.EAST, Direction.NORTH, Direction.WEST, Direction.SOUTH};
				int slot = 0;
				for (RoomKind kind : RoomKind.values()) {
					BlockPos corner = here.offset(-20 + slot * 16, 30, 10);
					Direction facing = facings[slot];
					slot++;
					BoundingBox box = facing.getAxis() == Direction.Axis.Z
						? new BoundingBox(corner.getX(), corner.getY(), corner.getZ(),
							corner.getX() + kind.width - 1, corner.getY() + kind.height - 1, corner.getZ() + kind.depth - 1)
						: new BoundingBox(corner.getX(), corner.getY(), corner.getZ(),
							corner.getX() + kind.depth - 1, corner.getY() + kind.height - 1, corner.getZ() + kind.width - 1);
					MinerRoom room = new MinerRoom(kind, 1, box, facing);
					room.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
						RandomSource.create(20261210L + slot), box, ChunkPos.containing(corner), corner);

					loot(level, room, kind, session.player());
					crew(level, box, kind);
					if (kind == RoomKind.OFFICE) {
						long bells = BlockPos.betweenClosedStream(box).filter(p -> level.getBlockState(p).is(Blocks.BELL)).count();
						check(bells == 1, "the office has " + bells + " bells");
					}
					// The way in is open onto whatever is outside the wall facing the corridor.
					long open = BlockPos.betweenClosedStream(box)
						.filter(p -> !box.isInside(p.relative(facing.getOpposite())) && level.getBlockState(p).isAir())
						.count();
					check(open == 6, kind + " has " + open + " open blocks in the wall with its way in, not a 3 by 2 doorway");
				}

				mineshafts(level);
			});
		});
	}

	/**
	 * The room's chest is there and carries its table unrolled, with nothing in it yet: an ordinary
	 * loot chest, which is what Loot Ender rolls per player. Then it rolls to something.
	 */
	private static void loot(ServerLevel level, MinerRoom room, RoomKind kind, net.minecraft.world.entity.player.Player player) {
		BlockPos at = room.chestPos();
		if (kind == RoomKind.HOARD) {
			check(at == null && kind.loot == null, "the hoard has a chest at " + at + ": its ore is its treasure");
			return;
		}
		if (kind == RoomKind.DEPOT) {
			List<MinecartChest> carts = level.getEntitiesOfClass(MinecartChest.class, new AABB(at).inflate(0.5));
			check(carts.size() == 1, "the depot has " + carts.size() + " ore carts at " + at);
			MinecartChest cart = carts.getFirst();
			check(kind.loot.equals(cart.getContainerLootTable()), "the ore cart carries " + cart.getContainerLootTable());
			check(cart.getItemStacks().stream().allMatch(ItemStack::isEmpty),
				"the ore cart was loaded at worldgen, not given a table to roll: " + cart.getItemStacks());
			cart.unpackChestVehicleLootTable(player);
			check(!cart.isChestVehicleEmpty(), "the ore cart rolled to nothing");
			return;
		}
		check(level.getBlockState(at).is(Blocks.CHEST), kind + " has " + level.getBlockState(at) + " where its chest goes");
		check(level.getBlockState(at.above()).isAir(), kind + "'s chest has " + level.getBlockState(at.above()) + " on its lid");
		ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(at);
		check(kind.loot.equals(chest.getLootTable()), kind + "'s chest carries " + chest.getLootTable());
		List<ItemStack> inside = unrolled(chest);
		check(inside.stream().allMatch(ItemStack::isEmpty),
			kind + "'s chest was filled at worldgen, not given a table to roll: " + inside);
		chest.unpackLootTable(player);
		check(!chest.isEmpty(), kind + "'s chest rolled to nothing");
	}

	/**
	 * What the chest holds right now, read without rolling its table: asking a loot container for
	 * its contents through any public method is what rolls it.
	 */
	@SuppressWarnings("unchecked")
	private static List<ItemStack> unrolled(ChestBlockEntity chest) {
		try {
			var items = ChestBlockEntity.class.getDeclaredMethod("getItems");
			items.setAccessible(true);
			return (List<ItemStack>) items.invoke(chest);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read a chest's contents without rolling it", e);
		}
	}

	/** The crew each room is written for, inside it. */
	private static void crew(ServerLevel level, BoundingBox box, RoomKind kind) {
		Map<MinerRole, Integer> counted = new EnumMap<>(MinerRole.class);
		for (Mob mob : level.getEntitiesOfClass(Mob.class, AABB.of(box), mob -> mob instanceof Miner)) {
			counted.merge(((Miner) mob).role(), 1, Integer::sum);
			check(mob.isPersistenceRequired(), kind + "'s " + ((Miner) mob).role() + " would despawn");
		}
		Map<MinerRole, Integer> expected = switch (kind) {
			case CAMP -> Map.of(MinerRole.DIGGER, 2, MinerRole.LOOKOUT, 1, MinerRole.FOREMAN, 1);
			case DEPOT -> Map.of(MinerRole.DIGGER, 2, MinerRole.LOOKOUT, 1, MinerRole.FOREMAN, 1);
			case OFFICE -> Map.of(MinerRole.FOREMAN, 1, MinerRole.DIGGER, 1, MinerRole.LOOKOUT, 1);
			case HOARD -> Map.of(MinerRole.DIGGER, 2, MinerRole.LOOKOUT, 1, MinerRole.FOREMAN, 1);
		};
		check(counted.equals(new EnumMap<>(expected)), kind + " has " + counted + ", not " + expected);
		for (Mob mob : level.getEntitiesOfClass(Mob.class, AABB.of(box), mob -> mob instanceof Miner)) mob.discard();
	}

	/**
	 * Vanilla mineshafts, generated by the game's own structure code, which the mixin hooks: some come
	 * with rooms, every room opens off a corridor and overlaps nothing, and the same chunk gives the
	 * same rooms twice.
	 */
	private static void mineshafts(ServerLevel level) {
		Holder<Structure> mineshaft = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
			.getOrThrow(BuiltinStructures.MINESHAFT);
		int shafts = 0;
		int withRooms = 0;
		int rooms = 0;
		Map<RoomKind, Integer> kinds = new EnumMap<>(RoomKind.class);
		for (int i = 0; i < 60; i++) {
			ChunkPos chunk = new ChunkPos(1000 + i * 37, -400 + i * 53);
			StructureStart start = generate(level, mineshaft, chunk);
			if (start == null || start.getPieces().isEmpty()) continue;
			shafts++;
			List<StructurePiece> pieces = start.getPieces();
			List<MinerRoom> found = new ArrayList<>();
			for (StructurePiece piece : pieces) if (piece instanceof MinerRoom room) found.add(room);
			if (found.isEmpty()) continue;
			withRooms++;
			rooms += found.size();
			check(found.stream().filter(r -> r.kind() == RoomKind.OFFICE).count() <= 1, "a mineshaft has two offices");
			for (MinerRoom room : found) {
				kinds.merge(room.kind(), 1, Integer::sum);
				for (StructurePiece other : pieces) {
					if (other == room) continue;
					check(!other.getBoundingBox().intersects(room.getBoundingBox()),
						room.kind() + " room overlaps a " + other.getClass().getSimpleName());
				}
				check(opensOffACorridor(room, pieces), room.kind() + " room at " + room.getBoundingBox() + " opens onto no corridor");
			}

			// The same chunk, the same rooms.
			StructureStart again = generate(level, mineshaft, chunk);
			List<BoundingBox> first = found.stream().map(StructurePiece::getBoundingBox).toList();
			List<BoundingBox> second = again.getPieces().stream().filter(p -> p instanceof MinerRoom)
				.map(StructurePiece::getBoundingBox).toList();
			check(first.equals(second), "the same mineshaft came out with rooms " + first + " and then " + second);
		}
		check(shafts >= 50, "only " + shafts + " of 60 mineshafts generated");
		// Three in five, give or take what sixty draws give.
		check(withRooms >= shafts / 3 && withRooms <= shafts * 5 / 6,
			withRooms + " of " + shafts + " mineshafts have rooms, against about three in five");
		check(kinds.size() == RoomKind.values().length, "only these kinds of room came up: " + kinds);
		check(rooms >= withRooms, "rooms miscounted");
	}

	/** A corridor's box touches the room's wall with the way in, under its doorway. */
	private static boolean opensOffACorridor(MinerRoom room, List<StructurePiece> pieces) {
		Direction facing = room.getOrientation();
		BoundingBox box = room.getBoundingBox();
		BoundingBox doorway = switch (facing) {
			case EAST -> new BoundingBox(box.minX() - 1, box.minY() + 1, box.minZ(), box.minX() - 1, box.minY() + 2, box.maxZ());
			case WEST -> new BoundingBox(box.maxX() + 1, box.minY() + 1, box.minZ(), box.maxX() + 1, box.minY() + 2, box.maxZ());
			case SOUTH -> new BoundingBox(box.minX(), box.minY() + 1, box.minZ() - 1, box.maxX(), box.minY() + 2, box.minZ() - 1);
			default -> new BoundingBox(box.minX(), box.minY() + 1, box.maxZ() + 1, box.maxX(), box.minY() + 2, box.maxZ() + 1);
		};
		for (StructurePiece piece : pieces) {
			if (piece instanceof MineshaftPieces.MineShaftCorridor && piece.getBoundingBox().intersects(doorway)) return true;
		}
		return false;
	}

	/** Exactly as the {@code /place structure} command lays one out. */
	private static StructureStart generate(ServerLevel level, Holder<Structure> structure, ChunkPos chunk) {
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		RandomState random = level.getChunkSource().randomState();
		return structure.value().generate(structure, level.dimension(), level.registryAccess(), generator,
			generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random,
			level.getStructureTemplateManager(), level.getSeed(), chunk, level, biome -> true);
	}
}
