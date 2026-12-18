package justfatlard.illager_miners.gametest;

import static justfatlard.illager_miners.gametest.MinerBehaviour.check;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import justfatlard.illager_miners.miner.DistantDig;
import justfatlard.illager_miners.miner.MinerRole;
import justfatlard.illager_miners.miner.Miners;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * A crew at work heard from down the tunnels, as the readme has it: a player thirty blocks off,
 * through solid rock, is sent the sounds of it, faint and from the crew's way; a player seventy
 * blocks off hears nothing though the crew is still loaded and working; and a crew with nobody left
 * alive in it is heard by nobody.
 */
public final class DigAmbience implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "illager-miners-justfatlard", session -> {
			BlockPos[] crew = new BlockPos[1];
			List<UUID> miners = new ArrayList<>();
			List<ClientboundSoundPacket> heard = java.util.Collections.synchronizedList(new ArrayList<>());

			session.onServer(server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				player.setGameMode(GameType.CREATIVE);
				crew[0] = player.blockPosition().offset(200, 60, 0);
				room(level, crew[0]);
				// Kept loaded and ticking whoever is near, so that hearing nothing from afar is down to
				// the distance and not to a crew that has stopped.
				force(level, crew[0], true);
				pad(level, crew[0].offset(30, -1, 0));
				pad(level, crew[0].offset(70, -1, 0));
				for (MinerRole role : List.of(MinerRole.DIGGER, MinerRole.LOOKOUT, MinerRole.FOREMAN)) {
					Mob mob = Miners.spawn(level, role, crew[0], level.getRandom(), EntitySpawnReason.STRUCTURE);
					check(mob != null, role + " did not spawn");
					miners.add(mob.getUUID());
				}
				DistantDig.reset();
				DistantDig.watch((to, packet) -> {
					if (to == session.player()) heard.add(packet);
				});
				stand(player, crew[0].offset(30, 0, 0));
			});

			// Thirty blocks off, walled away from it: the crew is heard, now and then, from its way.
			session.waitTicks(400);
			List<ClientboundSoundPacket> near = List.copyOf(heard);
			int[] ticked = new int[1];
			session.onServer(server -> {
				check(near.size() >= 2, "thirty blocks from a working crew, a player was sent " + near.size()
					+ " sounds of it in twenty seconds");
				Vec3 ear = session.player().getEyePosition();
				Vec3 way = Vec3.atCenterOf(crew[0]).subtract(ear).normalize();
				for (ClientboundSoundPacket packet : near) {
					check(packet.getSource() == SoundSource.AMBIENT, "a dig sound came as " + packet.getSource());
					check(packet.getVolume() > 0F && packet.getVolume() < 1F, "a dig sound at volume " + packet.getVolume());
					Vec3 from = new Vec3(packet.getX(), packet.getY(), packet.getZ()).subtract(ear);
					check(from.normalize().dot(way) > 0.9, "a dig sound came from " + from + ", not the crew's way " + way);
				}
				ticked[0] = server.overworld().getEntity(miners.get(0)).tickCount;
				heard.clear();
				stand(session.player(), crew[0].offset(70, 0, 0));
			});

			// Seventy blocks off, past earshot: nothing, though the crew is still there and still ticking.
			session.waitTicks(400);
			session.onServer(server -> {
				Entity digger = server.overworld().getEntity(miners.get(0));
				check(digger != null && digger.tickCount - ticked[0] >= 300,
					"the crew stopped ticking with the player seventy blocks off, so this proves nothing");
				check(heard.isEmpty(), "seventy blocks from the crew, a player was sent " + heard.size() + " sounds of it");
				stand(session.player(), crew[0].offset(30, 0, 0));
			});
			session.waitTicks(20);

			// Back in earshot, the crew killed with every crew due to be heard at once: silence.
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				DistantDig.reset();
				heard.clear();
				for (UUID uuid : miners) {
					Entity mob = level.getEntity(uuid);
					if (mob != null) mob.kill(level);
				}
			});
			session.waitTicks(100);
			session.onServer(server -> {
				DistantDig.watch(null);
				force(server.overworld(), crew[0], false);
				check(heard.isEmpty(), "a crew with nobody alive in it sent " + heard.size() + " sounds");
			});
		});
	}

	/** A stone box, three high and five across inside, with a seam of coal for the digger. */
	private static void room(ServerLevel level, BlockPos feet) {
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 3, 3))) {
			boolean inside = Math.abs(pos.getX() - feet.getX()) < 3 && Math.abs(pos.getZ() - feet.getZ()) < 3
				&& pos.getY() >= feet.getY() && pos.getY() < feet.getY() + 3;
			level.setBlock(pos, inside ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState(), 3);
		}
		level.setBlock(feet.offset(3, 1, 0), Blocks.COAL_ORE.defaultBlockState(), 3);
	}

	/** The chunk the crew is in and those round it. */
	private static void force(ServerLevel level, BlockPos at, boolean forced) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) level.setChunkForced((at.getX() >> 4) + dx, (at.getZ() >> 4) + dz, forced);
		}
	}

	private static void pad(ServerLevel level, BlockPos centre) {
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-1, 0, -1), centre.offset(1, 0, 1))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
		}
	}

	private static void stand(ServerPlayer player, BlockPos feet) {
		player.connection.teleport(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, 0F, 0F);
	}
}
