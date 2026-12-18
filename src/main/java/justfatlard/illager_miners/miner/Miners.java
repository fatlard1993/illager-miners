package justfatlard.illager_miners.miner;

import java.util.EnumMap;
import java.util.Map;
import justfatlard.illager_miners.IllagerMiners;
import justfatlard.pandorical.api.EntityRegistration;
import justfatlard.pandorical.api.ItemRegistration;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jspecify.annotations.Nullable;

/**
 * The miners as the game knows them: an entity type and a spawn egg for each {@link MinerRole}, and
 * how Pandorical draws them.
 *
 * <p>Each is a real entity type built on a vanilla illager - the digger and the foreman on the
 * vindicator, the lookout on the pillager - and adds no synced data, so a Pandorical client stands
 * the vanilla mob in for it and dresses it in the miner's skin and hard hat, and a vanilla client is
 * sent the plain vindicator or pillager, holding the same pickaxe, crossbow and lantern.
 */
public final class Miners {

	private Miners() {}

	public static final EntityType<Digger> DIGGER = FabricEntityType.Builder.createMob(Digger::new,
			MobCategory.MONSTER, mob -> mob.defaultAttributes(Digger::createAttributes))
		.sized(EntityTypes.VINDICATOR.getWidth(), EntityTypes.VINDICATOR.getHeight())
		.eyeHeight(EntityTypes.VINDICATOR.getDimensions().eyeHeight())
		.clientTrackingRange(EntityTypes.VINDICATOR.clientTrackingRange())
		.build(key(MinerRole.DIGGER));

	public static final EntityType<Lookout> LOOKOUT = FabricEntityType.Builder.createMob(Lookout::new,
			MobCategory.MONSTER, mob -> mob.defaultAttributes(Lookout::createAttributes))
		.sized(EntityTypes.PILLAGER.getWidth(), EntityTypes.PILLAGER.getHeight())
		.eyeHeight(EntityTypes.PILLAGER.getDimensions().eyeHeight())
		.clientTrackingRange(EntityTypes.PILLAGER.clientTrackingRange())
		.build(key(MinerRole.LOOKOUT));

	public static final EntityType<Foreman> FOREMAN = FabricEntityType.Builder.createMob(Foreman::new,
			MobCategory.MONSTER, mob -> mob.defaultAttributes(Foreman::createAttributes))
		.sized(EntityTypes.VINDICATOR.getWidth(), EntityTypes.VINDICATOR.getHeight())
		.eyeHeight(EntityTypes.VINDICATOR.getDimensions().eyeHeight())
		.clientTrackingRange(EntityTypes.VINDICATOR.clientTrackingRange())
		.build(key(MinerRole.FOREMAN));

	private static final Map<MinerRole, Item> EGGS = new EnumMap<>(MinerRole.class);

	static {
		for (MinerRole role : MinerRole.values()) {
			EGGS.put(role, new SpawnEggItem(new Item.Properties()
				.setId(ResourceKey.create(Registries.ITEM, role.eggId()))
				.spawns(type(role))));
		}
	}

	private static ResourceKey<EntityType<?>> key(MinerRole role) {
		return ResourceKey.create(Registries.ENTITY_TYPE, role.typeId());
	}

	public static EntityType<? extends Mob> type(MinerRole role) {
		return switch (role) {
			case DIGGER -> DIGGER;
			case LOOKOUT -> LOOKOUT;
			case FOREMAN -> FOREMAN;
		};
	}

	public static Item egg(MinerRole role) {
		return EGGS.get(role);
	}

	/** The vanilla illager each is drawn on, and sent as to a client without Pandorical. */
	public static EntityType<?> base(MinerRole role) {
		return role == MinerRole.LOOKOUT ? EntityTypes.PILLAGER : EntityTypes.VINDICATOR;
	}

	public static void register() {
		for (MinerRole role : MinerRole.values()) {
			Registry.register(BuiltInRegistries.ENTITY_TYPE, role.typeId(), type(role));
			Registry.register(BuiltInRegistries.ITEM, role.eggId(), egg(role));

			PandoricalApi.content().registerEntity(type(role), new EntityRegistration()
				.base(base(role))
				.model(role.model())
				.texture(role.skin())
				.vanillaFallback());
			PandoricalApi.content().registerItem(role.eggId().toString(), new ItemRegistration());
		}
		// The skins, the hard hat models and the spawn egg pictures, for the client to draw.
		PandoricalApi.content().registerModAssets(IllagerMiners.MOD_ID);

		DistantDig.register();
		Dazed.register();

		// Together, among the overworld monsters, where the tab keeps "Illager" alphabetical.
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output ->
			output.insertAfter(Items.HUSK_SPAWN_EGG, egg(MinerRole.DIGGER), egg(MinerRole.FOREMAN), egg(MinerRole.LOOKOUT)));
	}

	/**
	 * One miner, finished before it is handed to the world: during worldgen the chunk takes its copy
	 * of an entity the moment it is added, so anything set afterwards is set on nothing. Persistent,
	 * so a camp far from anybody keeps its crew until somebody comes to clear it, and a cleared camp
	 * stays cleared.
	 */
	public static @Nullable Mob spawn(ServerLevelAccessor level, MinerRole role, BlockPos pos, RandomSource random,
			EntitySpawnReason reason) {
		Mob mob = type(role).create(level.getLevel(), reason);
		if (mob == null) return null;
		mob.snapTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, random.nextFloat() * 360.0F, 0.0F);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), reason, null);
		mob.setPersistenceRequired();
		level.addFreshEntityWithPassengers(mob);
		return mob;
	}
}
