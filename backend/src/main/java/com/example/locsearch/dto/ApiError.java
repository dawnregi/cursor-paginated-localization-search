package com.example.locsearch.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Uniform error body: a stable machine-readable code plus a human-readable message. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(String error, String message, List<String> details) {

    public ApiError(String error, String message) {
        this(error, message, List.of());
    }
}
