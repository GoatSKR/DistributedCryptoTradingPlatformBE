package com.sitesh.tradeengine.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "engine")
public record EngineProperties(boolean devMode, int port, String symbol, BigDecimal ltp, int channelSize) {
}