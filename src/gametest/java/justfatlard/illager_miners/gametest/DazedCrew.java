package justfatlard.illager_miners.gametest;

import static justfatlard.illager_miners.gametest.MinerBehaviour.check;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import justfatlard.illager_miners.hoard.HoardOre;
import justfatlard.illager_miners.miner.Dazed;
import justfatlard.illager_miners.miner.Digger;
import justfatlard.illager_miners.miner.MinerRole;
import justfatlard.illager_miners.miner.MiningRoutineGoal;
import justfatlard.illager_miners.miner.Miners;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * A digger and its foreman, as the readme has it: with no foreman near a digger puts its tools down
 * and wanders; fed a poisonous potato, even with its foreman beside it, it is dazed from then on, kept that way through a save, works with no foreman,
 * piles ore up in the room round it, lets a player it can see be, and goes for them the moment it
 * sees them break ore, though not for breaking plain rock.
 */
public final class DazedCrew implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "illager-miners-justfatlard", session -> {
			BlockPos[] feet = new BlockPos[1];
			UUID[] worker = new UUID[1];
			UUID[] boss = new UUID[1];

			// A roofed stone room, seven across inside, up above the player out of the sky; a digger in
			// it with nobody to fight and no foreman anywhere near.
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				player.setGameMode(GameType.CREATIVE);
				feet[0] = player.blockPosition().offset(0, 30, 24);
				room(level, feet[0]);
				Mob digger = Miners.spawn(level, MinerRole.DIGGER, feet[0], level.getRandom(), EntitySpawnReason.STRUCTURE);
				worker[0] = digger.getUUID();
			});
			session.waitTicks(300);

			session.onServer(server -> {
				ServerLevel level = server.overworld();
				Digger digger = (Digger) level.getEntity(worker[0]);
				check(!digger.atWork(), "a digger with no foreman near is at work");
				check(routine(digger).swings() == 0, "a digger with no foreman swung " + routine(digger).swings() + " times");

				// The foreman comes; standing still in a corner, so it is only there to be seen.
				Mob foreman = Miners.spawn(level, MinerRole.FOREMAN, feet[0].offset(3, 0, 3), level.getRandom(), EntitySpawnReason.STRUCTURE);
				foreman.setNoAi(true);
				boss[0] = foreman.getUUID();
				digger.lookForForemanAgain();
				check(digger.atWork(), "a digger with its foreman beside it is not at work");

				// With the foreman watching it eats the potato all the same.
				ServerPlayer player = session.player();
				player.setGameMode(GameType.SURVIVAL);
				player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 20 * 60, 4, false, false));
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.POISONOUS_POTATO, 2));
				InteractionResult fed = digger.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
				check(digger.dazed(), "a digger would not eat a poisonous potato: " + fed);
				check(player.getMainHandItem().getCount() == 1, "feeding a digger did not use the potato up");

				// And with the foreman gone, dazed, it keeps working.
				foreman.discard();
				digger.lookForForemanAgain();
				check(!digger.foremanNear(), "a digger still sees a foreman that is gone");
				check(digger.atWork(), "a dazed digger with no foreman is not at work");
				check(digger.getTarget() == null, "a dazed digger is still after " + digger.getTarget());
				check(digger.hasEffect(MobEffects.NAUSEA), "a dazed digger shows nothing of it");
				check(digger.isPersistenceRequired(), "a dazed digger could despawn");

				// Through a save, dazed it stays.
				TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
				digger.saveWithoutId(out);
				Mob copy = Miners.DIGGER.create(level, EntitySpawnReason.LOAD);
				copy.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), out.buildResult()));
				check(copy instanceof Digger again && again.dazed(), "a dazed digger came back from its save undazed");
				copy.discard();

				// In the room with it, in plain sight, a player in survival is let be.
				player.connection.teleport(feet[0].getX() - 1.5, feet[0].getY(), feet[0].getZ() + 0.5, 0F, 0F);
			});

			int was = Dazed.useInterval(40);
			try {
				session.waitTicks(400);
				session.onServer(server -> {
					ServerLevel level = server.overworld();
					Digger digger = (Digger) level.getEntity(worker[0]);
					ServerPlayer player = session.player();
					check(digger.hasLineOfSight(player), "the player is out of the dazed digger's sight, so this proves nothing");
					check(digger.getTarget() == null, "a dazed digger went for a player in sight who had broken nothing: "
						+ digger.getTarget());
					check(routine(digger).swings() > 0, "a dazed digger with no foreman did not work");

					// Ore piled up in the room: on the floor or a heap, against a wall or a heap, never in a
					// doorway between two, and nowhere outside.
					List<BlockPos> ore = new ArrayList<>();
					for (BlockPos pos : BlockPos.betweenClosed(feet[0].offset(-5, -2, -5), feet[0].offset(5, 5, 5))) {
						if (HoardOre.of(level.getBlockState(pos).getBlock()) != null) ore.add(pos.immutable());
					}
					check(ore.size() >= 3, "a dazed digger piled " + ore.size() + " lumps of ore in twenty seconds at one per 40 ticks");
					for (BlockPos pos : ore) {
						check(inside(feet[0], pos), "a dazed digger piled ore outside its room, at " + pos.toShortString());
						check(level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP),
							"ore piled on nothing at " + pos.toShortString());
					}

					// Breaking plain rock where it can see is nothing to it.
					BlockPos rock = feet[0].offset(-4, 1, 0);
					level.setBlock(rock, Blocks.STONE.defaultBlockState(), 3);
					player.gameMode.destroyBlock(rock);
					check(digger.getTarget() == null, "a dazed digger went for a player who broke plain rock");

					// Breaking ore where it can see is another thing.
					BlockPos seam = feet[0].offset(-4, 0, 1);
					level.setBlock(seam, Blocks.COAL_ORE.defaultBlockState(), 3);
					player.gameMode.destroyBlock(seam);
					check(digger.getTarget() == player, "a dazed digger saw a player break ore and went for "
						+ digger.getTarget());
					digger.discard();
				});
			} finally {
				Dazed.useInterval(was);
			}
		});
	}

	/** Seven across and three high inside, walled, floored and roofed in stone; {@code feet} the middle of its floor. */
	private static void room(ServerLevel level, BlockPos feet) {
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-5, -1, -5), feet.offset(5, 3, 5))) {
			level.setBlock(pos, inside(feet, pos) ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState(), 3);
		}
	}

	private static boolean inside(BlockPos feet, BlockPos pos) {
		return Math.abs(pos.getX() - feet.getX()) <= 3 && Math.abs(pos.getZ() - feet.getZ()) <= 3
			&& pos.getY() >= feet.getY() && pos.getY() < feet.getY() + 3;
	}

	private static MiningRoutineGoal routine(Mob mob) {
		for (var goal : mob.getGoalSelector().getAvailableGoals()) {
			if (goal.getGoal() instanceof MiningRoutineGoal routine) return routine;
		}
		throw new AssertionError("a digger has no mining routine");
	}
}
