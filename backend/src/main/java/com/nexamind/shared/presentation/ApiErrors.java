package com.nexamind.shared.presentation;

import com.nexamind.shared.Conflict;
import com.nexamind.shared.DependencyUnavailable;
import com.nexamind.shared.PermissionDenied;
import com.nexamind.shared.ResourceUnavailable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ProblemDetail uploadTooLarge() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, "File exceeds the upload size limit.");
    }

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
