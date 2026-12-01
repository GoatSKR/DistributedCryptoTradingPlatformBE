package com.sitesh.tradeengine.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sitesh.tradeengine.config.EngineProperties;
import com.sitesh.tradeengine.matching.MatchingEngine;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class EngineGrpcServiceTests {

	private final MatchingEngine matchingEngine = new MatchingEngine(
			new EngineProperties(true, 9000, "BNBUSDT", new BigDecimal("10000.00"), 100));
	private final EngineGrpcService service = new EngineGrpcService(matchingEngine);

	@Test
	void addOrderAcceptsLimitOrderWithPrice() {
		RecordingObserver<AddOrderResponse> observer = new RecordingObserver<>();

		service.addOrder(validRequest("order-1", Side.BUY, Type.LIMIT, 1.0, 100.0).build(), observer);

		assertTrue(observer.completed);
		assertEquals("order-1", observer.value.getOrder().getOrderId());
		assertEquals(Status.OPEN, observer.value.getOrder().getStatus());
		assertTrue(observer.value.getOrder().hasPrice());
	}

	@Test
	void marketOrderMatchesRestingLimitAndUpdatesBookAndTradeHistory() {
		RecordingObserver<AddOrderResponse> restingOrder = new RecordingObserver<>();
		service.addOrder(validRequest("sell-1", Side.SELL, Type.LIMIT, 1.0, 100.0).build(), restingOrder);
		assertEquals(Status.OPEN, restingOrder.value.getOrder().getStatus());

		RecordingObserver<AddOrderResponse> marketOrder = new RecordingObserver<>();
		service.addOrder(validRequest("buy-1", Side.BUY, Type.MARKET, 0.4, null).build(), marketOrder);

		assertTrue(marketOrder.completed);
		assertEquals(Status.FILLED, marketOrder.value.getOrder().getStatus());
		assertFalse(marketOrder.value.getOrder().hasPrice());
		assertTrue(marketOrder.value.getOrder().getTimestamp() > 0);

		RecordingObserver<GetOrderBookResponse> book = new RecordingObserver<>();
		service.getOrderBook(GetOrderBookRequest.newBuilder().setSymbol("BNBUSDT").build(), book);
		assertTrue(book.completed);
		assertEquals("BNBUSDT", book.value.getSymbol());
		assertEquals(1, book.value.getSnapshot().getLevelsCount());
		assertEquals(Side.SELL, book.value.getSnapshot().getLevels(0).getSide());
		assertEquals(0.6, book.value.getSnapshot().getLevels(0).getVolume(), 0.000001);
		assertEquals(100.0, book.value.getSnapshot().getLtp());

		RecordingObserver<GetRecentTradesResponse> history = new RecordingObserver<>();
		service.getRecentTrades(GetRecentTradesRequest.newBuilder().setSymbol("BNBUSDT").build(), history);
		assertTrue(history.completed);
		assertEquals(1, history.value.getTradesCount());
		assertEquals(100.0, history.value.getTrades(0).getPrice());
		assertEquals(0.4, history.value.getTrades(0).getQuantity(), 0.000001);
		assertEquals(Status.PARTIALLY_FILLED, history.value.getTrades(0).getSellOrder().getStatus());
	}

	@Test
	void crossingLimitOrderExecutesAtRestingMakerPrice() {
		service.addOrder(validRequest("sell-maker", Side.SELL, Type.LIMIT, 1.0, 101.0).build(),
				new RecordingObserver<>());
		RecordingObserver<AddOrderResponse> buyOrder = new RecordingObserver<>();

		service.addOrder(validRequest("buy-taker", Side.BUY, Type.LIMIT, 0.5, 102.0).build(), buyOrder);

		assertEquals(Status.FILLED, buyOrder.value.getOrder().getStatus());
		RecordingObserver<GetRecentTradesResponse> history = new RecordingObserver<>();
		service.getRecentTrades(GetRecentTradesRequest.newBuilder().setSymbol("BNBUSDT").build(), history);
		assertEquals(101.0, history.value.getTrades(0).getPrice());
		assertFalse(history.value.getTrades(0).getIsMakerBuy());
	}

	@Test
	void marketOrderWithoutLiquidityIsRejectedAndDoesNotRest() {
		RecordingObserver<AddOrderResponse> order = new RecordingObserver<>();
		service.addOrder(validRequest("market-1", Side.BUY, Type.MARKET, 1.0, null).build(), order);

		assertTrue(order.completed);
		assertEquals(Status.REJECTED, order.value.getOrder().getStatus());

		RecordingObserver<GetOrderBookResponse> book = new RecordingObserver<>();
		service.getOrderBook(GetOrderBookRequest.newBuilder().setSymbol("BNBUSDT").build(), book);
		assertEquals(0, book.value.getSnapshot().getLevelsCount());
	}

	@Test
	void addOrderRejectsLimitOrderWithoutPrice() {
		RecordingObserver<AddOrderResponse> observer = new RecordingObserver<>();

		service.addOrder(validRequest("order-1", Side.BUY, Type.LIMIT, 1.0, null).build(), observer);

		assertEquals(io.grpc.Status.Code.INVALID_ARGUMENT, ((StatusRuntimeException) observer.error).getStatus().getCode());
		assertFalse(observer.completed);
	}

	@Test
	void getOrderBookRejectsSymbolNotConfiguredForThisEngine() {
		RecordingObserver<GetOrderBookResponse> observer = new RecordingObserver<>();

		service.getOrderBook(GetOrderBookRequest.newBuilder().setSymbol("BTCUSDT").build(), observer);

		assertEquals(io.grpc.Status.Code.INVALID_ARGUMENT,
				((StatusRuntimeException) observer.error).getStatus().getCode());
		assertFalse(observer.completed);
	}

	private AddOrderRequest.Builder validRequest(String orderId, Side side, Type type, double quantity, Double price) {
		AddOrderRequest.Builder request = AddOrderRequest.newBuilder()
				.setOrderId(orderId)
				.setUserId("user-1")
				.setSymbol("BNBUSDT")
				.setSide(side)
				.setType(type)
				.setQuantity(quantity);
		if (price != null) {
			request.setPrice(price);
		}
		return request;
	}

	private static class RecordingObserver<T> implements StreamObserver<T> {

		private T value;
		private Throwable error;
		private boolean completed;

		@Override
		public void onNext(T value) {
			this.value = value;
		}

		@Override
		public void onError(Throwable error) {
			this.error = error;
		}

		@Override
		public void onCompleted() {
			this.completed = true;
		}
	}
}