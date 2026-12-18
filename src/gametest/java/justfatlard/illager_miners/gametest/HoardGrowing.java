package justfatlard.illager_miners.gametest;

import static justfatlard.illager_miners.gametest.MinerBehaviour.check;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import justfatlard.illager_miners.hoard.HoardOre;
import justfatlard.illager_miners.hoard.Hoards;
import justfatlard.illager_miners.miner.Digger;
import justfatlard.illager_miners.miner.Foreman;
import justfatlard.illager_miners.miner.Miner;
import justfatlard.illager_miners.worldgen.MinerRoom;
import justfatlard.illager_miners.worldgen.RoomKind;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/**
 * The hoard as the readme has it: emeralds the commonest thing that grows; a hoard room with its crew
 * alive gaining ore over time, in its own cells and nowhere else, deepslate's own ore below the line
 * and the plain one above it, never over anything a player put there, kept in the level's saved data;
 * and the growing stopping once the crew is gone.
 */
public final class HoardGrowing implements FabricClientGameTest {

	/** Ticks per block for the test, against five minutes in play. */
	private static final int FAST = 40;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "illager-miners-justfatlard", session -> {
			session.onServer(server -> picks());

			BoundingBox[] box = new BoundingBox[1];
			List<BlockPos>[] cells = new List[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				// Nobody for the crew to fight, so it stays home and works.
				session.player().setGameMode(GameType.CREATIVE);
				// Astride the deepslate line, its cells one row below it and two above, so ore grows on
				// both sides of it and each side is held to its own ore.
				BlockPos here = session.player().blockPosition();
				BlockPos corner = new BlockPos(here.getX() - 4, -2, here.getZ() + 12);
				RoomKind kind = RoomKind.HOARD;
				box[0] = new BoundingBox(corner.getX(), corner.getY(), corner.getZ(),
					corner.getX() + kind.width - 1, corner.getY() + kind.height - 1, corner.getZ() + kind.depth - 1);
				MinerRoom room = new MinerRoom(kind, 1, box[0], Direction.NORTH);
				room.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
					RandomSource.create(20261211L), box[0], ChunkPos.containing(corner), corner);
				cells[0] = room.hoardCells();
				check(cells[0].size() == 72, "a hoard room has " + cells[0].size() + " cells");
				for (BlockPos cell : cells[0]) check(box[0].isInside(cell), "a hoard cell " + cell + " is outside its room");
			});
			// Found in worldgen, kept at the end of the server's tick.
			session.waitTicks(2);

			int was = Hoards.useInterval(FAST);
			try {
				Map<BlockPos, BlockState> before = new HashMap<>();
				int[] grown = new int[1];
				session.onServer(server -> {
					ServerLevel level = server.overworld();
					Hoards.Hoard hoard = Hoards.at(level, box[0].getCenter());
					check(hoard != null, "the hoard room at " + box[0] + " was never kept: " + Hoards.all(level).size() + " known");
					check(hoard.cells().equals(cells[0]), "the hoard was kept with other cells than its room's");
					check(Hoards.running(level, hoard), "a hoard with its crew at home is not running");
					long ore = cells[0].stream().filter(c -> HoardOre.of(level.getBlockState(c).getBlock()) != null).count();
					check(ore >= 1 && ore <= Hoards.STARTING_ORE, "a new hoard has " + ore + " ore in it");
					// Something of a player's in every third free cell, which the hoard must leave alone.
					for (int i = 0; i < cells[0].size(); i += 3) {
						BlockPos cell = cells[0].get(i);
						if (HoardOre.of(level.getBlockState(cell).getBlock()) == null) {
							level.setBlock(cell, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
						}
					}
					snapshot(level, box[0].inflatedBy(2), before);
					grown[0] = hoard.grown();
				});

				// Long enough for a dozen blocks at the test's rate.
				session.waitTicks(FAST * 15);
				session.onServer(server -> {
					ServerLevel level = server.overworld();
					Hoards.Hoard hoard = Hoards.at(level, box[0].getCenter());
					Set<BlockPos> allowed = new HashSet<>(cells[0]);
					List<BlockPos> changed = changed(level, before);
					List<String> stray = new ArrayList<>();
					List<String> wrong = new ArrayList<>();
					for (BlockPos pos : changed) {
						BlockState prior = before.get(pos);
						Block now = level.getBlockState(pos).getBlock();
						HoardOre ore = HoardOre.of(now);
						String what = pos.toShortString() + " " + prior.getBlock() + " -> " + now;
						if (!allowed.contains(pos) || ore == null) {
							stray.add(what);
						} else if (now != (pos.getY() < 0 ? ore.deep : ore.plain)
								|| !(prior.isAir() || Hoards.ROCK.contains(prior.getBlock()))) {
							// The wrong side of the deepslate line, or over something not air or bare rock.
							wrong.add(what);
						}
					}
					check(stray.isEmpty(), "the hoard changed blocks outside its cells: " + stray);
					check(wrong.isEmpty(), "the hoard grew the wrong ore, or over something it should not: " + wrong);
					check(changed.stream().anyMatch(p -> p.getY() < 0) && changed.stream().anyMatch(p -> p.getY() >= 0),
						"the hoard grew on one side of the deepslate line only, so the other went unchecked: " + changed);
					check(changed.size() >= 5, "a crewed hoard grew " + changed.size() + " blocks in " + FAST * 15
						+ " ticks at one per " + FAST + ", " + hoard.grown() + " counted");
					check(hoard.grown() - grown[0] == changed.size(),
						"the hoard counts " + (hoard.grown() - grown[0]) + " grown, the world shows " + changed.size());

					// Kept as the save keeps it.
					Hoards.Hoard saved = Hoards.roundTrip(level).stream()
						.filter(h -> h.box().equals(box[0])).findFirst().orElse(null);
					check(saved != null && saved.cells().equals(hoard.cells()) && saved.grown() == hoard.grown(),
						"the hoard did not come back from its save the same");

					// Its foreman gone, the diggers down tools and the hoard stops.
					List<Mob> crew = level.getEntitiesOfClass(Mob.class,
						AABB.of(box[0]).inflate(Digger.FOREMAN_RANGE * 2, Digger.FOREMAN_RANGE_UP * 2, Digger.FOREMAN_RANGE * 2),
						mob -> mob instanceof Miner);
					check(crew.stream().anyMatch(mob -> mob instanceof Foreman), "a hoard's crew has no foreman: " + crew);
					for (Mob mob : crew) {
						if (mob instanceof Foreman) mob.discard();
						if (mob instanceof Digger digger) digger.lookForForemanAgain();
					}
					check(!Hoards.running(level, hoard), "a hoard whose foreman is gone is still running");

					// The crew gone, and nobody else's either.
					for (Mob mob : level.getEntitiesOfClass(Mob.class,
							AABB.of(box[0]).inflate(Hoards.CREW_RANGE + 4), mob -> mob instanceof Miner)) {
						mob.discard();
					}
					before.clear();
					snapshot(level, box[0].inflatedBy(2), before);
					grown[0] = hoard.grown();
				});

				session.waitTicks(FAST * 10);
				session.onServer(server -> {
					ServerLevel level = server.overworld();
					Hoards.Hoard hoard = Hoards.at(level, box[0].getCenter());
					check(!Hoards.running(level, hoard), "a hoard with no crew is still running");
					List<BlockPos> changed = changed(level, before);
					check(changed.isEmpty() && hoard.grown() == grown[0],
						"a hoard with its crew dead kept growing: " + changed.size() + " blocks, "
							+ (hoard.grown() - grown[0]) + " counted");
				});
			} finally {
				Hoards.useInterval(was);
			}
		});
	}

	/**
	 * The weighted pick, many times over on a fixed seed: every ore turns up, emerald more than any
	 * other, diamond less than any other, and deepslate's own ore below the line.
	 */
	private static void picks() {
		RandomSource random = RandomSource.create(1993L);
		Map<HoardOre, Integer> counts = new EnumMap<>(HoardOre.class);
		int draws = 20000;
		for (int i = 0; i < draws; i++) {
			Block block = Hoards.pick(random, false);
			HoardOre ore = HoardOre.of(block);
			check(ore != null && block == ore.plain, "the pick above the deepslate line gave " + block);
			counts.merge(ore, 1, Integer::sum);
		}
		check(counts.size() == HoardOre.values().length, "only these ores came up in " + draws + " picks: " + counts);
		int emeralds = counts.get(HoardOre.EMERALD);
		int diamonds = counts.get(HoardOre.DIAMOND);
		for (HoardOre ore : HoardOre.values()) {
			if (ore != HoardOre.EMERALD) {
				check(emeralds > counts.get(ore), "emerald is not the commonest ore in a hoard: " + counts);
			}
			if (ore != HoardOre.DIAMOND) {
				check(diamonds < counts.get(ore), "diamond is not the rarest ore in a hoard: " + counts);
			}
		}
		for (int i = 0; i < 2000; i++) {
			Block block = Hoards.pick(random, true);
			HoardOre ore = HoardOre.of(block);
			check(ore != null && block == ore.deep, "the pick below the deepslate line gave " + block);
		}
	}

	private static void snapshot(ServerLevel level, BoundingBox area, Map<BlockPos, BlockState> into) {
		for (BlockPos pos : BlockPos.betweenClosed(area.minX(), area.minY(), area.minZ(), area.maxX(), area.maxY(), area.maxZ())) {
			into.put(pos.immutable(), level.getBlockState(pos));
		}
	}

	private static List<BlockPos> changed(ServerLevel level, Map<BlockPos, BlockState> before) {
		List<BlockPos> changed = new ArrayList<>();
		before.forEach((pos, state) -> {
			if (level.getBlockState(pos) != state) changed.add(pos);
		});
		return changed;
	}
}
