package com.sitesh.tradeengine.engine;

import com.sitesh.tradeengine.config.EngineProperties;
import com.sitesh.tradeengine.grpc.Order;
import com.sitesh.tradeengine.grpc.OrderBookSnap;
import com.sitesh.tradeengine.grpc.Trade;
import com.sitesh.tradeengine.orderbook.OrderBook;
import com.sitesh.tradeengine.orderbook.OrderBookResult;
import com.sitesh.tradeengine.persistence.OrderStore;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class MatchingEngine {

	private final EngineProperties properties;
	private final OrderBook orderBook;
	private final OrderStore orderStore;

	public MatchingEngine(EngineProperties properties, OrderStore orderStore) {
		this.properties = properties;
		this.orderBook = new OrderBook(properties.ltp(), Math.max(1, properties.channelSize()));
		this.orderStore = orderStore;
	}

	public synchronized Order addOrder(Order order) {
		validateSymbol(order.getSymbol());
		Order engineOrder = order.toBuilder().setSymbol(properties.symbol()).build();
		OrderBookResult result = orderBook.addOrder(engineOrder);
		orderStore.saveAll(result.updatedOrders());
		return result.order();
	}

	public synchronized Order cancelOrder(String symbol, String orderId, String userId) {
		validateSymbol(symbol);
		Order order = orderBook.cancelOrder(orderId, userId);
		orderStore.save(order);
		return order;
	}

	public Order getOrder(String symbol, String orderId, String userId) {
		validateSymbol(symbol);
		return orderBook.getOrder(orderId, userId);
	}

	public OrderBookSnap snapshot(String symbol, int depth) {
		validateSymbol(symbol);
		return orderBook.snapshot(depth);
	}

	public List<Trade> recentTrades(String symbol, int limit) {
		validateSymbol(symbol);
		return orderBook.recentTrades(limit);
	}

	private void validateSymbol(String symbol) {
		if (!properties.symbol().equalsIgnoreCase(symbol)) {
			throw new IllegalArgumentException("symbol must match this engine's configured symbol");
		}
	}
}