package com.jaywithabeanie.courierallays.mixin;

import com.jaywithabeanie.courierallays.Storage;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla only plays a note block with air above it. A courier's drop-off container (a chest, barrel or shulker box)
 * sits on top of its note block, so storage containers are allowed too: the note block still plays, and a courier can
 * still be linked to it.
 */
@Mixin(NoteBlock.class)
public abstract class NoteBlockMixin {
	@ModifyExpressionValue(
		method = "playNote",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;isAir()Z")
	)
	private boolean courierAllays$playUnderStorage(boolean isAir, @Nullable Entity source, BlockState state, Level level, BlockPos pos) {
		return isAir || Storage.isStorage(level.getBlockEntity(pos.above()));
	}
}
