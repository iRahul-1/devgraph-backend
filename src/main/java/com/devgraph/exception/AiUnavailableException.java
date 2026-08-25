package com.devgraph.exception;

/** Thrown when the configured LLM provider fails or rejects the request. HTTP 503. */
public class AiUnavailableException extends RuntimeException {

    public AiUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
