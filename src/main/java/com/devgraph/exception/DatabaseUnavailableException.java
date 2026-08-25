package com.devgraph.exception;

/**
 * Thrown when CognoDB cannot be reached or a query fails at the driver level.
 * Rendered as HTTP 503 with a generic message so that connection strings,
 * credentials and internal driver details are never leaked to clients.
 */
public class DatabaseUnavailableException extends RuntimeException {

    public DatabaseUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
