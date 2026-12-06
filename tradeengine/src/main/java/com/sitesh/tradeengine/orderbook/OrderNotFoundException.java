package com.sitesh.tradeengine.orderbook;

public class OrderNotFoundException extends RuntimeException {

	public OrderNotFoundException() {
		super("active order was not found");
	}
}