package com.sitesh.tradeengine;

import com.sitesh.tradeengine.config.EngineProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(EngineProperties.class)
public class TradeengineApplication {

	public static void main(String[] args) {
		SpringApplication.run(TradeengineApplication.class, args);
	}

}
