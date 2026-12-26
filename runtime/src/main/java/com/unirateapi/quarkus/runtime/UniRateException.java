package com.unirateapi.quarkus.runtime;

/**
 * Thrown for every UniRate failure. {@link #status()} is the HTTP status, or 0 for
 * network and parse errors. Messages never contain the request URL, because the URL
 * carries the API key.
 */
public class UniRateException extends RuntimeException {

    private final int status;

    public UniRateException(String message, int status) {
        super(message);
        this.status = status;
    }

    public UniRateException(String message, int status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
