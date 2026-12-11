package justfatlard.illager_miners.gametest;

import java.util.ArrayList;
import java.util.List;
import justfatlard.illager_miners.hoard.Hoards;
import justfatlard.illager_miners.miner.Miner;
import justfatlard.illager_miners.miner.MinerRole;
import justfatlard.illager_miners.miner.Miners;
import justfatlard.illager_miners.worldgen.MinerRoom;
import justfatlard.illager_miners.worldgen.RoomKind;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/**
 * The pictures for the readme: the three miners side by side, a dig camp seen from its doorway, a
 * foreman in his office under the bell, and a hoard some hours into its growing. The rooms go in
 * through {@link MinerRoom}, the piece the mineshaft places, so what is photographed is what a player
 * walks into.
 */
public final class Showcase implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		// Only a picture comes of this, so without -Ppictures its world is not built at all.
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			Pictures.stage(context, server, Pictures.MORNING);

			BlockPos origin = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			int x = origin.getX();
			int y = origin.getY();
			int z = origin.getZ();

			// The crew, on a strip of stone in the open, facing the camera.
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				for (BlockPos pos : BlockPos.betweenClosed(x - 4, y - 1, z + 4, x + 4, y - 1, z + 8)) {
					level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
				}
				int slot = 0;
				for (MinerRole role : new MinerRole[] {MinerRole.LOOKOUT, MinerRole.FOREMAN, MinerRole.DIGGER}) {
					Mob mob = Miners.spawn(level, role, new BlockPos(x - 2 + slot * 2, y, z + 6), level.getRandom(),
						EntitySpawnReason.STRUCTURE);
					slot++;
					pose(mob, 180F);
				}
			});
			Pictures.look(server, new Vec3(x + 0.5, y - 0.4, z + 1.0), new Vec3(x + 0.5, y + 1.2, z + 6.5));
			Pictures.shoot(context, connection, "crew");

			// A camp and an office side by side above the ground and a hoard behind them, each entered
			// from the south.
			int roomY = y + 20;
			BoundingBox camp = room(server, RoomKind.CAMP, new BlockPos(x - 30, roomY, z - 30));
			BoundingBox office = room(server, RoomKind.OFFICE, new BlockPos(x + 30, roomY, z - 30));
			// Bedded on rock, as underground, so the gravel in its floor has something to rest on.
			server.runOnServer(s -> {
				for (BlockPos pos : BlockPos.betweenClosed(x - 5, roomY - 1, z - 61, x + 5, roomY - 1, z - 51)) {
					s.overworld().setBlock(pos, Blocks.DEEPSLATE.defaultBlockState(), 3);
				}
			});
			BoundingBox hoard = room(server, RoomKind.HOARD, new BlockPos(x - 4, roomY, z - 60));
			grown(server, hoard, 40);
			context.waitTicks(40);

			Pictures.look(server, new Vec3(camp.minX() + 4.5, roomY + 0.6, camp.maxZ() + 1.5),
				new Vec3(camp.minX() + 4.5, roomY + 1.5, camp.minZ() + 3.0));
			Pictures.shoot(context, connection, "camp");

			Pictures.look(server, new Vec3(office.minX() + 4.5, roomY + 1.0, office.maxZ() + 1.5),
				new Vec3(office.minX() + 4.5, roomY + 2.0, office.maxZ() - 5.0));
			Pictures.shoot(context, connection, "office");

			// The lookout to one side of the way in, so the heaps behind it are in the picture.
			server.runOnServer(s -> {
				for (Mob mob : s.overworld().getEntitiesOfClass(Mob.class, net.minecraft.world.phys.AABB.of(hoard),
						mob -> mob instanceof Miner miner && miner.role() == MinerRole.LOOKOUT)) {
					mob.snapTo(hoard.minX() + 1.5, roomY + 1, hoard.maxZ() - 1.5, 0F, 0F);
					pose(mob, 0F);
				}
			});
			Pictures.look(server, new Vec3(hoard.minX() + 4.5, roomY + 0.7, hoard.maxZ() + 2.0),
				new Vec3(hoard.minX() + 4.5, roomY + 1.2, hoard.minZ() + 1.5));
			Pictures.shoot(context, connection, "hoard");
		}
	}

	/** One room, facing north so its way in is on the south side, through the piece worldgen uses. */
	private static BoundingBox room(TestServerContext server, RoomKind kind, BlockPos corner) {
		BoundingBox box = new BoundingBox(corner.getX(), corner.getY(), corner.getZ(),
			corner.getX() + kind.width - 1, corner.getY() + kind.height - 1, corner.getZ() + kind.depth - 1);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			MinerRoom room = new MinerRoom(kind, 1, box, Direction.NORTH);
			room.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
				RandomSource.create(1993L), box, ChunkPos.containing(corner), corner);
			for (Mob mob : level.getEntitiesOfClass(Mob.class, net.minecraft.world.phys.AABB.of(box))) pose(mob, 0F);
		});
		return box;
	}

	/**
	 * The hoard as a crew leaves it after a few hours: {@code lumps} more blocks of ore in its own
	 * cells, picked as {@link Hoards} picks them and only where it would grow them, into air or bare
	 * rock. Seeded, so the picture comes out the same each time.
	 */
	private static void grown(TestServerContext server, BoundingBox box, int lumps) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			List<BlockPos> cells = new ArrayList<>(new MinerRoom(RoomKind.HOARD, 1, box, Direction.NORTH).hoardCells());
			RandomSource random = RandomSource.create(1993L);
			int placed = 0;
			while (placed < lumps && !cells.isEmpty()) {
				BlockPos cell = cells.remove(random.nextInt(cells.size()));
				BlockState state = level.getBlockState(cell);
				if (!state.isAir() && !Hoards.ROCK.contains(state.getBlock())) continue;
				level.setBlock(cell, Hoards.pick(random, cell.getY() < 0).defaultBlockState(), 3);
				placed++;
			}
		});
	}

	/** Stood still, looking toward the way in. */
	private static void pose(Mob mob, float yaw) {
		mob.setNoAi(true);
		mob.setYRot(yaw);
		mob.setYHeadRot(yaw);
		mob.setYBodyRot(yaw);
	}
}
