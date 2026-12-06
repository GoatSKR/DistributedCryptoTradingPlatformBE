package com.sitesh.tradeengine.persistence;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;

class MongoConnectionVerifierTests {

	@Test
	void verifiesMongoConnectionDuringInitialization() {
		MongoTemplate mongoTemplate = mock(MongoTemplate.class);
		MongoConnectionVerifier verifier = new MongoConnectionVerifier(mongoTemplate);

		assertDoesNotThrow(verifier::afterPropertiesSet);
		verify(mongoTemplate).executeCommand(any(Document.class));
	}

	@Test
	void abortsInitializationWhenMongoConnectionFails() {
		MongoTemplate mongoTemplate = mock(MongoTemplate.class);
		when(mongoTemplate.executeCommand(any(Document.class)))
				.thenThrow(new DataAccessResourceFailureException("connection refused"));
		MongoConnectionVerifier verifier = new MongoConnectionVerifier(mongoTemplate);

		IllegalStateException exception = assertThrows(IllegalStateException.class, verifier::afterPropertiesSet);

		assertEquals("Could not connect to MongoDB; refusing to start trade engine", exception.getMessage());
	}
}