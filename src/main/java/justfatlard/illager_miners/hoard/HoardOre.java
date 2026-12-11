package justfatlard.illager_miners.hoard;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * What grows in a hoard, and how often, out of {@link #TOTAL}. The crew is illagers, and illagers are
 * after emeralds: emerald ore is the commonest thing in a hoard, nearly a third of it. The rest is what
 * a mine turns up, rarer as it gets better, down to diamond at one in a hundred.
 */
public enum HoardOre {
	EMERALD(30, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE),
	COAL(18, Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE),
	COPPER(16, Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE),
	IRON(14, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE),
	REDSTONE(8, Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE),
	LAPIS(7, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE),
	GOLD(6, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE),
	DIAMOND(1, Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE);

	public static final int TOTAL;

	static {
		int total = 0;
		for (HoardOre ore : values()) total += ore.weight;
		TOTAL = total;
	}

	public final int weight;
	public final Block plain;
	public final Block deep;

	HoardOre(int weight, Block plain, Block deep) {
		this.weight = weight;
		this.plain = plain;
		this.deep = deep;
	}

	/** Which ore this block is, either kind; null for anything else. */
	public static HoardOre of(Block block) {
		for (HoardOre ore : values()) {
			if (ore.plain == block || ore.deep == block) return ore;
		}
		return null;
	}
}
