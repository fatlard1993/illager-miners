package justfatlard.illager_miners.miner;

import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The rank and file of a dig: a vindicator who traded the axe for a pickaxe or a shovel, stone or
 * copper, and carries a lantern. As tough as any vindicator, and it hits as hard with its tool as a
 * vindicator does with its axe.
 *
 * <p>When it has nobody to fight it works: walks up to a face of rock or ore, swings at it a while,
 * rests, and moves on ({@link MiningRoutineGoal}). It never breaks a block, at work or in a fight.
 * It works only with a foreman alive within {@link #FOREMAN_RANGE}; without one it wanders.
 *
 * <p>Fed a poisonous potato, it is {@link Dazed} for good: it works with
 * no foreman, piles ore up in the rooms round it, and goes for a player only once it has seen them
 * break ore, or been hit.
 */
public class Digger extends Vindicator implements Miner {

	/** How long a digger remembers a target it cannot see, in ticks. */
	public static final int PATIENCE = 300;

	/** How near a foreman has to be, across, for a digger to work; and up or down. */
	public static final int FOREMAN_RANGE = 32;
	public static final int FOREMAN_RANGE_UP = 12;
	/** How often a digger looks round for its foreman, in ticks. */
	private static final int FOREMAN_LOOK = 40;

	private boolean quiet;
	private long lastAlarm = Long.MIN_VALUE / 2;
	private boolean dazed;
	/** The one player a dazed digger has seen breaking ore, and is after; null for nobody. */
	private @Nullable UUID grudge;
	/** Ticks a dazed digger has worked toward its next lump of ore, and that lump's share of the interval in percent. */
	private int piling;
	private int pileSpread = 100;
	private long foremanLooked = Long.MIN_VALUE / 2;
	private boolean foremanNear;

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

	/** Heard from off down the tunnels while it works ({@link DistantDig}), and piling ore up while dazed. */
	@Override
	public void tick() {
		super.tick();
		if (!(level() instanceof ServerLevel level)) return;
		if (atWork()) DistantDig.tick(level, this, role());
		if (dazed) Dazed.tick(level, this);
	}

	/** Whether it works: dazed, or with a foreman near. */
	public boolean atWork() {
		return dazed || foremanNear();
	}

	/** Whether a living foreman is within {@link #FOREMAN_RANGE}, looked at every couple of seconds. */
	public boolean foremanNear() {
		long now = level().getGameTime();
		if (now - foremanLooked >= FOREMAN_LOOK || now < foremanLooked) {
			foremanLooked = now;
			foremanNear = !level().getEntitiesOfClass(Foreman.class,
				getBoundingBox().inflate(FOREMAN_RANGE, FOREMAN_RANGE_UP, FOREMAN_RANGE), Foreman::isAlive).isEmpty();
		}
		return foremanNear;
	}

	/** Forgets what it last saw of its foreman, so the next question looks again: for a test. */
	public void lookForForemanAgain() {
		foremanLooked = Long.MIN_VALUE / 2;
	}

	public boolean dazed() {
		return dazed;
	}

	/** The potato taken: dazed from now on, kept for good, and done with whatever fight it was in. */
	public void daze() {
		dazed = true;
		grudge = null;
		setPersistenceRequired();
		setTarget(null);
		setAggressive(false);
		Dazed.show(this);
	}

	/** Seen breaking ore: a dazed digger goes for {@code player}. */
	public void caught(Player player) {
		if (!dazed || getTarget() != null) return;
		grudge = player.getUUID();
		setTarget(player);
	}

	int piling() {
		return piling;
	}

	void piling(int ticks, int spread) {
		piling = ticks;
		pileSpread = spread;
	}

	int pileSpread() {
		return pileSpread;
	}

	/** A poisonous potato, fed by hand, foreman or no foreman. */
	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (!held.is(Items.POISONOUS_POTATO) || dazed) return super.mobInteract(player, hand);
		if (!(level() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
		held.consume(1, player);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.HOSTILE, 1.0F, 0.8F);
		daze();
		return InteractionResult.SUCCESS_SERVER;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (!dazed) return;
		output.putBoolean("Dazed", true);
		output.putInt("Piling", piling);
		output.putInt("PileSpread", pileSpread);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		dazed = input.getBooleanOr("Dazed", false);
		piling = input.getIntOr("Piling", 0);
		pileSpread = input.getIntOr("PileSpread", 100);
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

	/**
	 * A dazed digger takes nobody it is not after: the player it saw breaking ore, or whoever hit it.
	 * Everyone else its eyes fall on, players, villagers and golems alike, it lets be.
	 */
	@Override
	public void setTarget(@Nullable LivingEntity target) {
		if (dazed) {
			if (target == null) {
				grudge = null;
			} else if (!target.getUUID().equals(grudge) && target != getLastHurtByMob()) {
				return;
			}
		}
		LivingEntity before = getTarget();
		super.setTarget(target);
		if (quiet || before != null || target == null) return;
		if (level().getGameTime() - lastAlarm < MinerCrew.ALARM_COOLDOWN) return;
		lastAlarm = level().getGameTime();
		MinerCrew.spotted(this, role(), target);
	}

	@Override
	public void hearAlarm(LivingEntity target) {
		if (dazed || getTarget() != null || !canAttack(target)) return;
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
