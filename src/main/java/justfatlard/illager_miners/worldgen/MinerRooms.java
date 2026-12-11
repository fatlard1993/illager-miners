package justfatlard.illager_miners.worldgen;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import justfatlard.illager_miners.IllagerMiners;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.event.registry.RegistryAttributeHolder;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftPieces;
import org.jspecify.annotations.Nullable;

/**
 * Attaches the crews' rooms to vanilla mineshafts, as the mineshaft is laid out.
 *
 * <p>Called once per mineshaft from {@code MineshaftStructureMixin}, after vanilla has laid out every
 * corridor, crossing and stair and before it moves the whole thing down to its depth, so a room moves
 * with the corridor it opens off. Badlands mineshafts, which sit up at the surface, are left alone.
 *
 * <p>Rolled on a random of its own, seeded from the world seed and the mineshaft's chunk, so the
 * vanilla mineshaft's own rolls - its depth among them - come out exactly as they would without this
 * mod, and the same world seed always gives the same rooms in the same places.
 *
 * <p>About three mineshafts in five get a room and about one in five gets two. A mineshaft never has
 * more than one foreman's office or more than one hoard.
 */
public final class MinerRooms {

	private MinerRooms() {}

	public static StructurePieceType ROOM_PIECE;

	/** Chance a mineshaft gets any room at all. */
	static final float ROOM_CHANCE = 0.6F;
	/** Chance, given one room, that it gets a second. */
	static final float SECOND_ROOM_CHANCE = 0.35F;
	/** Mixed into the seed so these rolls do not line up with anyone else's. */
	private static final long SALT = 0x4d494e4552524f4fL;

	public static void register() {
		ROOM_PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, IllagerMiners.id("miner_room"),
			(context, tag) -> new MinerRoom(tag));
		// The room is built from vanilla blocks, so a client never needs to know the piece exists.
		RegistryAttributeHolder.get(BuiltInRegistries.STRUCTURE_PIECE).addAttribute(RegistryAttribute.OPTIONAL);
	}

	/**
	 * Adds this mineshaft's rooms to the pieces vanilla has laid out.
	 *
	 * @param pieces every piece of the mineshaft so far, read and appended to
	 * @return how many rooms were added
	 */
	public static int attach(StructurePiecesBuilder builder, List<StructurePiece> pieces, long worldSeed, ChunkPos chunk) {
		RandomSource random = RandomSource.create(worldSeed ^ chunk.pack() * 0x9E3779B97F4A7C15L ^ SALT);
		if (random.nextFloat() >= ROOM_CHANCE) return 0;
		int wanted = random.nextFloat() < SECOND_ROOM_CHANCE ? 2 : 1;
		return attach(builder, pieces, random, wanted);
	}

	/** Adds up to {@code wanted} rooms off the corridors among {@code pieces}; how many it managed. */
	public static int attach(StructurePiecesBuilder builder, List<StructurePiece> pieces, RandomSource random, int wanted) {
		List<MineshaftPieces.MineShaftCorridor> corridors = new ArrayList<>();
		for (StructurePiece piece : pieces) {
			if (piece instanceof MineshaftPieces.MineShaftCorridor corridor && corridor.getOrientation() != null) {
				corridors.add(corridor);
			}
		}
		Util.shuffle(corridors, random);

		int placed = 0;
		EnumSet<RoomKind> taken = EnumSet.noneOf(RoomKind.class);
		for (MineshaftPieces.MineShaftCorridor corridor : corridors) {
			if (placed >= wanted) break;
			RoomKind kind = pickKind(random, taken);
			MinerRoom room = fit(pieces, corridor, kind, random);
			if (room == null) continue;
			builder.addPiece(room);
			placed++;
			if (kind.onePerMine()) taken.add(kind);
		}
		return placed;
	}

	/** A kind by weight, leaving out the one-per-mine kinds this mineshaft already has. */
	private static RoomKind pickKind(RandomSource random, Set<RoomKind> taken) {
		int total = 0;
		for (RoomKind kind : RoomKind.values()) {
			if (!taken.contains(kind)) total += kind.weight;
		}
		int roll = random.nextInt(total);
		for (RoomKind kind : RoomKind.values()) {
			if (taken.contains(kind)) continue;
			roll -= kind.weight;
			if (roll < 0) return kind;
		}
		return RoomKind.CAMP;
	}

	/**
	 * A room of this kind off one side of this corridor, where it touches no other piece; null if
	 * there is nowhere it fits.
	 *
	 * <p>The way in is centred between two of the corridor's support frames, which stand two blocks
	 * in from its end and every five blocks after, so the frames are never cut. Every other piece has
	 * to stay a block clear of the room, because a corridor lays its floor and a crossing its pillars
	 * just outside its own box.
	 */
	static @Nullable MinerRoom fit(List<StructurePiece> pieces, MineshaftPieces.MineShaftCorridor corridor,
			RoomKind kind, RandomSource random) {
		BoundingBox along = corridor.getBoundingBox();
		Direction heading = corridor.getOrientation();
		if (heading == null) return null;
		boolean runsAlongZ = heading.getAxis() == Direction.Axis.Z;
		int start = runsAlongZ ? along.minZ() : along.minX();
		int length = runsAlongZ ? along.getZSpan() : along.getXSpan();
		int sections = length / 5;
		if (sections < 2) return null;

		// Door centres between frames: 4 or 5 blocks past each frame-free stretch's start.
		List<Integer> doors = new ArrayList<>();
		for (int section = 0; section <= sections - 2; section++) {
			doors.add(start + section * 5 + 4);
			doors.add(start + section * 5 + 5);
		}
		Util.shuffle(doors, random);
		Direction[] sides = runsAlongZ
			? new Direction[] {Direction.EAST, Direction.WEST}
			: new Direction[] {Direction.NORTH, Direction.SOUTH};
		if (random.nextBoolean()) sides = new Direction[] {sides[1], sides[0]};

		for (Direction side : sides) {
			for (int door : doors) {
				BoundingBox box = roomBox(along, side, door, kind);
				if (clear(pieces, corridor, box)) {
					return new MinerRoom(kind, corridor.getGenDepth() + 1, box, side);
				}
			}
		}
		return null;
	}

	/** The room's box, its way in centred on {@code door} along the corridor, its floor a block under the corridor's. */
	static BoundingBox roomBox(BoundingBox corridor, Direction side, int door, RoomKind kind) {
		int across = door - kind.width / 2;
		int floor = corridor.minY() - 1;
		int top = floor + kind.height - 1;
		return switch (side) {
			case EAST -> new BoundingBox(corridor.maxX() + 1, floor, across,
				corridor.maxX() + kind.depth, top, across + kind.width - 1);
			case WEST -> new BoundingBox(corridor.minX() - kind.depth, floor, across,
				corridor.minX() - 1, top, across + kind.width - 1);
			case SOUTH -> new BoundingBox(across, floor, corridor.maxZ() + 1,
				across + kind.width - 1, top, corridor.maxZ() + kind.depth);
			default -> new BoundingBox(across, floor, corridor.minZ() - kind.depth,
				across + kind.width - 1, top, corridor.minZ() - 1);
		};
	}

	private static boolean clear(List<StructurePiece> pieces, StructurePiece corridor, BoundingBox box) {
		BoundingBox margin = box.inflatedBy(1);
		for (StructurePiece piece : pieces) {
			if (piece == corridor) continue;
			if (piece.getBoundingBox().intersects(margin)) return false;
		}
		return true;
	}
}
