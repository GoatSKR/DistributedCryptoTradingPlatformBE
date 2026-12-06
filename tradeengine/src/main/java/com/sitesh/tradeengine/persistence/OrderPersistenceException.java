package com.sitesh.tradeengine.persistence;

public class OrderPersistenceException extends RuntimeException {

	public OrderPersistenceException(Throwable cause) {
		super("could not persist order", cause);
	}
}