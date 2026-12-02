package com.sitesh.tradeengine.matching;

public class OrderNotFoundException extends RuntimeException {

	public OrderNotFoundException() {
		super("active order was not found");
	}
}