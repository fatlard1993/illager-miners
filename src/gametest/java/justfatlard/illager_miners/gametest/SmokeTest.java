package justfatlard.illager_miners.gametest;

import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/**
 * This mod loads, its mixin into the mineshaft binds, and a world comes up with it installed.
 *
 * <p>{@link MinerBehaviour} holds the miners to the readme, {@link RoomPlacing} the rooms.
 */
public final class SmokeTest implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "illager-miners-justfatlard");
	}
}
