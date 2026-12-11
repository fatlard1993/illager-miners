package justfatlard.illager_miners.mixin;

import justfatlard.illager_miners.worldgen.MinerRooms;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftStructure;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives a mineshaft its miners' rooms once vanilla has laid out its corridors, and before it moves the
 * whole thing down to its depth, so each room goes down with the corridor it opens off.
 */
@Mixin(MineshaftStructure.class)
public class MineshaftStructureMixin {

	@Shadow
	@Final
	private MineshaftStructure.Type type;

	@Inject(method = "generatePiecesAndAdjust", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/levelgen/structure/structures/MineshaftPieces$MineShaftRoom;addChildren(Lnet/minecraft/world/level/levelgen/structure/StructurePiece;Lnet/minecraft/world/level/levelgen/structure/pieces/StructurePiecesBuilder;Lnet/minecraft/util/RandomSource;)V",
		shift = At.Shift.AFTER))
	private void illagerMiners$attachRooms(StructurePiecesBuilder builder, Structure.GenerationContext context,
			CallbackInfoReturnable<Integer> cir) {
		// Badlands mineshafts are lifted up to the surface, where a dug-out room would sit in the open.
		if (type != MineshaftStructure.Type.NORMAL) return;
		MinerRooms.attach(builder, ((StructurePiecesBuilderAccessor) builder).illagerMiners$pieces(),
			context.seed(), context.chunkPos());
	}
}
