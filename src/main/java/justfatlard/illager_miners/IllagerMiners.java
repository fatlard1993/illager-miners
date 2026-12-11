package justfatlard.illager_miners;

import justfatlard.illager_miners.hoard.Hoards;
import justfatlard.illager_miners.miner.Miners;
import justfatlard.illager_miners.worldgen.MinerRooms;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Illagers who have gone underground: three kinds of miner, and the rooms they dig off the side of
 * an abandoned mineshaft's corridors to camp in, sort ore in, keep their pay in and pile their hoard in.
 */
public class IllagerMiners implements ModInitializer {

	public static final String MOD_ID = "illager-miners-justfatlard";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		Miners.register();
		MinerRooms.register();
		Hoards.register();
	}
}
