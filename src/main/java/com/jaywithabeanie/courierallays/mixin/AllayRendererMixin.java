package com.jaywithabeanie.courierallays.mixin;

import com.jaywithabeanie.courierallays.CourierHolder;
import net.minecraft.client.model.animal.allay.AllayModel;
import net.minecraft.client.renderer.entity.AllayRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.AllayRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Right after being handed an item, a courier holds that item up instead of its bundle. */
@Mixin(AllayRenderer.class)
public abstract class AllayRendererMixin extends MobRenderer<Allay, AllayRenderState, AllayModel> {
	private AllayRendererMixin(EntityRendererProvider.Context context, AllayModel model, float shadow) {
		super(context, model, shadow);
	}

	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/animal/allay/Allay;Lnet/minecraft/client/renderer/entity/state/AllayRenderState;F)V",
		at = @At("TAIL")
	)
	private void courierAllays$showHandedItem(Allay allay, AllayRenderState state, float partialTicks, CallbackInfo ci) {
		ItemStack shown = ((CourierHolder) allay).courierAllays$getShownItem();
		if (shown.isEmpty()) {
			return;
		}
		if (allay.getMainArm() == HumanoidArm.RIGHT) {
			itemModelResolver.updateForLiving(state.rightHandItemState, shown, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, allay);
			state.rightHandItemStack = shown.copy();
		} else {
			itemModelResolver.updateForLiving(state.leftHandItemState, shown, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, allay);
			state.leftHandItemStack = shown.copy();
		}
	}
}
