package com.sitesh.tradeengine.grpc;

import com.sitesh.tradeengine.matching.MatchingEngine;
import io.grpc.stub.StreamObserver;
import java.time.Instant;
import java.util.List;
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
		try {
			Order order = matchingEngine.addOrder(toOrder(request));
			responseObserver.onNext(AddOrderResponse.newBuilder().setOrder(order).build());
			responseObserver.onCompleted();
		} catch (IllegalArgumentException exception) {
			responseObserver.onError(io.grpc.Status.INVALID_ARGUMENT
					.withDescription(exception.getMessage()).asRuntimeException());
		}
	}

	@Override
	public void getOrderBook(GetOrderBookRequest request, StreamObserver<GetOrderBookResponse> responseObserver) {
		try {
			String symbol = requireSymbol(request.getSymbol());
			int depth = querySize(request.getDepth(), DEFAULT_BOOK_DEPTH, "depth");
			OrderBookSnap snapshot = matchingEngine.snapshot(symbol, depth);
			responseObserver.onNext(GetOrderBookResponse.newBuilder()
					.setSymbol(symbol)
					.setSnapshot(snapshot)
					.build());
			responseObserver.onCompleted();
		} catch (IllegalArgumentException exception) {
			responseObserver.onError(io.grpc.Status.INVALID_ARGUMENT
					.withDescription(exception.getMessage()).asRuntimeException());
		}
	}

	@Override
	public void getRecentTrades(GetRecentTradesRequest request,
			StreamObserver<GetRecentTradesResponse> responseObserver) {
		try {
			String symbol = requireSymbol(request.getSymbol());
			int limit = querySize(request.getLimit(), DEFAULT_TRADE_LIMIT, "limit");
			List<Trade> trades = matchingEngine.recentTrades(symbol, limit);
			responseObserver.onNext(GetRecentTradesResponse.newBuilder()
					.setSymbol(symbol)
					.addAllTrades(trades)
					.build());
			responseObserver.onCompleted();
		} catch (IllegalArgumentException exception) {
			responseObserver.onError(io.grpc.Status.INVALID_ARGUMENT
					.withDescription(exception.getMessage()).asRuntimeException());
		}
	}

	private Order toOrder(AddOrderRequest request) {
		if (request.getOrderId().isBlank()) {
			throw new IllegalArgumentException("order_id is required");
		}
		if (request.getUserId().isBlank()) {
			throw new IllegalArgumentException("user_id is required");
		}
		if (request.getSymbol().isBlank()) {
			throw new IllegalArgumentException("symbol is required");
		}
		if (request.getSide() != Side.BUY && request.getSide() != Side.SELL) {
			throw new IllegalArgumentException("side must be BUY or SELL");
		}
		if (request.getType() != Type.LIMIT && request.getType() != Type.MARKET) {
			throw new IllegalArgumentException("type must be LIMIT or MARKET");
		}
		if (!Double.isFinite(request.getQuantity()) || request.getQuantity() <= 0) {
			throw new IllegalArgumentException("quantity must be greater than zero");
		}
		if (request.getType() == Type.LIMIT
				&& (!request.hasPrice() || !Double.isFinite(request.getPrice()) || request.getPrice() <= 0)) {
			throw new IllegalArgumentException("limit orders require a price greater than zero");
		}
		if (request.hasPrice() && (!Double.isFinite(request.getPrice()) || request.getPrice() <= 0)) {
			throw new IllegalArgumentException("price must be greater than zero");
		}
		if (request.getTimestamp() < 0) {
			throw new IllegalArgumentException("timestamp must not be negative");
		}

		Order.Builder order = Order.newBuilder()
				.setOrderId(request.getOrderId())
				.setUserId(request.getUserId())
				.setSymbol(request.getSymbol())
				.setSide(request.getSide())
				.setType(request.getType())
				.setQuantity(request.getQuantity())
				.setTimestamp(request.getTimestamp() == 0 ? Instant.now().getEpochSecond() : request.getTimestamp())
				.setStatus(Status.OPEN);

		if (request.hasPrice()) {
			order.setPrice(request.getPrice());
		}
		if (request.hasStopPrice()) {
			order.setStopPrice(request.getStopPrice());
		}
		return order.build();
	}

	private String requireSymbol(String symbol) {
		if (symbol.isBlank()) {
			throw new IllegalArgumentException("symbol is required");
		}
		return symbol;
	}

	private int querySize(int requested, int defaultValue, String name) {
		if (requested < 0 || requested > MAX_QUERY_SIZE) {
			throw new IllegalArgumentException(name + " must be between 0 and " + MAX_QUERY_SIZE);
		}
		return requested == 0 ? defaultValue : requested;
	}
}