package com.sitesh.tradeengine.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "mongo-database")
public record MongoDatabaseProperties(String url, String name, String collectionName) {
}