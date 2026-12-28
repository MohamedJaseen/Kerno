package com.example.platform.shared;

public final class Conflict extends RuntimeException {
    public Conflict(String message) {
        super(message);
    }
}
