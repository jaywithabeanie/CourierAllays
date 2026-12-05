package com.jaywithabeanie.courierallays.mixin;

import com.jaywithabeanie.courierallays.CourierBrain;
import com.jaywithabeanie.courierallays.CourierHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Note blocks reach allays as vibrations. For couriers we take over: only a note block played by the courier's own
 * player links it (permanently), instead of the vanilla 30-second "liked note block".
 */
@Mixin(targets = "net.minecraft.world.entity.animal.allay.Allay$VibrationUser")
public abstract class AllayVibrationUserMixin {
	@Shadow
	@Final
	Allay this$0;

	@Inject(method = "onReceiveVibration", at = @At("HEAD"), cancellable = true)
	private void courierAllays$onNoteBlock(
		ServerLevel level, BlockPos pos, Holder<GameEvent> event, @Nullable Entity sourceEntity, @Nullable Entity projectileOwner,
		float receivingDistance, CallbackInfo ci
	) {
		Allay allay = this$0;
		if (!event.is(GameEvent.NOTE_BLOCK_PLAY) || !CourierBrain.isCourier(allay)) {
			return;
		}
		CourierBrain courier = ((CourierHolder) allay).courierAllays$getCourier();
		if (courier.hearNoteBlock(allay, pos, sourceEntity)) {
			level.playSound(null, allay, SoundEvents.ALLAY_ITEM_GIVEN, SoundSource.NEUTRAL, 1.0F, 1.2F);
		}
		ci.cancel();
	}
}
