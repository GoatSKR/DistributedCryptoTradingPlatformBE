package com.sitesh.tradeengine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sitesh.tradeengine.config.EngineProperties;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "spring.grpc.server.port=0")
class TradeengineApplicationTests {

	@Autowired
	private EngineProperties engineProperties;

	@Test
	void loadsEngineSettingsFromDotEnv() {
		assertTrue(engineProperties.devMode());
		assertEquals(9000, engineProperties.port());
		assertEquals("BNBUSDT", engineProperties.symbol());
		assertEquals(new BigDecimal("10000.00"), engineProperties.ltp());
		assertEquals(10000, engineProperties.channelSize());
	}

}
