package com.sitesh.tradeengine.orderbook;

import com.sitesh.tradeengine.grpc.Level;
import com.sitesh.tradeengine.grpc.Order;
import com.sitesh.tradeengine.grpc.OrderBookSnap;
import com.sitesh.tradeengine.grpc.Side;
import com.sitesh.tradeengine.grpc.Trade;
import com.sitesh.tradeengine.grpc.Type;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

public final class OrderBook {

	private final TreeMap<BigDecimal, PriceLevel> bids = new TreeMap<>(Comparator.reverseOrder());
	private final TreeMap<BigDecimal, PriceLevel> asks = new TreeMap<>();
	private final ArrayDeque<Trade> trades = new ArrayDeque<>();
	private final Map<String, OrderState> activeOrders = new HashMap<>();
	private final Set<String> usedOrderIds = new HashSet<>();
	private final int tradeHistoryCapacity;
	private BigDecimal ltp;

	public OrderBook(BigDecimal initialLtp, int tradeHistoryCapacity) {
		this.ltp = initialLtp;
		this.tradeHistoryCapacity = tradeHistoryCapacity;
	}

	public synchronized OrderBookResult addOrder(Order order) {
		if (!usedOrderIds.add(order.getOrderId())) {
			throw new IllegalArgumentException("order_id has already been used for this symbol");
		}

		OrderState taker = new OrderState(order);
		BigDecimal limitPrice = order.hasPrice() ? BigDecimal.valueOf(order.getPrice()) : null;
		List<Order> updatedOrders = new ArrayList<>();
		matchIncomingOrder(order, limitPrice, taker, updatedOrders);
		Order result = finishIncomingOrder(order, limitPrice, taker);
		updatedOrders.add(result);
		return new OrderBookResult(result, updatedOrders);
	}

	public synchronized Order cancelOrder(String orderId, String userId) {
		OrderState state = activeOrders.get(orderId);
		if (state == null || !state.order().getUserId().equals(userId)) {
			throw new OrderNotFoundException();
		}

		TreeMap<BigDecimal, PriceLevel> ownBook = orderBookFor(state.order().getSide());
		BigDecimal price = BigDecimal.valueOf(state.order().getPrice());
		PriceLevel level = ownBook.get(price);
		if (level == null || level.remove(orderId) == null) {
			throw new OrderNotFoundException();
		}
		removeEmptyLevel(ownBook, price, level);
		activeOrders.remove(orderId);
		return state.cancelledOrder();
	}

	public synchronized Order getOrder(String orderId, String userId) {
		OrderState state = activeOrders.get(orderId);
		if (state == null || !state.order().getUserId().equals(userId)) {
			throw new OrderNotFoundException();
		}
		return state.asOrder();
	}

	public synchronized OrderBookSnap snapshot(int depth) {
		OrderBookSnap.Builder snapshot = OrderBookSnap.newBuilder().setLtp(ltp.doubleValue());
		appendLevels(snapshot, bids, Side.BUY, depth);
		appendLevels(snapshot, asks, Side.SELL, depth);
		return snapshot.build();
	}

	public synchronized List<Trade> recentTrades(int limit) {
		List<Trade> recent = new ArrayList<>(Math.min(limit, trades.size()));
		Iterator<Trade> newestFirst = trades.descendingIterator();
		while (newestFirst.hasNext() && recent.size() < limit) {
			recent.add(newestFirst.next());
		}
		return List.copyOf(recent);
	}

	private void matchIncomingOrder(Order order, BigDecimal limitPrice, OrderState taker,
			List<Order> updatedOrders) {
		TreeMap<BigDecimal, PriceLevel> oppositeBook = orderBookFor(oppositeSide(order.getSide()));
		while (taker.remaining().signum() > 0 && !oppositeBook.isEmpty()) {
			Map.Entry<BigDecimal, PriceLevel> bestLevel = oppositeBook.firstEntry();
			if (!crosses(order, limitPrice, bestLevel.getKey())) {
				return;
			}
			matchAtBestPrice(taker, bestLevel.getValue(), bestLevel.getKey(), updatedOrders);
			removeEmptyLevel(oppositeBook, bestLevel.getKey(), bestLevel.getValue());
		}
	}

	private void matchAtBestPrice(OrderState taker, PriceLevel level, BigDecimal price,
			List<Order> updatedOrders) {
		OrderState maker = level.first();
		BigDecimal quantity = taker.remaining().min(maker.remaining());
		level.consume(maker, quantity);
		taker.consume(quantity);
		recordTrade(maker, taker, price, quantity);
		if (maker.remaining().signum() == 0) {
			level.removeFirst();
			activeOrders.remove(maker.order().getOrderId());
		}
		updatedOrders.add(maker.asOrder());
	}

	private boolean crosses(Order order, BigDecimal limitPrice, BigDecimal makerPrice) {
		if (order.getType() == Type.MARKET) {
			return true;
		}
		return order.getSide() == Side.BUY
				? limitPrice.compareTo(makerPrice) >= 0
				: limitPrice.compareTo(makerPrice) <= 0;
	}

	private Order finishIncomingOrder(Order order, BigDecimal limitPrice, OrderState taker) {
		if (taker.remaining().signum() == 0) {
			return taker.asOrder();
		}
		if (order.getType() == Type.MARKET) {
			return taker.unfilledMarketOrder();
		}
		restOrder(order, limitPrice, taker);
		return taker.asOrder();
	}

	private void restOrder(Order order, BigDecimal price, OrderState state) {
		TreeMap<BigDecimal, PriceLevel> ownBook = orderBookFor(order.getSide());
		ownBook.computeIfAbsent(price, ignored -> new PriceLevel()).add(state);
		activeOrders.put(order.getOrderId(), state);
	}

	private void recordTrade(OrderState maker, OrderState taker, BigDecimal price, BigDecimal quantity) {
		Order buyOrder = maker.order().getSide() == Side.BUY ? maker.asOrder() : taker.asOrder();
		Order sellOrder = maker.order().getSide() == Side.SELL ? maker.asOrder() : taker.asOrder();
		Trade trade = Trade.newBuilder()
				.setTradeId(UUID.randomUUID().toString())
				.setSymbol(maker.order().getSymbol())
				.setPrice(price.doubleValue())
				.setQuantity(quantity.doubleValue())
				.setTimestamp(Instant.now().getEpochSecond())
				.setBuyOrder(buyOrder)
				.setSellOrder(sellOrder)
				.setIsMakerBuy(maker.order().getSide() == Side.BUY)
				.build();

		ltp = price;
		trades.addLast(trade);
		while (trades.size() > tradeHistoryCapacity) {
			trades.removeFirst();
		}
	}

	private void appendLevels(OrderBookSnap.Builder snapshot,
			TreeMap<BigDecimal, PriceLevel> book, Side side, int depth) {
		int count = 0;
		for (Map.Entry<BigDecimal, PriceLevel> entry : book.entrySet()) {
			if (count++ >= depth) {
				break;
			}
			snapshot.addLevels(Level.newBuilder()
					.setPrice(entry.getKey().doubleValue())
					.setVolume(entry.getValue().volume().doubleValue())
					.setSide(side));
		}
	}

	private void removeEmptyLevel(TreeMap<BigDecimal, PriceLevel> book, BigDecimal price, PriceLevel level) {
		if (level.isEmpty()) {
			book.remove(price);
		}
	}

	private TreeMap<BigDecimal, PriceLevel> orderBookFor(Side side) {
		return side == Side.BUY ? bids : asks;
	}

	private Side oppositeSide(Side side) {
		return side == Side.BUY ? Side.SELL : Side.BUY;
	}
}