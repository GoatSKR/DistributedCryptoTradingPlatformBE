package com.sitesh.tradeengine.persistence;

import org.bson.Document;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

@Component
public final class MongoConnectionVerifier implements InitializingBean {

	private final MongoTemplate mongoTemplate;

	public MongoConnectionVerifier(MongoTemplate mongoTemplate) {
		this.mongoTemplate = mongoTemplate;
	}

	@Override
	public void afterPropertiesSet() {
		try {
			mongoTemplate.executeCommand(new Document("ping", 1));
		} catch (RuntimeException exception) {
			throw new IllegalStateException("Could not connect to MongoDB; refusing to start trade engine", exception);
		}
	}
}