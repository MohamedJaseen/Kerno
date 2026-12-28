package com.example.platform.shared;

public final class DependencyUnavailable extends RuntimeException {
    public DependencyUnavailable(Throwable cause) {
        super("Service temporarily unavailable", cause);
    }
}
