package justfatlard.illager_miners.miner;

import net.minecraft.world.entity.LivingEntity;

/**
 * What the three kinds of miner share, so one can call the others whatever they are built on.
 */
public interface Miner {

	MinerRole role();

	/**
	 * Told by another miner that somebody is here: take them as a target if there is nobody already,
	 * without raising the alarm again, so one sighting is one alarm and not a chain of them.
	 */
	void hearAlarm(LivingEntity target);
}
