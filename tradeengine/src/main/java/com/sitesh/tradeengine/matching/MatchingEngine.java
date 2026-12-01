package com.sitesh.tradeengine.matching;

import com.sitesh.tradeengine.config.EngineProperties;
import com.sitesh.tradeengine.grpc.Level;
import com.sitesh.tradeengine.grpc.Order;
import com.sitesh.tradeengine.grpc.OrderBookSnap;
import com.sitesh.tradeengine.grpc.Side;
import com.sitesh.tradeengine.grpc.Status;
import com.sitesh.tradeengine.grpc.Trade;
import com.sitesh.tradeengine.grpc.Type;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Service;

@Service
public class MatchingEngine {

	private final EngineProperties properties;
	private final ConcurrentMap<String, SymbolBook> books = new ConcurrentHashMap<>();

	public MatchingEngine(EngineProperties properties) {
		this.properties = properties;
	}

	public Order addOrder(Order order) {
		if (!properties.symbol().equalsIgnoreCase(order.getSymbol())) {
			throw new IllegalArgumentException("symbol must match this engine's configured symbol");
		}
		Order engineOrder = order.toBuilder().setSymbol(properties.symbol()).build();
		return bookFor(properties.symbol()).addOrder(engineOrder);
	}

	public OrderBookSnap snapshot(String symbol, int depth) {
		return bookFor(symbol).snapshot(depth);
	}

	public List<Trade> recentTrades(String symbol, int limit) {
		return bookFor(symbol).recentTrades(limit);
	}

	private SymbolBook bookFor(String symbol) {
		if (!properties.symbol().equalsIgnoreCase(symbol)) {
			throw new IllegalArgumentException("symbol must match this engine's configured symbol");
		}
		return books.computeIfAbsent(properties.symbol(),
				key -> new SymbolBook(properties.ltp(), Math.max(1, properties.channelSize())));
	}

	private static final class SymbolBook {

		private final TreeMap<BigDecimal, ArrayDeque<OrderState>> bids = new TreeMap<>(Comparator.reverseOrder());
		private final TreeMap<BigDecimal, ArrayDeque<OrderState>> asks = new TreeMap<>();
		private final ArrayDeque<Trade> trades = new ArrayDeque<>();
		private final Set<String> orderIds = new HashSet<>();
		private final int tradeHistoryCapacity;
		private BigDecimal ltp;

		private SymbolBook(BigDecimal initialLtp, int tradeHistoryCapacity) {
			this.ltp = initialLtp;
			this.tradeHistoryCapacity = tradeHistoryCapacity;
		}

		private synchronized Order addOrder(Order order) {
			if (!orderIds.add(order.getOrderId())) {
				throw new IllegalArgumentException("order_id has already been used for this symbol");
			}

			OrderState taker = new OrderState(order, BigDecimal.valueOf(order.getQuantity()));
			BigDecimal limitPrice = order.hasPrice() ? BigDecimal.valueOf(order.getPrice()) : null;
			TreeMap<BigDecimal, ArrayDeque<OrderState>> oppositeBook = order.getSide() == Side.BUY ? asks : bids;

			while (taker.remaining.signum() > 0 && !oppositeBook.isEmpty()) {
				Map.Entry<BigDecimal, ArrayDeque<OrderState>> bestLevel = oppositeBook.firstEntry();
				if (!crosses(order, limitPrice, bestLevel.getKey())) {
					break;
				}

				OrderState maker = bestLevel.getValue().peekFirst();
				BigDecimal executedQuantity = taker.remaining.min(maker.remaining);
				taker.remaining = taker.remaining.subtract(executedQuantity);
				maker.remaining = maker.remaining.subtract(executedQuantity);
				recordTrade(maker, taker, bestLevel.getKey(), executedQuantity);

				if (maker.remaining.signum() == 0) {
					bestLevel.getValue().removeFirst();
					if (bestLevel.getValue().isEmpty()) {
						oppositeBook.remove(bestLevel.getKey());
					}
				}
			}

			if (taker.remaining.signum() > 0) {
				if (order.getType() == Type.MARKET) {
					Status status = taker.remaining.compareTo(BigDecimal.valueOf(order.getQuantity())) < 0
							? Status.PARTIALLY_FILLED_CANCELLED
							: Status.REJECTED;
					return order.toBuilder().setStatus(status).build();
				}

				TreeMap<BigDecimal, ArrayDeque<OrderState>> ownBook = order.getSide() == Side.BUY ? bids : asks;
				ownBook.computeIfAbsent(limitPrice, ignored -> new ArrayDeque<>()).addLast(taker);
			}

			return taker.asOrder();
		}

