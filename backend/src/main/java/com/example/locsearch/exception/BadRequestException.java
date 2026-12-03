package com.example.locsearch.exception;

import lombok.Getter;

/** A client error with a stable machine-readable {@code code}, returned as HTTP 400. */
@Getter
public class BadRequestException extends RuntimeException {

    private final String code;

    public BadRequestException(String code, String message) {
        super(message);
        this.code = code;
    }
}
