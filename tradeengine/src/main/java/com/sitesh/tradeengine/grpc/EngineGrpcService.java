package com.sitesh.tradeengine.grpc;

import com.sitesh.tradeengine.engine.MatchingEngine;
import com.sitesh.tradeengine.orderbook.OrderNotFoundException;
import com.sitesh.tradeengine.persistence.OrderPersistenceException;
import io.grpc.stub.StreamObserver;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.grpc.server.service.GrpcService;

@GrpcService
public class EngineGrpcService extends EngineServiceGrpc.EngineServiceImplBase {

	private static final int DEFAULT_BOOK_DEPTH = 20;
	private static final int DEFAULT_TRADE_LIMIT = 50;
	private static final int MAX_QUERY_SIZE = 1000;

	private final MatchingEngine matchingEngine;

	public EngineGrpcService(MatchingEngine matchingEngine) {
		this.matchingEngine = matchingEngine;
	}

	@Override
	public void addOrder(AddOrderRequest request, StreamObserver<AddOrderResponse> responseObserver) {
		respond(responseObserver, () -> {
			String userId = AuthenticatedCaller.requireUserId();
			Order order = matchingEngine.addOrder(OrderRequestMapper.toOrder(request, userId));
			return AddOrderResponse.newBuilder().setOrder(order).build();
		});
	}

	@Override
	public void getOrderBook(GetOrderBookRequest request, StreamObserver<GetOrderBookResponse> responseObserver) {
		respond(responseObserver, () -> {
			String symbol = requireSymbol(request.getSymbol());
			int depth = querySize(request.getDepth(), DEFAULT_BOOK_DEPTH, "depth");
			OrderBookSnap snapshot = matchingEngine.snapshot(symbol, depth);
			return GetOrderBookResponse.newBuilder()
					.setSymbol(symbol)
					.setSnapshot(snapshot)
					.build();
		});
	}

	@Override
	public void getRecentTrades(GetRecentTradesRequest request,
			StreamObserver<GetRecentTradesResponse> responseObserver) {
		respond(responseObserver, () -> {
			String symbol = requireSymbol(request.getSymbol());
			int limit = querySize(request.getLimit(), DEFAULT_TRADE_LIMIT, "limit");
			List<Trade> trades = matchingEngine.recentTrades(symbol, limit);
			return GetRecentTradesResponse.newBuilder()
					.setSymbol(symbol)
					.addAllTrades(trades)
					.build();
		});
	}

	@Override
	public void cancelOrder(CancelOrderRequest request, StreamObserver<CancelOrderResponse> responseObserver) {
		respond(responseObserver, () -> {
			String userId = AuthenticatedCaller.requireUserId();
			String orderId = requireOrderId(request.getOrderId());
			String symbol = requireSymbol(request.getSymbol());
			Order order = matchingEngine.cancelOrder(symbol, orderId, userId);
			return CancelOrderResponse.newBuilder().setOrder(order).build();
		});
	}

	@Override
	public void getOrder(GetOrderRequest request, StreamObserver<GetOrderResponse> responseObserver) {
		respond(responseObserver, () -> {
			String userId = AuthenticatedCaller.requireUserId();
			String orderId = requireOrderId(request.getOrderId());
			String symbol = requireSymbol(request.getSymbol());
			Order order = matchingEngine.getOrder(symbol, orderId, userId);
			return GetOrderResponse.newBuilder().setOrder(order).build();
		});
	}

	private String requireSymbol(String symbol) {
		if (symbol.isBlank()) {
			throw new IllegalArgumentException("symbol is required");
		}
		return symbol;
	}

	private String requireOrderId(String orderId) {
		if (orderId.isBlank()) {
			throw new IllegalArgumentException("order_id is required");
		}
		return orderId;
	}

	private int querySize(int requested, int defaultValue, String name) {
		if (requested < 0 || requested > MAX_QUERY_SIZE) {
			throw new IllegalArgumentException(name + " must be between 0 and " + MAX_QUERY_SIZE);
		}
		return requested == 0 ? defaultValue : requested;
	}

	private <T> void respond(StreamObserver<T> responseObserver, Supplier<T> response) {
		try {
			responseObserver.onNext(response.get());
			responseObserver.onCompleted();
		} catch (io.grpc.StatusRuntimeException exception) {
			responseObserver.onError(exception);
		} catch (OrderNotFoundException exception) {
			responseObserver.onError(io.grpc.Status.NOT_FOUND
					.withDescription(exception.getMessage()).asRuntimeException());
		} catch (OrderPersistenceException exception) {
			responseObserver.onError(io.grpc.Status.UNAVAILABLE
					.withDescription("order persistence is temporarily unavailable").asRuntimeException());
		} catch (IllegalArgumentException exception) {
			responseObserver.onError(io.grpc.Status.INVALID_ARGUMENT
					.withDescription(exception.getMessage()).asRuntimeException());
		}
	}
}