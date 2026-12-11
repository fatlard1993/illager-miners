package justfatlard.illager_miners.mixin;

import java.util.List;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The pieces a structure has laid out so far, which the builder only lets you add to. */
@Mixin(StructurePiecesBuilder.class)
public interface StructurePiecesBuilderAccessor {

	@Accessor("pieces")
	List<StructurePiece> illagerMiners$pieces();
}
