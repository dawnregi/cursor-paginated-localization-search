package com.example.locsearch.exception;

/** An update tried to change a field that must stay fixed for the pagination guarantee (spec.md 3.3). Returned as HTTP 409. */
public class ImmutableFieldException extends RuntimeException {

    public ImmutableFieldException(String message) {
        super(message);
    }
}
