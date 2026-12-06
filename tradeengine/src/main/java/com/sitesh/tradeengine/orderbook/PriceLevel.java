package com.sitesh.tradeengine.orderbook;

import java.math.BigDecimal;
import java.util.LinkedHashMap;

final class PriceLevel {

	private final LinkedHashMap<String, OrderState> orders = new LinkedHashMap<>();
	private BigDecimal volume = BigDecimal.ZERO;

	void add(OrderState order) {
		orders.put(order.order().getOrderId(), order);
		volume = volume.add(order.remaining());
	}

	OrderState first() {
		return orders.isEmpty() ? null : orders.values().iterator().next();
	}

	void consume(OrderState order, BigDecimal quantity) {
		order.consume(quantity);
		volume = volume.subtract(quantity);
	}

	OrderState removeFirst() {
		OrderState first = first();
		return first == null ? null : remove(first.order().getOrderId());
	}

	OrderState remove(String orderId) {
		OrderState removed = orders.remove(orderId);
		if (removed != null) {
			volume = volume.subtract(removed.remaining());
		}
		return removed;
	}

	boolean isEmpty() {
		return orders.isEmpty();
	}

	BigDecimal volume() {
		return volume;
	}
}