package com.example.locsearch.exception;

/** An update carries an {@code updated_at} older than the stored version (out-of-order delivery). Returned as HTTP 409. */
public class StaleUpdateException extends RuntimeException {

    public StaleUpdateException(String message) {
        super(message);
    }
}
