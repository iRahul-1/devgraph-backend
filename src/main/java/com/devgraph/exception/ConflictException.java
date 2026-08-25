package com.devgraph.exception;

/** Thrown when a request conflicts with existing state, e.g. a duplicate email. HTTP 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
