package com.jaywithabeanie.courierallays;

/**
 * Implemented by every allay (via mixin) to give access to its courier behaviour.
 */
public interface CourierHolder {
	CourierBrain courierAllays$getCourier();
}
