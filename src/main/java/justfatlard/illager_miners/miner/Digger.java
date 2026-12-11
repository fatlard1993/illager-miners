package justfatlard.illager_miners.miner;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jspecify.annotations.Nullable;

/**
 * The rank and file of a dig: a vindicator who traded the axe for a pickaxe or a shovel, stone or
 * copper, and carries a lantern. As tough as any vindicator, and it hits as hard with its tool as a
 * vindicator does with its axe.
 *
 * <p>When it has nobody to fight it works: walks up to a face of rock or ore, swings at it a while,
 * rests, and moves on ({@link MiningRoutineGoal}). It never breaks a block, at work or in a fight.
 */
public class Digger extends Vindicator implements Miner {

	/** How long a digger remembers a target it cannot see, in ticks. */
	public static final int PATIENCE = 300;

	private boolean quiet;
	private long lastAlarm = Long.MIN_VALUE / 2;

	/**
	 * What a digger may be handed, by weight: mostly pickaxes, some shovels, nothing better than
	 * copper, so every one hits within half a point of a vindicator's axe and none is worth killing
	 * it for.
	 */
	public static final List<Item> TOOLS = List.of(
		Items.STONE_PICKAXE, Items.STONE_PICKAXE, Items.STONE_PICKAXE,
		Items.COPPER_PICKAXE, Items.COPPER_PICKAXE,
		Items.STONE_SHOVEL, Items.STONE_SHOVEL,
		Items.COPPER_SHOVEL);

	public Digger(EntityType<? extends Digger> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Vindicator.createAttributes()
			// A vindicator's health, speed and range. A stone or copper pickaxe adds two and a shovel of
			// either two and a half, so a blow lands for thirteen or thirteen and a half at normal
			// difficulty: a vindicator's five and its iron axe's eight.
			.add(Attributes.ATTACK_DAMAGE, 11.0);
	}

	@Override
	public MinerRole role() {
		return MinerRole.DIGGER;
	}

	/** Heard from off down the tunnels while it works: {@link DistantDig}. */
	@Override
	public void tick() {
		super.tick();
		if (level() instanceof ServerLevel level) DistantDig.tick(level, this, role());
	}

	@Override
	protected void registerGoals() {
		super.registerGoals();
		// After the fighting goals and before wandering about: work is what it does when there is
		// nobody to fight and nowhere it has been told to be.
		goalSelector.addGoal(6, new MiningRoutineGoal(this));
		// A digger keeps after somebody it has lost sight of for fifteen seconds, not three: it knows
		// these tunnels, and goes round to where they went.
		for (WrappedGoal goal : targetSelector.getAvailableGoals()) {
			if (goal.getGoal() instanceof TargetGoal target) target.setUnseenMemoryTicks(PATIENCE);
		}
	}

	@Override
	protected void populateDefaultEquipmentSlots(RandomSource random, DifficultyInstance difficulty) {
		setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(TOOLS.get(random.nextInt(TOOLS.size()))));
		setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.LANTERN));
		setDropChance(EquipmentSlot.MAINHAND, 0.1F);
		setDropChance(EquipmentSlot.OFFHAND, 0.25F);
	}

	/** Never enchanted: a stone pickaxe with Sharpness on it is not a fair fight for a child. */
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
