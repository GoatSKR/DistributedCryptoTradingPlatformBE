package com.sitesh.tradeengine.orderbook;

import com.sitesh.tradeengine.grpc.Order;
import java.util.List;

public record OrderBookResult(Order order, List<Order> updatedOrders) {

	public OrderBookResult {
		updatedOrders = List.copyOf(updatedOrders);
	}
}