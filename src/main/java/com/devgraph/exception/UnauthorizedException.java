package com.devgraph.exception;

/** Thrown when credentials are missing or invalid. HTTP 401. */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