		private boolean crosses(Order order, BigDecimal limitPrice, BigDecimal makerPrice) {
			if (order.getType() == Type.MARKET) {
				return true;
			}
			return order.getSide() == Side.BUY
					? limitPrice.compareTo(makerPrice) >= 0
					: limitPrice.compareTo(makerPrice) <= 0;
		}

		private void recordTrade(OrderState maker, OrderState taker, BigDecimal price, BigDecimal quantity) {
			Order buyOrder = maker.order.getSide() == Side.BUY ? maker.asOrder() : taker.asOrder();
			Order sellOrder = maker.order.getSide() == Side.SELL ? maker.asOrder() : taker.asOrder();
			Trade trade = Trade.newBuilder()
					.setTradeId(UUID.randomUUID().toString())
					.setSymbol(maker.order.getSymbol())
					.setPrice(price.doubleValue())
					.setQuantity(quantity.doubleValue())
					.setTimestamp(Instant.now().getEpochSecond())
					.setBuyOrder(buyOrder)
					.setSellOrder(sellOrder)
					.setIsMakerBuy(maker.order.getSide() == Side.BUY)
					.build();

			ltp = price;
			trades.addLast(trade);
			while (trades.size() > tradeHistoryCapacity) {
				trades.removeFirst();
			}
		}

		private synchronized OrderBookSnap snapshot(int depth) {
			OrderBookSnap.Builder snapshot = OrderBookSnap.newBuilder().setLtp(ltp.doubleValue());
			appendLevels(snapshot, bids, Side.BUY, depth);
			appendLevels(snapshot, asks, Side.SELL, depth);
			return snapshot.build();
		}

		private void appendLevels(OrderBookSnap.Builder snapshot,
				TreeMap<BigDecimal, ArrayDeque<OrderState>> book, Side side, int depth) {
			int count = 0;
			for (Map.Entry<BigDecimal, ArrayDeque<OrderState>> entry : book.entrySet()) {
				if (count++ >= depth) {
					break;
				}
				BigDecimal volume = entry.getValue().stream()
						.map(order -> order.remaining)
						.reduce(BigDecimal.ZERO, BigDecimal::add);
				snapshot.addLevels(Level.newBuilder()
						.setPrice(entry.getKey().doubleValue())
						.setVolume(volume.doubleValue())
						.setSide(side));
			}
		}

		private synchronized List<Trade> recentTrades(int limit) {
			List<Trade> recent = new ArrayList<>(Math.min(limit, trades.size()));
			Iterator<Trade> newestFirst = trades.descendingIterator();
			while (newestFirst.hasNext() && recent.size() < limit) {
				recent.add(newestFirst.next());
			}
			return List.copyOf(recent);
		}
	}

	private static final class OrderState {

		private final Order order;
		private BigDecimal remaining;

		private OrderState(Order order, BigDecimal remaining) {
			this.order = order;
			this.remaining = remaining;
		}

		private Order asOrder() {
			Status status;
			if (remaining.signum() == 0) {
				status = Status.FILLED;
			} else if (remaining.compareTo(BigDecimal.valueOf(order.getQuantity())) < 0) {
				status = Status.PARTIALLY_FILLED;
			} else {
				status = Status.OPEN;
			}
			return order.toBuilder().setStatus(status).build();
		}
	}
}