package justfatlard.illager_miners.gametest;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import justfatlard.illager_miners.miner.Digger;
import justfatlard.illager_miners.miner.MinerRole;
import justfatlard.illager_miners.miner.MiningRoutineGoal;
import justfatlard.illager_miners.miner.Miners;
import justfatlard.pandorical.api.EntityRegistration;
import justfatlard.pandorical.entitykind.EntityKinds;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/**
 * Each miner as the readme describes it: built on the right illager, holding its kit, dressed in its
 * own skin and hard hat on a Pandorical client and sent as the plain illager to a vanilla one; in a
 * fight as strong as that plain illager and no stronger (the foreman in four points of armour, at a
 * vindicator's size and with no boss bar), its tool hitting as hard as a vindicator's axe, and
 * nothing worth farming in its drops; the
 * alarm reaching the crew, the foreman's bell lighting them up; and a digger left alone working a
 * wall, swinging at it again and again, without a block of it ever changing, nor any when it is
 * walled in away from somebody it is after. A digger with no foreman, and one fed a poisonous potato,
 * are {@link DazedCrew}'s.
 */
public final class MinerBehaviour implements FabricClientGameTest {

	private static final String MOD_ID = "illager-miners-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			Map<MinerRole, UUID> spawned = new EnumMap<>(MinerRole.class);
			BlockPos[] stage = new BlockPos[1];
			UUID[] measure = new UUID[1];
			UUID[] fighting = new UUID[1];

