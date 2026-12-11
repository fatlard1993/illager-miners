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
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jspecify.annotations.Nullable;

/**
 * Keeps watch over a dig: a pillager with a crossbow in one hand and a lantern in the other. The
 * first to see you blows a horn that calls every miner within two dozen blocks, which is the warning
 * as much as the threat: hear the horn, and the crew is coming.
 *
 * <p>It keeps the crossbow rather than taking up a tool: a pillager has no way to fight but a
 * crossbow, so with a pickaxe it would only follow you about.
 */
public class Lookout extends Pillager implements Miner {

	private boolean quiet;
	private long lastAlarm = Long.MIN_VALUE / 2;

	public Lookout(EntityType<? extends Lookout> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		// A pillager's, health, speed and range alike; it shoots the same plain crossbow.
		return Pillager.createAttributes();
	}

	@Override
	public MinerRole role() {
		return MinerRole.LOOKOUT;
	}

	/** Heard from off down the tunnels while it works: {@link DistantDig}. */
	@Override
	public void tick() {
		super.tick();
		if (level() instanceof ServerLevel level) DistantDig.tick(level, this, role());
	}

	@Override
	protected void populateDefaultEquipmentSlots(RandomSource random, DifficultyInstance difficulty) {
		setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.LANTERN));
		setDropChance(EquipmentSlot.OFFHAND, 0.25F);
	}

	/** A plain crossbow, always: no Multishot or Piercing out of the dark. */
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
