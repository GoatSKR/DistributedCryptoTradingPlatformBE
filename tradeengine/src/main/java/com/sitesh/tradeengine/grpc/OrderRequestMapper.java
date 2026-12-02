package com.sitesh.tradeengine.grpc;

import java.time.Instant;

final class OrderRequestMapper {

	private OrderRequestMapper() {
	}

	static Order toOrder(AddOrderRequest request, String userId) {
		if (request.getOrderId().isBlank()) {
			throw new IllegalArgumentException("order_id is required");
		}
		if (request.getSymbol().isBlank()) {
			throw new IllegalArgumentException("symbol is required");
		}
		if (request.getSide() != Side.BUY && request.getSide() != Side.SELL) {
			throw new IllegalArgumentException("side must be BUY or SELL");
		}
		if (request.getType() != Type.LIMIT && request.getType() != Type.MARKET) {
			throw new IllegalArgumentException("type must be LIMIT or MARKET");
		}
		if (!Double.isFinite(request.getQuantity()) || request.getQuantity() <= 0) {
			throw new IllegalArgumentException("quantity must be greater than zero");
		}
		if (request.getType() == Type.LIMIT
				&& (!request.hasPrice() || !Double.isFinite(request.getPrice()) || request.getPrice() <= 0)) {
			throw new IllegalArgumentException("limit orders require a price greater than zero");
		}
		if (request.hasPrice() && (!Double.isFinite(request.getPrice()) || request.getPrice() <= 0)) {
			throw new IllegalArgumentException("price must be greater than zero");
		}
		if (request.getTimestamp() < 0) {
			throw new IllegalArgumentException("timestamp must not be negative");
		}

		Order.Builder order = Order.newBuilder()
				.setOrderId(request.getOrderId())
				.setUserId(userId)
				.setSymbol(request.getSymbol())
				.setSide(request.getSide())
				.setType(request.getType())
				.setQuantity(request.getQuantity())
				.setTimestamp(request.getTimestamp() == 0 ? Instant.now().getEpochSecond() : request.getTimestamp())
				.setStatus(Status.OPEN);

		if (request.hasPrice()) {
			order.setPrice(request.getPrice());
		}
		if (request.hasStopPrice()) {
			order.setStopPrice(request.getStopPrice());
		}
		return order.build();
	}
}