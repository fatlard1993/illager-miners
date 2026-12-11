package justfatlard.illager_miners.miner;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * How the miners raise the alarm.
 *
 * <p>The first miner to see a player calls the rest of the crew within its {@link MinerRole#alarmRadius}:
 * a digger shouts, a lookout blows a horn, and a foreman rings the office bell, after which every
 * miner it called glows for a few seconds, so a child who has just heard a bell go off knows where the
 * trouble is coming from. Called miners do not call again, and a miner will not raise a second alarm
 * for {@link #ALARM_COOLDOWN} ticks, so a crew makes one burst of noise and then gets on with it.
 */
public final class MinerCrew {

	private MinerCrew() {}

	/** Ticks between one miner's alarms. */
	public static final int ALARM_COOLDOWN = 200;
	/** How long a foreman's bell makes the crew glow, in ticks. */
	public static final int BELL_GLOW = 100;
	/** How far a foreman looks for a bell to ring, horizontally and vertically. */
	private static final int BELL_REACH = 6;
	private static final int BELL_REACH_UP = 3;

	/** A miner has just taken a player as its target, with nobody before. */
	public static void spotted(Mob miner, MinerRole role, LivingEntity target) {
		if (!(miner.level() instanceof ServerLevel level)) return;
		if (!(target instanceof Player player) || player.isCreative() || player.isSpectator()) return;

		switch (role) {
			case DIGGER -> level.playSound(null, miner.getX(), miner.getY(), miner.getZ(),
				SoundEvents.VINDICATOR_AMBIENT, SoundSource.HOSTILE, 1.5F, 1.2F);
			case LOOKOUT -> level.playSound(null, miner.getX(), miner.getY(), miner.getZ(),
				SoundEvents.RAID_HORN, SoundSource.HOSTILE, 2.0F, 1.35F);
			case FOREMAN -> ringBell(level, miner);
		}

		List<Mob> called = alert(level, miner, target, role.alarmRadius);
		if (role == MinerRole.FOREMAN) {
			miner.addEffect(new MobEffectInstance(MobEffects.GLOWING, BELL_GLOW, 0, false, false));
			for (Mob mob : called) mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, BELL_GLOW, 0, false, false));
		}
	}

	/** Every miner within {@code radius} that took the target, the caller not counted. */
	public static List<Mob> alert(ServerLevel level, Mob caller, LivingEntity target, int radius) {
		List<Mob> crew = level.getEntitiesOfClass(Mob.class, caller.getBoundingBox().inflate(radius, 8, radius),
			mob -> mob != caller && mob.isAlive() && mob instanceof Miner);
		for (Mob mob : crew) ((Miner) mob).hearAlarm(target);
		return crew.stream().filter(mob -> mob.getTarget() == target).toList();
	}

	/** The bell nearest the foreman swings and rings; with no bell to hand, the sound alone does. */
	private static void ringBell(ServerLevel level, Mob foreman) {
		BlockPos bell = nearestBell(level, foreman.blockPosition());
		if (bell != null && level.getBlockState(bell).getBlock() instanceof BellBlock block
				&& block.attemptToRing(foreman, level, bell, null)) {
			return;
		}
		level.playSound(null, foreman.getX(), foreman.getY(), foreman.getZ(),
			SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 2.0F, 1.0F);
	}

	/** Only blocks in loaded chunks are looked at, so ringing never loads one. */
	private static @Nullable BlockPos nearestBell(ServerLevel level, BlockPos from) {
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-BELL_REACH, -BELL_REACH_UP, -BELL_REACH),
				from.offset(BELL_REACH, BELL_REACH_UP, BELL_REACH))) {
			if (!level.hasChunkAt(pos)) continue;
			BlockState state = level.getBlockState(pos);
			if (!state.is(Blocks.BELL)) continue;
			double distance = pos.distSqr(from);
			if (distance < bestDistance) {
				bestDistance = distance;
				best = pos.immutable();
			}
		}
		return best;
	}

	/** The name a vanilla client reads, which has no translation for the miner's own key. */
	public static Component typeName(Mob miner, MinerRole role) {
		return Component.translatableWithFallback(miner.getType().getDescriptionId(), role.fallbackName);
	}
}
