package com.example.locsearch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed application settings (prefix {@code app}).
 *
 * @param dataFile     path to messages.jsonl loaded at startup
 * @param cursorSecret key material for cursor encryption; required, no default on purpose
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(String dataFile, String cursorSecret) {
}
