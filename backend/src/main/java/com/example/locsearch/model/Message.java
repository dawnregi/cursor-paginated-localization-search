package com.example.locsearch.model;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One localization message, exactly as it appears in the dataset and the API.
 * Timestamps are kept as the ISO-8601 strings we received so they round-trip unchanged.
 * The internal ordering key ({@code seq}) is deliberately NOT part of this type.
 */
public record Message(
        String id,
        String tenant,
        String locale,
        String module,
        String code,
        String message,
        @JsonProperty("created_at") String createdAt,
        @JsonProperty("updated_at") String updatedAt) {
}
