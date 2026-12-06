package com.jaywithabeanie.courierallays.mixin;

import com.jaywithabeanie.courierallays.CourierBrain;
import com.jaywithabeanie.courierallays.CourierHolder;
import com.jaywithabeanie.courierallays.TripPlanner;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Allay.class)
public abstract class AllayMixin implements CourierHolder, ContainerUser {
	@Unique
	private static final String HOME_KEY = "courier_allays:home";
	@Unique
	private static final String ORDERS_KEY = "courier_allays:orders";

	@Unique
	private static final EntityDataAccessor<ItemStack> COURIER_ALLAYS$SHOWN_ITEM =
		SynchedEntityData.defineId(Allay.class, EntityDataSerializers.ITEM_STACK);

	@Unique
	private final CourierBrain courierAllays$courier = new CourierBrain();

	@Override
	public CourierBrain courierAllays$getCourier() {
		return courierAllays$courier;
	}

	@Override
	public ItemStack courierAllays$getShownItem() {
		return ((Allay) (Object) this).getEntityData().get(COURIER_ALLAYS$SHOWN_ITEM);
	}

	@Override
	public void courierAllays$setShownItem(ItemStack stack) {
		((Allay) (Object) this).getEntityData().set(COURIER_ALLAYS$SHOWN_ITEM, stack);
	}

	@Inject(method = "defineSynchedData", at = @At("TAIL"))
	private void courierAllays$defineShownItem(SynchedEntityData.Builder entityData, CallbackInfo ci) {
		entityData.define(COURIER_ALLAYS$SHOWN_ITEM, ItemStack.EMPTY);
	}

	/** Like the copper golem: a courier opens containers, and vanilla keeps them open while this returns true. */
	@Override
	public boolean hasContainerOpen(ContainerOpenersCounter container, BlockPos blockPos) {
		return courierAllays$courier.hasContainerOpen(((Allay) (Object) this).level(), blockPos);
	}

	@Override
	public double getContainerInteractionRange() {
		return CourierBrain.CONTAINER_INTERACTION_RANGE;
	}

	/** Run the courier logic before the vanilla brain. */
	@Inject(method = "customServerAiStep", at = @At("HEAD"))
	private void courierAllays$tickCourier(ServerLevel level, CallbackInfo ci) {
		courierAllays$courier.tick(level, (Allay) (Object) this);
	}

	/** While the courier is active, the vanilla brain doesn't run. */
	@WrapWithCondition(
		method = "customServerAiStep",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/Brain;tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V")
	)
	private boolean courierAllays$skipBrain(Brain<?> brain, ServerLevel level, LivingEntity body) {
		return !courierAllays$courier.isActive();
	}

	/** Only empty bundles turn an allay into a courier. */
	@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
	private void courierAllays$onlyEmptyBundles(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		Allay self = (Allay) (Object) this;
		ItemStack offered = player.getItemInHand(hand);
		if (self.getMainHandItem().isEmpty()
			&& offered.is(ItemTags.BUNDLES)
			&& !offered.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).isEmpty()) {
			cir.setReturnValue(InteractionResult.PASS);
		}
	}

	/**
	 * Handing a courier an item orders more of it. Dancing allays still duplicate with amethyst shards first. The
	 * client can't see the orders, so it predicts success for anything a bundle can hold (to swing the arm).
	 */
	@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
	private void courierAllays$takeOrder(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		Allay self = (Allay) (Object) this;
		ItemStack offered = player.getItemInHand(hand);
		if (!CourierBrain.isCourier(self) || offered.isEmpty() || (self.isDancing() && offered.is(ItemTags.DUPLICATES_ALLAYS))) {
			return;
		}
		if (self.level().isClientSide()) {
			if (TripPlanner.unitsPerItem(offered) > 0) {
				cir.setReturnValue(InteractionResult.SUCCESS);
			}
		} else if (courierAllays$courier.offer(self, player, offered) == CourierBrain.Offer.TAKEN) {
			cir.setReturnValue(InteractionResult.SUCCESS);
		}
	}

	/** Couriers collect items with their own logic, never with the vanilla "matching item" pickup. */
	@Inject(method = "wantsToPickUp", at = @At("HEAD"), cancellable = true)
	private void courierAllays$noVanillaPickup(ServerLevel level, ItemStack itemStack, CallbackInfoReturnable<Boolean> cir) {
		if (CourierBrain.isCourier((Allay) (Object) this)) {
			cir.setReturnValue(false);
		}
	}

	/**
	 * Vanilla only re-syncs an allay's held item when the item type changes. For bundles, also sync when the contents
	 * change, so players see the courier's bundle fill up and empty.
	 */
	@Inject(method = "equipmentHasChanged", at = @At("HEAD"), cancellable = true)
	private void courierAllays$syncBundleContents(ItemStack previous, ItemStack current, CallbackInfoReturnable<Boolean> cir) {
		if (previous.is(ItemTags.BUNDLES) || current.is(ItemTags.BUNDLES)) {
			cir.setReturnValue(!ItemStack.matches(previous, current));
		}
	}

	@Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
	private void courierAllays$save(ValueOutput output, CallbackInfo ci) {
		output.storeNullable(HOME_KEY, GlobalPos.CODEC, courierAllays$courier.getHome());
		List<CourierBrain.Order> orders = courierAllays$courier.getOrders();
		if (!orders.isEmpty()) {
			output.store(ORDERS_KEY, CourierBrain.Order.CODEC.listOf(), orders);
		}
	}

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void courierAllays$load(ValueInput input, CallbackInfo ci) {
		courierAllays$courier.setHome(input.read(HOME_KEY, GlobalPos.CODEC).orElse(null));
		courierAllays$courier.setOrders(input.read(ORDERS_KEY, CourierBrain.Order.CODEC.listOf()).orElse(List.of()));
	}
}
