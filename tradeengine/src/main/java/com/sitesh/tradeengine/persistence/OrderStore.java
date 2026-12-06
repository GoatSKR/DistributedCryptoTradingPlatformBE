package com.sitesh.tradeengine.persistence;

import com.sitesh.tradeengine.grpc.Order;
import java.util.List;

public interface OrderStore {

	void save(Order order);

	default void saveAll(List<Order> orders) {
		orders.forEach(this::save);
	}
}