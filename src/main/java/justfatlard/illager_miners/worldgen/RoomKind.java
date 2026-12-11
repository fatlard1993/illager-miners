package justfatlard.illager_miners.worldgen;

import justfatlard.illager_miners.IllagerMiners;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

/**
 * The rooms a crew digs off a mineshaft corridor. Each is a box {@link #width} along the corridor,
 * {@link #depth} back from it and {@link #height} tall, walls, floor and ceiling included, entered
 * through a gap three blocks wide in the middle of the wall that faces the corridor.
 */
public enum RoomKind {
	/** Where the crew sleeps and eats: bedrolls round a campfire, a crafting table, the camp chest. */
	CAMP("camp", 9, 9, 5, 45, "chests/dig_camp"),
	/** Where the ore goes: a track with a loaded ore cart on it, piles of ore waiting to be sorted. */
	DEPOT("depot", 11, 9, 6, 35, "chests/ore_cart"),
	/** Where the foreman runs the mine from, with the bell, and the vault behind it where the pay is kept. */
	OFFICE("office", 9, 11, 6, 20, "chests/foremans_vault"),
	/**
	 * Where the crew piles what it digs: bare rock walls and heaps of ore that keep growing while the
	 * crew is alive and the mine is running ({@code Hoards}). No chest: the ore is the treasure.
	 */
	HOARD("hoard", 9, 9, 5, 15, null);

	public final String id;
	public final int width;
	public final int depth;
	public final int height;
	/** How often this kind comes up, against the others. */
	public final int weight;
	/** The table its chest (or ore cart) carries, unrolled; null for a room with no chest. */
	public final @Nullable ResourceKey<LootTable> loot;

	RoomKind(String id, int width, int depth, int height, int weight, @Nullable String loot) {
		this.id = id;
		this.width = width;
		this.depth = depth;
		this.height = height;
		this.weight = weight;
		this.loot = loot == null ? null : ResourceKey.create(Registries.LOOT_TABLE, IllagerMiners.id(loot));
	}

	/** A kind a mineshaft has at most one of: the foreman runs one office, and the crew keeps one hoard. */
	public boolean onePerMine() {
		return this == OFFICE || this == HOARD;
	}

	public static RoomKind byId(String id) {
		for (RoomKind kind : values()) {
			if (kind.id.equals(id)) return kind;
		}
		return CAMP;
	}
}