			session.onServer(server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				BlockPos here = player.blockPosition();
				stage[0] = here.offset(0, 40, 0);
				floor(level, stage[0], 12);

				int slot = 0;
				for (MinerRole role : MinerRole.values()) {
					BlockPos at = stage[0].offset(-4 + slot * 4, 1, 6);
					slot++;
					Mob mob = Miners.spawn(level, role, at, level.getRandom(), EntitySpawnReason.STRUCTURE);
					check(mob != null, role + " did not spawn");
					mob.setNoAi(true);
					spawned.put(role, mob.getUUID());

					check(mob.getType() == Miners.type(role), role + " spawned as " + mob.getType());
					check(role == MinerRole.LOOKOUT ? mob instanceof Pillager : mob instanceof Vindicator,
						role + " is not built on its illager: " + mob.getClass().getSuperclass());
					check(mob.isPersistenceRequired(), role + " placed by a room would despawn");
					kit(mob, role);

					// A vanilla client reads a word, not a missing translation key.
					check(mob.getName().getContents() instanceof TranslatableContents translatable
						&& role.fallbackName.equals(translatable.getFallback()),
						role + " has no plain name for a vanilla client: " + mob.getName());

					// Pandorical draws it on its illager, in its skin and hat model, and a vanilla
					// client is sent the illager.
					EntityRegistration registration = EntityKinds.of(mob.getType());
					check(registration != null, role + " is not registered with Pandorical");
					check(registration.getBase() == Miners.base(role), role + " stands on " + registration.getBase());
					check(role.skin().equals(registration.getTexture()), role + " wears " + registration.getTexture());
					check(role.model().equals(registration.getModel()), role + " is modelled as " + registration.getModel());
					check(registration.hasVanillaFallback(), role + " is invisible to vanilla clients");

					ClientboundAddEntityPacket add = new ClientboundAddEntityPacket(mob.getId(), mob.getUUID(),
						mob.getX(), mob.getY(), mob.getZ(), 0F, 0F, mob.getType(), 0, Vec3.ZERO, 0);
					EntityKinds.understood(player.getUUID(), false);
					try {
						check(EntityKinds.mayShow(mob, player), "a vanilla client was refused a " + role);
						check(EntityKinds.forPlayer(add, player).getType() == Miners.base(role),
							"a vanilla client was sent " + EntityKinds.forPlayer(add, player).getType() + " for a " + role);
					} finally {
						EntityKinds.understood(player.getUUID(), true);
					}

					Item egg = Miners.egg(role);
					check(SpawnEggItem.spawnsEntity(new ItemStack(egg), Miners.type(role)), role + "'s egg hatches something else");

					// And hatches, used on the floor as a player uses one.
					BlockPos ground = stage[0].offset(-4 + (slot - 1) * 4, 0, -6);
					ItemStack held = new ItemStack(egg);
					player.setItemInHand(InteractionHand.MAIN_HAND, held);
					InteractionResult used = held.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
						new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false)));
					List<? extends Mob> hatched = level.getEntities(Miners.type(role), new AABB(ground.above()).inflate(1.5), each -> true);
					check(!hatched.isEmpty(), role + "'s egg used on the floor hatched nothing: " + used);
					hatched.forEach(Entity::discard);
					player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				}

				Mob foreman = (Mob) level.getEntity(spawned.get(MinerRole.FOREMAN));
				check(foreman.getScale() == 1F, "the foreman is scale " + foreman.getScale());

				// As tough as the plain illager each is built on, no tougher: its health, armour,
				// footing, speed and how far it follows, read against one the game made itself. The foreman alone wears
				// a bit of armour, four points of it.
				Mob vindicator = EntityTypes.VINDICATOR.create(level, EntitySpawnReason.STRUCTURE);
				Mob pillager = EntityTypes.PILLAGER.create(level, EntitySpawnReason.STRUCTURE);
				for (MinerRole role : MinerRole.values()) {
					Mob miner = (Mob) level.getEntity(spawned.get(role));
					Mob plain = role == MinerRole.LOOKOUT ? pillager : vindicator;
					for (var attribute : List.of(Attributes.MAX_HEALTH, Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS,
							Attributes.KNOCKBACK_RESISTANCE, Attributes.MOVEMENT_SPEED, Attributes.FOLLOW_RANGE)) {
						double mine = miner.getAttributeBaseValue(attribute);
						double theirs = role == MinerRole.FOREMAN && attribute == Attributes.ARMOR
							? 4.0 : plain.getAttributeBaseValue(attribute);
						check(mine == theirs, "the " + role + " has " + mine + " " + attribute.getRegisteredName()
							+ " against a " + plain.getType().getDescriptionId() + "'s " + theirs);
					}
				}
				vindicator.discard();
				pillager.discard();

				// Diggers are handed pickaxes and shovels both, never anything better than copper.
				Set<Item> handed = new HashSet<>();
				for (int i = 0; i < 64; i++) {
					Mob digger = Miners.DIGGER.create(level, EntitySpawnReason.STRUCTURE);
					digger.finalizeSpawn(level, level.getCurrentDifficultyAt(here), EntitySpawnReason.STRUCTURE, null);
					kit(digger, MinerRole.DIGGER);
					handed.add(digger.getMainHandItem().getItem());
					digger.discard();
				}
				check(handed.stream().anyMatch(item -> new ItemStack(item).is(ItemTags.PICKAXES))
					&& handed.stream().anyMatch(item -> new ItemStack(item).is(ItemTags.SHOVELS)),
					"64 diggers were handed only " + handed);

				// A plain vindicator as the game spawns one, iron axe and all, to measure a blow against.
				Mob axe = EntityTypes.VINDICATOR.create(level, EntitySpawnReason.STRUCTURE);
				axe.snapTo(stage[0].getX() + 0.5, stage[0].getY() + 1, stage[0].getZ() - 4.5, 0F, 0F);
				axe.finalizeSpawn(level, level.getCurrentDifficultyAt(here), EntitySpawnReason.STRUCTURE, null);
				axe.setNoAi(true);
				level.addFreshEntity(axe);
				measure[0] = axe.getUUID();
			});

			// A digger's pick or shovel and the foreman's diamond pickaxe hit about as hard as a
			// vindicator's axe, read once the game has put each held tool's modifiers on.
			session.waitTicks(20);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				Mob axe = (Mob) level.getEntity(measure[0]);
				double vanilla = axe.getAttributeValue(Attributes.ATTACK_DAMAGE);
				check(axe.getMainHandItem().is(Items.IRON_AXE) && vanilla > 5.0,
					"the plain vindicator to measure against holds " + axe.getMainHandItem() + " and hits for " + vanilla);
				for (MinerRole role : List.of(MinerRole.DIGGER, MinerRole.FOREMAN)) {
					Mob miner = (Mob) level.getEntity(spawned.get(role));
					double hit = miner.getAttributeValue(Attributes.ATTACK_DAMAGE);
					check(Math.abs(hit - vanilla) <= 0.5, "the " + role + " with " + miner.getMainHandItem()
						+ " hits for " + hit + " against a vindicator's axe at " + vanilla);
				}
				axe.discard();
			});

			// On this (Pandorical) client each is drawn by its illager's renderer, in its skin, with the
			// hard hat geometry built into the illager model.
			session.waitTicks(20);
			for (MinerRole role : MinerRole.values()) {
				UUID uuid = spawned.get(role);
				String drawn = session.context().computeOnClient(client -> {
					for (Entity each : client.level.entitiesForRendering()) {
						if (!each.getUUID().equals(uuid)) continue;
						var renderer = client.getEntityRenderDispatcher().getRenderer(each);
						if (renderer == null) return "nothing";
						Object state = renderer.createRenderState(each, 0F);
						Object dressed = call(clientModels(), null, "drawn", state);
						if (dressed == null) return renderer.getClass().getSimpleName() + " undressed";
						Object model = call(dressed.getClass(), dressed, "model");
						Object texture = call(dressed.getClass(), dressed, "texture");
						return renderer.getClass().getSimpleName() + " " + (model == null ? "no geometry" : "geometry")
							+ " " + texture;
					}
					return "no " + role + " on the client";
				});
				String renderer = role == MinerRole.LOOKOUT ? "PillagerRenderer" : "VindicatorRenderer";
				check(drawn.equals(renderer + " geometry " + role.skin()), "the client drew the " + role + " as " + drawn);
			}

			// The alarm: a lookout that sees you calls the crew.
			// Set on the player directly: a test world's player may not be allowed commands.
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				player.setGameMode(GameType.SURVIVAL);
				player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 12000, 4, false, false));
				check(player.gameMode() == GameType.SURVIVAL, "the player is in " + player.gameMode());
				Mob lookout = (Mob) level.getEntity(spawned.get(MinerRole.LOOKOUT));
				Mob digger = (Mob) level.getEntity(spawned.get(MinerRole.DIGGER));
				Mob foreman = (Mob) level.getEntity(spawned.get(MinerRole.FOREMAN));
				lookout.setTarget(player);
				check(digger.getTarget() == player, "the digger did not hear the lookout's horn");
				check(foreman.getTarget() == player, "the foreman did not hear the lookout's horn");
				check(!digger.hasEffect(MobEffects.GLOWING), "a horn made the crew glow");

				// The foreman's bell: rung, and the crew lit up.
				BlockPos bell = foreman.blockPosition().above(3);
				level.setBlock(bell.above(), Blocks.STONE.defaultBlockState(), 3);
				level.setBlock(bell, Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.CEILING), 3);
				for (Mob mob : List.of(lookout, digger, foreman)) mob.setTarget(null);
				foreman.setTarget(player);
				check(digger.getTarget() == player, "the digger did not hear the foreman's bell");
				check(digger.hasEffect(MobEffects.GLOWING), "the bell did not light the digger up");
				check(foreman.hasEffect(MobEffects.GLOWING), "the bell did not light the foreman up");
				var ringing = level.getBlockEntity(bell);
				check(ringing instanceof net.minecraft.world.level.block.entity.BellBlockEntity entity && entity.shaking,
					"the foreman did not ring the bell over its head");

				for (Mob mob : List.of(lookout, digger, foreman)) mob.discard();

				// A foreman with its wits about it, after somebody: it shows them no health bar.
				player.connection.teleport(stage[0].getX() + 0.5, stage[0].getY() + 1, stage[0].getZ() - 2.5, 0F, 0F);
				Mob boss = Miners.spawn(level, MinerRole.FOREMAN, stage[0].offset(0, 1, 3), level.getRandom(),
					EntitySpawnReason.STRUCTURE);
				fighting[0] = boss.getUUID();
				boss.setTarget(player);
			});
			session.waitTicks(40);
			int bars = session.context().computeOnClient(client -> {
				try {
					var field = client.gui.hud.getBossOverlay().getClass().getDeclaredField("events");
					field.setAccessible(true);
					return ((Map<?, ?>) field.get(client.gui.hud.getBossOverlay())).size();
				} catch (ReflectiveOperationException e) {
					throw new AssertionError("could not read the client's boss bars", e);
				}
			});
			session.onServer(server -> {
				Entity boss = server.overworld().getEntity(fighting[0]);
				check(boss instanceof Mob mob && mob.getTarget() == session.player(),
					"the foreman lost interest in the player: " + boss);
				boss.discard();
			});
			check(bars == 0, "fighting a foreman shows the player " + bars + " boss bar(s)");

			// Work: a digger with nobody to fight walks up to a wall and swings at it, over and over,
			// and not one block in or around its room changes.
			UUID[] worker = new UUID[1];
			BlockPos[] pit = new BlockPos[1];
			Map<BlockPos, BlockState> before = new java.util.HashMap<>();
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				// Nobody for it to fight: the routine is what a digger does when it is left alone.
				session.player().setGameMode(GameType.CREATIVE);
				level.getGameRules().set(GameRules.MOB_GRIEFING, true, server);
				pit[0] = stage[0].offset(0, 1, -6);
				room(level, pit[0]);
				Mob mob = Miners.spawn(level, MinerRole.DIGGER, pit[0], level.getRandom(), EntitySpawnReason.STRUCTURE);
				worker[0] = mob.getUUID();
				// Its foreman just outside, standing still: a digger works only with one near.
				Mob boss = Miners.spawn(level, MinerRole.FOREMAN, pit[0].offset(5, 0, 0), level.getRandom(), EntitySpawnReason.STRUCTURE);
				boss.setNoAi(true);
				snapshot(level, pit[0], before);
			});
			session.waitTicks(400);
			int[] swung = new int[1];
			String[] working = {"no digger"};
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				Mob mob = (Mob) level.getEntity(worker[0]);
				check(mob != null && mob.isAlive(), "the digger is gone");
				MiningRoutineGoal routine = routine(mob);
				swung[0] = routine.swings();
				working[0] = "at " + mob.blockPosition() + ", target " + mob.getTarget() + ", running "
					+ mob.getGoalSelector().getAvailableGoals().stream().filter(g -> g.isRunning())
						.map(g -> g.getGoal().getClass().getSimpleName()).toList();
				List<String> changed = changes(level, before);
				check(changed.isEmpty(), "a digger at work changed blocks: " + changed);
				mob.discard();
			});
			check(swung[0] >= 6, "a digger left alone by a wall swung " + swung[0] + " times in twenty seconds: " + working[0]);

			// And a digger walled in with somebody to go after, even with mob griefing on, digs nothing:
			// it waits for them where it is.
			UUID[] digger = new UUID[1];
			BlockPos[] cell = new BlockPos[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				session.player().setGameMode(GameType.SURVIVAL);
				cell[0] = stage[0].offset(6, 1, -4);
				cell(level, cell[0]);
				Mob mob = Miners.spawn(level, MinerRole.DIGGER, cell[0], level.getRandom(), EntitySpawnReason.STRUCTURE);
				digger[0] = mob.getUUID();
				mob.setTarget(session.player());
			});
			session.onServer(server -> session.player().connection.teleport(
				cell[0].getX() + 0.5, cell[0].getY(), cell[0].getZ() + 5.5, 0F, 0F));
			session.waitTicks(260);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				int broken = openings(level, cell[0]);
				check(broken == 0, "a digger walled in with its target in reach dug " + broken + " blocks");
				Entity mob = level.getEntity(digger[0]);
				if (mob != null) mob.discard();
			});
		});
	}

	/**
	 * What it holds, and how often that is dropped: now and then a digger's stone or copper tool, and
	 * never the foreman's diamond pickaxe, which would make every office a free one.
	 */
	private static void kit(Mob mob, MinerRole role) {
		ItemStack main = mob.getItemBySlot(EquipmentSlot.MAINHAND);
		ItemStack off = mob.getItemBySlot(EquipmentSlot.OFFHAND);
		float drops = mob.getDropChances().byEquipment(EquipmentSlot.MAINHAND);
		switch (role) {
			case DIGGER -> {
				check(Digger.TOOLS.contains(main.getItem()), "the digger holds " + main);
				check(main.is(ItemTags.PICKAXES) || main.is(ItemTags.SHOVELS), "the digger's " + main + " is not a pick or a shovel");
				check(off.is(Items.LANTERN), "the digger's other hand holds " + off);
				check(drops <= 0.1F, "the digger drops its " + main + " " + drops + " of the time");
			}
			case LOOKOUT -> {
				check(main.is(Items.CROSSBOW), "the lookout holds " + main);
				check(off.is(Items.LANTERN), "the lookout's other hand holds " + off);
			}
			case FOREMAN -> {
				check(main.is(Items.DIAMOND_PICKAXE), "the foreman holds " + main);
				check(drops == 0F, "the foreman drops its " + main + " " + drops + " of the time");
			}
		}
		check(!main.isEnchanted(), role + " spawned with an enchanted " + main);
	}

	/** A stone floor to stand the miners on, up in the air where nothing else is. */
	private static void floor(ServerLevel level, BlockPos centre, int radius) {
		BlockState stone = Blocks.STONE.defaultBlockState();
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-radius, 0, -radius), centre.offset(radius, 0, radius))) {
			level.setBlock(pos, stone, 3);
		}
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-radius, 1, -radius), centre.offset(radius, 6, radius))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
	}

	/**
	 * A five-by-five room walled, floored and roofed in stone, three high inside, with a seam of coal
	 * in one wall: somewhere for a digger to work. {@code feet} is the middle of its floor.
	 */
	private static void room(ServerLevel level, BlockPos feet) {
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 3, 3))) {
			boolean inside = Math.abs(pos.getX() - feet.getX()) < 3 && Math.abs(pos.getZ() - feet.getZ()) < 3
				&& pos.getY() >= feet.getY() && pos.getY() < feet.getY() + 3;
			level.setBlock(pos, inside ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState(), 3);
		}
		level.setBlock(feet.offset(3, 1, 0), Blocks.COAL_ORE.defaultBlockState(), 3);
	}

	/** Every block in and around the room, as it is now. */
	private static void snapshot(ServerLevel level, BlockPos feet, Map<BlockPos, BlockState> into) {
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-4, -2, -4), feet.offset(4, 4, 4))) {
			into.put(pos.immutable(), level.getBlockState(pos));
		}
	}

	/** Where the world no longer matches the snapshot. */
	static List<String> changes(ServerLevel level, Map<BlockPos, BlockState> before) {
		List<String> changed = new java.util.ArrayList<>();
		before.forEach((pos, state) -> {
			BlockState now = level.getBlockState(pos);
			if (now != state) changed.add(pos.toShortString() + " " + state.getBlock() + " -> " + now.getBlock());
		});
		return changed;
	}

	private static MiningRoutineGoal routine(Mob mob) {
		for (var goal : mob.getGoalSelector().getAvailableGoals()) {
			if (goal.getGoal() instanceof MiningRoutineGoal routine) return routine;
		}
		throw new AssertionError("a digger has no mining routine");
	}

	/** A one-by-two hole in solid stone, a block thick all round, with {@code feet} its floor. */
	private static void cell(ServerLevel level, BlockPos feet) {
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, 2, 1))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
		}
		level.setBlock(feet, Blocks.AIR.defaultBlockState(), 3);
		level.setBlock(feet.above(), Blocks.AIR.defaultBlockState(), 3);
	}

	/** How many of the cell's walls are no longer stone. */
	private static int openings(ServerLevel level, BlockPos feet) {
		int open = 0;
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 2, 1))) {
			if (pos.getX() == feet.getX() && pos.getZ() == feet.getZ() && pos.getY() < feet.getY() + 2) continue;
			if (!level.getBlockState(pos).is(Blocks.STONE)) open++;
		}
		return open;
	}

	private static Class<?> clientModels() {
		try {
			return Class.forName("justfatlard.pandorical.client.entitymodel.ClientEntityModels");
		} catch (ClassNotFoundException e) {
			throw new AssertionError("Pandorical has no ClientEntityModels to ask how a miner is drawn", e);
		}
	}

	/** Pandorical's client classes are not on this test's compile path, so they are asked by name. */
	static Object call(Class<?> type, Object on, String method, Object... args) {
		try {
			for (var each : type.getMethods()) {
				if (each.getName().equals(method) && each.getParameterCount() == args.length) {
					each.setAccessible(true);
					return each.invoke(on, args);
				}
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not ask Pandorical's " + type.getSimpleName() + "." + method, e);
		}
		throw new AssertionError("Pandorical's " + type.getSimpleName() + " has no " + method);
	}

	static void check(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
	}

}
