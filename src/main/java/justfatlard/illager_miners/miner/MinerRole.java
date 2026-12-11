package justfatlard.illager_miners.miner;

import justfatlard.illager_miners.IllagerMiners;
import net.minecraft.resources.Identifier;

/**
 * The three kinds of miner, and what each answers to when it is the first to see somebody.
 */
public enum MinerRole {
	/** A vindicator with a pickaxe, who works the rock face when it is not fighting you. */
	DIGGER("digger", "Illager Digger", 10),
	/** A pillager with a crossbow and a lantern, who sounds a horn when it sees you. */
	LOOKOUT("lookout", "Illager Lookout", 24),
	/** Runs the dig: a vindicator with a diamond pickaxe, who rings the bell and calls everyone in. */
	FOREMAN("foreman", "Illager Foreman", 32);

	public final String id;
	/** The English name, for clients that have no translation for it (every vanilla one). */
	public final String fallbackName;
	/** How far, in blocks, this miner's alarm reaches the rest of the crew. */
	public final int alarmRadius;

	MinerRole(String id, String fallbackName, int alarmRadius) {
		this.id = id;
		this.fallbackName = fallbackName;
		this.alarmRadius = alarmRadius;
	}

	public Identifier typeId() {
		return IllagerMiners.id(id);
	}

	/** Its skin, drawn by {@code generate_textures.py} over vanilla's own illager. */
	public Identifier skin() {
		return IllagerMiners.id("textures/entity/miner/" + id + ".png");
	}

	/** Its hard hat and lamp, as Pandorical entity model geometry over the illager's own. */
	public Identifier model() {
		return IllagerMiners.id(id);
	}

	public Identifier eggId() {
		return IllagerMiners.id(id + "_spawn_egg");
	}
}
