package com.example.platform.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.example.platform.shared.Conflict;
import com.example.platform.shared.DependencyUnavailable;
import com.example.platform.shared.PermissionDenied;
import com.example.platform.shared.ResourceUnavailable;

@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler(DependencyUnavailable.class)
    ProblemDetail unavailable(DependencyUnavailable error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, error.getMessage());
    }

    // Do not disclose whether an inaccessible tenant or resource exists.
    @ExceptionHandler(ResourceUnavailable.class)
    ProblemDetail hidden() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Resource not found");
    }

    @ExceptionHandler(PermissionDenied.class)
    ProblemDetail forbidden(PermissionDenied error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, error.getMessage());
    }

    @ExceptionHandler(Conflict.class)
    ProblemDetail conflict(Conflict error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, error.getMessage());
    }
}
