package com.example.platform.shared;

public final class PermissionDenied extends RuntimeException {
    public PermissionDenied(String message) {
        super(message);
    }
}
