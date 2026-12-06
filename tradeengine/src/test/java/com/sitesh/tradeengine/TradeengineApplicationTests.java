package com.sitesh.tradeengine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sitesh.tradeengine.config.EngineProperties;
import com.sitesh.tradeengine.config.MongoDatabaseProperties;
import com.sitesh.tradeengine.persistence.MongoConnectionVerifier;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {"spring.grpc.server.port=0", "management.health.mongo.enabled=false",
		"MONGODB_URI=mongodb://localhost:27017/tradeengine", "MONGODB_DATABASE=trading_orders",
		"MONGODB_COLLECTION_NAME=orders"})
class TradeengineApplicationTests {

	@MockitoBean
	private MongoConnectionVerifier mongoConnectionVerifier;

	@Autowired
	private EngineProperties engineProperties;

	@Autowired
	private MongoDatabaseProperties mongoDatabaseProperties;

	@Test
	void loadsEngineSettingsFromDotEnv() {
		assertTrue(engineProperties.devMode());
		assertEquals(9000, engineProperties.port());
		assertEquals("BNBUSDT", engineProperties.symbol());
		assertEquals(new BigDecimal("10000.00"), engineProperties.ltp());
		assertEquals(10000, engineProperties.channelSize());
		assertEquals("mongodb://localhost:27017/tradeengine", mongoDatabaseProperties.url());
		assertEquals("trading_orders", mongoDatabaseProperties.name());
		assertEquals("orders", mongoDatabaseProperties.collectionName());
	}

}
