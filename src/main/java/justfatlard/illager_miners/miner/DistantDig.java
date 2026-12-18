package justfatlard.illager_miners.miner;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A crew at work, heard from off down the tunnels before it is seen: now and then a murmur of
 * illager voices, the strike of a pick on stone, a slide of spoil or the rattle of a cart.
 *
 * <p>Heard by a player within {@link #REACH} blocks of a working miner who is not already in the
 * thick of it: farther than {@link #CLOSE}, or nearer with the miner out of sight. Each sound goes to
 * that player alone, from the crew's direction, quieter the farther off the crew is; rock does not
 * muffle it, so a crew on the other side of a wall is heard through it. A crew is heard once every
 * {@link #MIN_GAP} to {@link #MAX_GAP} ticks, whichever of its miners is due first: the schedule is
 * kept per 32-block cell of the world, so a crew counts once, not once per miner.
 *
 * <p>A crew is heard through its diggers at work ({@code Digger.atWork}: with a foreman near, or
 * dazed), alive, thinking ({@code noAi} miners are only scenery) and not in a fight, which makes
 * noise enough of its own; a crew with no foreman, its diggers wandering, is quiet. Each digger looks
 * once a second, from its own tick: nothing scans for crews.
 */
public final class DistantDig {

	private DistantDig() {}

	/** Farthest a crew is heard from, in blocks. */
	public static final double REACH = 48.0;
	/** Nearer than this, with the miner in view, the crew is right there and heard for itself. */
	public static final double CLOSE = 12.0;
	/** Ticks between one crew's sounds: three to eight seconds. */
	static final int MIN_GAP = 60;
	static final int MAX_GAP = 160;
	/** The sounds are put this far from the listener, toward the crew: in earshot, and pointing the way. */
	private static final double PLACED = 6.0;
	private static final int CELL_BITS = 5;

	/** When each crew, by level and cell, may next be heard. */
	private static final Map<ResourceKey<Level>, Map<Long, Long>> NEXT = new HashMap<>();
	private static @Nullable BiConsumer<ServerPlayer, ClientboundSoundPacket> watcher;

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> NEXT.clear());
	}

	/** One miner's tick. */
	public static void tick(ServerLevel level, Mob miner, MinerRole role) {
		if ((miner.tickCount + miner.getId()) % 20 != 0) return;
		if (!miner.isAlive() || miner.isNoAi() || miner.getTarget() != null) return;
		BlockPos at = miner.blockPosition();
		long cell = BlockPos.asLong(at.getX() >> CELL_BITS, at.getY() >> CELL_BITS, at.getZ() >> CELL_BITS);
		Map<Long, Long> crews = NEXT.computeIfAbsent(level.dimension(), key -> new HashMap<>());
		long now = level.getGameTime();
		Long due = crews.get(cell);
		if (due != null && now < due) return;
		RandomSource random = miner.getRandom();
		crews.put(cell, now + MIN_GAP + random.nextInt(MAX_GAP - MIN_GAP + 1));
		if (crews.size() > 512) crews.values().removeIf(time -> time < now);

		Sound sound = pick(level, role, at, random);
		Vec3 from = miner.getEyePosition();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) continue;
			double distance = player.getEyePosition().distanceTo(from);
			if (distance > REACH) continue;
			if (distance <= CLOSE && player.hasLineOfSight(miner)) continue;
			Vec3 ear = player.getEyePosition();
			Vec3 placed = distance <= PLACED ? from : ear.add(from.subtract(ear).normalize().scale(PLACED));
			double far = Math.max(0.0, Math.min(1.0, (distance - CLOSE) / (REACH - CLOSE)));
			float volume = (float) (sound.volume * (1.0 - 0.7 * far));
			ClientboundSoundPacket packet = new ClientboundSoundPacket(sound.event, SoundSource.AMBIENT,
				placed.x, placed.y, placed.z, volume, sound.pitch, random.nextLong());
			player.connection.send(packet);
			if (watcher != null) watcher.accept(player, packet);
		}
	}

	private record Sound(Holder<SoundEvent> event, float volume, float pitch) {}

	/** Voices most of the time, the pick nearly as often, and now and then the rock or a cart. */
	private static Sound pick(ServerLevel level, MinerRole role, BlockPos at, RandomSource random) {
		BlockSoundSet rock = (at.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState().getSounds(level);
		int roll = random.nextInt(100);
		if (roll < 35) {
			SoundEvent voice = role == MinerRole.LOOKOUT ? SoundEvents.PILLAGER_AMBIENT : SoundEvents.VINDICATOR_AMBIENT;
			return new Sound(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(voice), 0.45F, 0.7F + random.nextFloat() * 0.15F);
		}
		if (roll < 80 && rock.hitSound().isPresent()) {
			return new Sound(rock.hitSound().get(), 0.6F, 0.75F + random.nextFloat() * 0.2F);
		}
		if (roll < 95) {
			BlockSoundSet spoil = random.nextBoolean() ? rock : Blocks.GRAVEL.defaultBlockState().getSounds(level);
			if (spoil.breakSound().isPresent()) return new Sound(spoil.breakSound().get(), 0.5F, 0.7F + random.nextFloat() * 0.2F);
		}
		return new Sound(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.MINECART_RIDING), 0.3F, 0.8F);
	}

	/** For a test: every sound sent, and to whom. Null to stop. */
	public static void watch(@Nullable BiConsumer<ServerPlayer, ClientboundSoundPacket> watching) {
		watcher = watching;
	}

	/** For a test: every crew due at once. */
	public static void reset() {
		NEXT.clear();
	}
}
