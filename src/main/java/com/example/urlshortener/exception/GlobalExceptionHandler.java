package com.example.urlshortener.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(RuntimeException.class)
    public ProblemDetail handleRuntimeException(RuntimeException ex) {
        String message = ex.getMessage();
        if (message != null && message.startsWith("No URL found for code:")) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, message);
        } else if (message != null && message.startsWith("Custom alias already in use:")) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, message);
        } else if (message != null && message.startsWith("Short URL has expired:")) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.GONE, message);
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, message);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    }
}
