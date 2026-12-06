package com.sitesh.tradeengine.orderbook;

import com.sitesh.tradeengine.grpc.Order;
import com.sitesh.tradeengine.grpc.Status;
import java.math.BigDecimal;

final class OrderState {

	private final Order order;
	private BigDecimal remaining;

	OrderState(Order order) {
		this.order = order;
		this.remaining = BigDecimal.valueOf(order.getQuantity());
	}

	Order order() {
		return order;
	}

	BigDecimal remaining() {
		return remaining;
	}

	void consume(BigDecimal quantity) {
		remaining = remaining.subtract(quantity);
	}

	Order asOrder() {
		Status status;
		if (remaining.signum() == 0) {
			status = Status.FILLED;
		} else if (remaining.compareTo(BigDecimal.valueOf(order.getQuantity())) < 0) {
			status = Status.PARTIALLY_FILLED;
		} else {
			status = Status.OPEN;
		}
		return asOrder(status);
	}

	Order cancelledOrder() {
		Status status = remaining.compareTo(BigDecimal.valueOf(order.getQuantity())) < 0
				? Status.PARTIALLY_FILLED_CANCELLED
				: Status.CANCELLED;
		return asOrder(status);
	}

	Order unfilledMarketOrder() {
		Status status = remaining.compareTo(BigDecimal.valueOf(order.getQuantity())) < 0
				? Status.PARTIALLY_FILLED_CANCELLED
				: Status.REJECTED;
		return asOrder(status);
	}

	private Order asOrder(Status status) {
		return order.toBuilder()
				.setStatus(status)
				.setRemainingQuantity(remaining.doubleValue())
				.build();
	}
}