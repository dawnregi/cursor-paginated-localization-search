package com.example.locsearch.exception;

/** The cursor is malformed, modified, issued with another key, or bound to different filters. Returned as HTTP 400. */
public class InvalidCursorException extends RuntimeException {

    public InvalidCursorException(String message) {
        super(message);
    }
}
