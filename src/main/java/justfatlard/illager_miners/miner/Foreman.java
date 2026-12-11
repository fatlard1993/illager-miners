package justfatlard.illager_miners.miner;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jspecify.annotations.Nullable;

/**
 * Runs a dig from the office: a vindicator with the only diamond pickaxe in the mine. It rings the
 * office bell when it sees you, which calls the whole crew and lights them up for a few seconds.
 *
 * <p>In a fight it is a vindicator in a bit of armour: a vindicator's health and speed, and a
 * pickaxe that hits as hard as a vindicator's axe, thirteen at normal difficulty.
 */
public class Foreman extends Vindicator implements Miner {

	private boolean quiet;
	private long lastAlarm = Long.MIN_VALUE / 2;

	public Foreman(EntityType<? extends Foreman> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Vindicator.createAttributes()
			// A vindicator's health, speed and range, with a bit of armour on. A diamond pickaxe adds four,
			// so a blow lands for thirteen, as a vindicator's axe does.
			.add(Attributes.ATTACK_DAMAGE, 9.0)
			.add(Attributes.ARMOR, 4.0);
	}

	@Override
	public MinerRole role() {
		return MinerRole.FOREMAN;
	}

	/** Heard from off down the tunnels while it works: {@link DistantDig}. */
	@Override
	public void tick() {
		super.tick();
		if (level() instanceof ServerLevel level) DistantDig.tick(level, this, role());
	}

	@Override
	protected void populateDefaultEquipmentSlots(RandomSource random, DifficultyInstance difficulty) {
		setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_PICKAXE));
		// What marks it out from the crew, and never a free diamond pickaxe for killing it.
		setDropChance(EquipmentSlot.MAINHAND, 0.0F);
	}

	@Override
	protected void populateDefaultEquipmentEnchantments(ServerLevelAccessor level, RandomSource random, DifficultyInstance difficulty) {
	}

	@Override
	public void setTarget(@Nullable LivingEntity target) {
		LivingEntity before = getTarget();
		super.setTarget(target);
		if (quiet || before != null || target == null) return;
		if (level().getGameTime() - lastAlarm < MinerCrew.ALARM_COOLDOWN) return;
		lastAlarm = level().getGameTime();
		MinerCrew.spotted(this, role(), target);
	}

	@Override
	public void hearAlarm(LivingEntity target) {
		if (getTarget() != null || !canAttack(target)) return;
		quiet = true;
		try {
			setTarget(target);
		} finally {
			quiet = false;
		}
	}

	@Override
	public boolean canJoinRaid() {
		return false;
	}

	@Override
	public boolean canJoinPatrol() {
		return false;
	}

	@Override
	public void applyRaidBuffs(ServerLevel level, int wave, boolean isCaptain) {
	}

	@Override
	protected Component getTypeName() {
		return MinerCrew.typeName(this, role());
	}
}
