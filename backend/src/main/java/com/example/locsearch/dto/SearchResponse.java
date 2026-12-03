package com.example.locsearch.dto;

import java.util.List;

import com.example.locsearch.model.Message;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** {@code next_cursor} is null when this is the last page. */
public record SearchResponse(
        List<Message> items,
        @JsonProperty("next_cursor") @JsonInclude(JsonInclude.Include.ALWAYS) String nextCursor,
        int limit) {
}
