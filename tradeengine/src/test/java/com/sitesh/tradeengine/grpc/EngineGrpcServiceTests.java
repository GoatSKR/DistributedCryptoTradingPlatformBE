package com.sitesh.tradeengine.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sitesh.tradeengine.config.EngineProperties;
import com.sitesh.tradeengine.matching.MatchingEngine;
import io.grpc.Context;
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

		addOrderAs("alice", validRequest("order-1", Side.BUY, Type.LIMIT, 1.0, 100.0).build(), observer);

		assertTrue(observer.completed);
		assertEquals("order-1", observer.value.getOrder().getOrderId());
		assertEquals("alice", observer.value.getOrder().getUserId());
		assertEquals(Status.OPEN, observer.value.getOrder().getStatus());
		assertTrue(observer.value.getOrder().hasPrice());
	}

	@Test
	void marketOrderMatchesRestingLimitAndUpdatesBookAndTradeHistory() {
		RecordingObserver<AddOrderResponse> restingOrder = new RecordingObserver<>();
		addOrderAs("alice", validRequest("sell-1", Side.SELL, Type.LIMIT, 1.0, 100.0).build(), restingOrder);
		assertEquals(Status.OPEN, restingOrder.value.getOrder().getStatus());

		RecordingObserver<AddOrderResponse> marketOrder = new RecordingObserver<>();
		addOrderAs("bob", validRequest("buy-1", Side.BUY, Type.MARKET, 0.4, null).build(), marketOrder);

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
		addOrderAs("alice", validRequest("sell-maker", Side.SELL, Type.LIMIT, 1.0, 101.0).build(),
				new RecordingObserver<>());
		RecordingObserver<AddOrderResponse> buyOrder = new RecordingObserver<>();

		addOrderAs("bob", validRequest("buy-taker", Side.BUY, Type.LIMIT, 0.5, 102.0).build(), buyOrder);

		assertEquals(Status.FILLED, buyOrder.value.getOrder().getStatus());
		RecordingObserver<GetRecentTradesResponse> history = new RecordingObserver<>();
		service.getRecentTrades(GetRecentTradesRequest.newBuilder().setSymbol("BNBUSDT").build(), history);
		assertEquals(101.0, history.value.getTrades(0).getPrice());
		assertFalse(history.value.getTrades(0).getIsMakerBuy());
	}

	@Test
	void marketOrderWithoutLiquidityIsRejectedAndDoesNotRest() {
		RecordingObserver<AddOrderResponse> order = new RecordingObserver<>();
		addOrderAs("alice", validRequest("market-1", Side.BUY, Type.MARKET, 1.0, null).build(), order);

		assertTrue(order.completed);
		assertEquals(Status.REJECTED, order.value.getOrder().getStatus());

		RecordingObserver<GetOrderBookResponse> book = new RecordingObserver<>();
		service.getOrderBook(GetOrderBookRequest.newBuilder().setSymbol("BNBUSDT").build(), book);
		assertEquals(0, book.value.getSnapshot().getLevelsCount());
	}

	@Test
	void addOrderRejectsLimitOrderWithoutPrice() {
		RecordingObserver<AddOrderResponse> observer = new RecordingObserver<>();

		addOrderAs("alice", validRequest("order-1", Side.BUY, Type.LIMIT, 1.0, null).build(), observer);

		assertEquals(io.grpc.Status.Code.INVALID_ARGUMENT, ((StatusRuntimeException) observer.error).getStatus().getCode());
		assertFalse(observer.completed);
	}

	@Test
	void cancelOrderReturnsPartialCancellationAndUpdatesBookVolume() {
		RecordingObserver<AddOrderResponse> restingOrder = new RecordingObserver<>();
		addOrderAs("alice", validRequest("owned-sell", Side.SELL, Type.LIMIT, 1.0, 100.0).build(), restingOrder);
		addOrderAs("bob", validRequest("partial-buy", Side.BUY, Type.MARKET, 0.4, null).build(),
				new RecordingObserver<>());

		RecordingObserver<GetOrderResponse> lookup = new RecordingObserver<>();
		runAs("alice", () -> service.getOrder(
				GetOrderRequest.newBuilder().setOrderId("owned-sell").setSymbol("BNBUSDT").build(), lookup));
		assertTrue(lookup.completed);
		assertEquals(Status.PARTIALLY_FILLED, lookup.value.getOrder().getStatus());
		assertEquals(0.6, lookup.value.getOrder().getRemainingQuantity(), 0.000001);

		RecordingObserver<CancelOrderResponse> cancelled = new RecordingObserver<>();
		runAs("alice", () -> service.cancelOrder(
				CancelOrderRequest.newBuilder().setOrderId("owned-sell").setSymbol("BNBUSDT").build(), cancelled));
		assertTrue(cancelled.completed);
		assertEquals(Status.PARTIALLY_FILLED_CANCELLED, cancelled.value.getOrder().getStatus());
		assertEquals(0.6, cancelled.value.getOrder().getRemainingQuantity(), 0.000001);

		RecordingObserver<GetOrderBookResponse> book = new RecordingObserver<>();
		service.getOrderBook(GetOrderBookRequest.newBuilder().setSymbol("BNBUSDT").build(), book);
		assertEquals(0, book.value.getSnapshot().getLevelsCount());
	}

	@Test
	void cancellationAndLookupDoNotExposeAnotherUsersOrder() {
		addOrderAs("alice", validRequest("private-order", Side.SELL, Type.LIMIT, 1.0, 100.0).build(),
				new RecordingObserver<>());

		RecordingObserver<CancelOrderResponse> cancellation = new RecordingObserver<>();
		runAs("mallory", () -> service.cancelOrder(
				CancelOrderRequest.newBuilder().setOrderId("private-order").setSymbol("BNBUSDT").build(), cancellation));
		assertEquals(io.grpc.Status.Code.NOT_FOUND,
				((StatusRuntimeException) cancellation.error).getStatus().getCode());

		RecordingObserver<GetOrderResponse> lookup = new RecordingObserver<>();
		runAs("mallory", () -> service.getOrder(
				GetOrderRequest.newBuilder().setOrderId("private-order").setSymbol("BNBUSDT").build(), lookup));
		assertEquals(io.grpc.Status.Code.NOT_FOUND,
				((StatusRuntimeException) lookup.error).getStatus().getCode());

		RecordingObserver<GetOrderBookResponse> book = new RecordingObserver<>();
		service.getOrderBook(GetOrderBookRequest.newBuilder().setSymbol("BNBUSDT").build(), book);
		assertEquals(1, book.value.getSnapshot().getLevelsCount());
	}

	@Test
	void orderRemovalPreservesFifoAndAggregatedLevelVolume() {
		addOrderAs("alice", validRequest("fifo-1", Side.SELL, Type.LIMIT, 1.0, 100.0).build(),
				new RecordingObserver<>());
		addOrderAs("alice", validRequest("fifo-2", Side.SELL, Type.LIMIT, 1.0, 100.0).build(),
				new RecordingObserver<>());
		addOrderAs("alice", validRequest("fifo-3", Side.SELL, Type.LIMIT, 1.0, 100.0).build(),
				new RecordingObserver<>());
		RecordingObserver<CancelOrderResponse> cancellation = new RecordingObserver<>();
		runAs("alice", () -> service.cancelOrder(
				CancelOrderRequest.newBuilder().setOrderId("fifo-2").setSymbol("BNBUSDT").build(), cancellation));

		RecordingObserver<GetOrderBookResponse> beforeFill = new RecordingObserver<>();
		service.getOrderBook(GetOrderBookRequest.newBuilder().setSymbol("BNBUSDT").build(), beforeFill);
		assertEquals(2.0, beforeFill.value.getSnapshot().getLevels(0).getVolume(), 0.000001);

		addOrderAs("bob", validRequest("fifo-taker", Side.BUY, Type.MARKET, 1.5, null).build(),
				new RecordingObserver<>());
		RecordingObserver<GetRecentTradesResponse> history = new RecordingObserver<>();
		service.getRecentTrades(GetRecentTradesRequest.newBuilder().setSymbol("BNBUSDT").build(), history);
		assertEquals("fifo-3", history.value.getTrades(0).getSellOrder().getOrderId());
		assertEquals("fifo-1", history.value.getTrades(1).getSellOrder().getOrderId());

		RecordingObserver<GetOrderBookResponse> afterFill = new RecordingObserver<>();
		service.getOrderBook(GetOrderBookRequest.newBuilder().setSymbol("BNBUSDT").build(), afterFill);
		assertEquals(0.5, afterFill.value.getSnapshot().getLevels(0).getVolume(), 0.000001);
	}

	@Test
	void orderSubmissionRequiresAuthenticatedIdentity() {
		RecordingObserver<AddOrderResponse> order = new RecordingObserver<>();
		service.addOrder(validRequest("unauthenticated", Side.BUY, Type.LIMIT, 1.0, 100.0).build(), order);

		assertEquals(io.grpc.Status.Code.UNAUTHENTICATED,
				((StatusRuntimeException) order.error).getStatus().getCode());

		addOrderAs("alice", validRequest("cancel-auth", Side.SELL, Type.LIMIT, 1.0, 100.0).build(),
				new RecordingObserver<>());
		RecordingObserver<CancelOrderResponse> cancellation = new RecordingObserver<>();
		service.cancelOrder(CancelOrderRequest.newBuilder()
				.setOrderId("cancel-auth")
				.setSymbol("BNBUSDT")
				.build(), cancellation);
		assertEquals(io.grpc.Status.Code.UNAUTHENTICATED,
				((StatusRuntimeException) cancellation.error).getStatus().getCode());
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
				.setUserId("untrusted-request-user")
				.setSymbol("BNBUSDT")
				.setSide(side)
				.setType(type)
				.setQuantity(quantity);
		if (price != null) {
			request.setPrice(price);
		}
		return request;
	}

	private void addOrderAs(String userId, AddOrderRequest request, RecordingObserver<AddOrderResponse> observer) {
		runAs(userId, () -> service.addOrder(request, observer));
	}

	private void runAs(String userId, Runnable operation) {
		Context authenticatedContext = Context.current().withValue(AuthenticatedCaller.USER_ID, userId);
		Context previous = authenticatedContext.attach();
		try {
			operation.run();
		} finally {
			authenticatedContext.detach(previous);
		}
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