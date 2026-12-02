package com.sitesh.tradeengine.matching;

import com.sitesh.tradeengine.config.EngineProperties;
import com.sitesh.tradeengine.grpc.Order;
import com.sitesh.tradeengine.grpc.OrderBookSnap;
import com.sitesh.tradeengine.grpc.Trade;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class MatchingEngine {

	private final EngineProperties properties;
	private final OrderBook orderBook;

	public MatchingEngine(EngineProperties properties) {
		this.properties = properties;
		this.orderBook = new OrderBook(properties.ltp(), Math.max(1, properties.channelSize()));
	}

	public Order addOrder(Order order) {
		validateSymbol(order.getSymbol());
		Order engineOrder = order.toBuilder().setSymbol(properties.symbol()).build();
		return orderBook.addOrder(engineOrder);
	}

	public Order cancelOrder(String symbol, String orderId, String userId) {
		validateSymbol(symbol);
		return orderBook.cancelOrder(orderId, userId);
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