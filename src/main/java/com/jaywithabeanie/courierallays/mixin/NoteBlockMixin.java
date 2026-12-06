package com.jaywithabeanie.courierallays.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla only plays a note block with air above it. A courier's drop-off copper chest sits on top of its note block,
 * so a copper chest is allowed too: the note block still plays, and a courier can still be linked to it.
 */
@Mixin(NoteBlock.class)
public abstract class NoteBlockMixin {
	@ModifyExpressionValue(
		method = "playNote",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;isAir()Z")
	)
	private boolean courierAllays$playUnderCopperChest(boolean isAir, @Nullable Entity source, BlockState state, Level level, BlockPos pos) {
		return isAir || level.getBlockState(pos.above()).is(BlockTags.COPPER_CHESTS);
	}
}
