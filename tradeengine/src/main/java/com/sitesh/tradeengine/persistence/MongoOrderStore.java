package com.sitesh.tradeengine.persistence;

import com.sitesh.tradeengine.config.MongoDatabaseProperties;
import com.sitesh.tradeengine.grpc.Order;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.data.mongodb.core.BulkOperations;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
public class MongoOrderStore implements OrderStore {

	private final MongoTemplate mongoTemplate;
	private final MongoDatabaseProperties mongoDatabaseProperties;

	public MongoOrderStore(MongoTemplate mongoTemplate, MongoDatabaseProperties mongoDatabaseProperties) {
		this.mongoTemplate = mongoTemplate;
		this.mongoDatabaseProperties = mongoDatabaseProperties;
	}

	@Override
	public void save(Order order) {
		saveAll(List.of(order));
	}

	@Override
	public void saveAll(List<Order> orders) {
		if (orders.isEmpty()) {
			return;
		}
		Instant now = Instant.now();
		BulkOperations bulk = mongoTemplate.bulkOps(BulkOperations.BulkMode.ORDERED,
				mongoDatabaseProperties.collectionName());
		for (Order order : orders) {
			Query query = Query.query(Criteria.where("_id").is(order.getOrderId()));
			bulk.upsert(query, updateFor(order, now));
		}
		try {
			bulk.execute();
		} catch (DataAccessException exception) {
			throw new OrderPersistenceException(exception);
		}
	}

	private Update updateFor(Order order, Instant now) {
		Update update = new Update()
				.set("order_id", order.getOrderId())
				.set("user_id", order.getUserId())
				.set("symbol", order.getSymbol())
				.set("type", order.getType().name())
				.set("side", order.getSide().name())
				.set("quantity", order.getQuantity())
				.set("filled_quantity", BigDecimal.valueOf(order.getQuantity())
						.subtract(BigDecimal.valueOf(order.getRemainingQuantity())).doubleValue())
				.set("remaining_quantity", order.getRemainingQuantity())
				.set("status", order.getStatus().name())
				.set("timestamp", Date.from(Instant.ofEpochSecond(order.getTimestamp())))
				.set("updated_at", Date.from(now))
				.setOnInsert("created_at", Date.from(now));

		if (order.hasPrice()) {
			update.set("price", order.getPrice());
		} else {
			update.unset("price");
		}
		if (order.hasStopPrice()) {
			update.set("stop_price", order.getStopPrice());
		} else {
			update.unset("stop_price");
		}
		return update;
	}
}