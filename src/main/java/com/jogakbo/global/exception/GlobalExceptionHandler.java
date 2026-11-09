package com.jogakbo.global.exception;

import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.domain.auth.exception.RetryAfterException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MissingServletRequestParameterException;

import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(CustomException.class)
    public ResponseEntity<BaseResponse<Void>> handleCustomException(CustomException exception) {
        if (exception instanceof RetryAfterException retry) {
            return ResponseEntity.status(retry.getErrorCode().getHttpStatus())
                    .header("Retry-After", Long.toString(retry.getRetryAfterSeconds()))
                    .body(BaseResponse.failure(retry.getErrorCode().getCode(), retry.getMessage()));
        }
        return errorResponse(exception.getErrorCode());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<BaseResponse<Void>> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception
    ) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .distinct()
                .collect(Collectors.joining(", "));

        return errorResponse(
                GlobalErrorCode.INVALID_INPUT_VALUE,
                message.isBlank() ? GlobalErrorCode.INVALID_INPUT_VALUE.getMessage() : message
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<BaseResponse<Void>> handleHttpMessageNotReadable(
            HttpMessageNotReadableException exception
    ) {
        return errorResponse(GlobalErrorCode.MALFORMED_REQUEST);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<BaseResponse<Void>> handleInvalidArgument(IllegalArgumentException exception) {
        return errorResponse(GlobalErrorCode.INVALID_INPUT_VALUE, exception.getMessage());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<BaseResponse<Void>> handleMissingParameter(MissingServletRequestParameterException exception) {
        return errorResponse(GlobalErrorCode.INVALID_INPUT_VALUE, exception.getParameterName() + ": 필수입니다.");
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<BaseResponse<Void>> handleConstraintViolation(
            ConstraintViolationException exception
    ) {
        String message = exception.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .distinct()
                .collect(Collectors.joining(", "));

        return errorResponse(
                GlobalErrorCode.CONSTRAINT_VIOLATION,
                message.isBlank() ? GlobalErrorCode.CONSTRAINT_VIOLATION.getMessage() : message
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<BaseResponse<Void>> handleUnexpectedException(Exception exception) {
        log.error("예상하지 못한 서버 오류가 발생했습니다.", exception);
        return errorResponse(GlobalErrorCode.INTERNAL_SERVER_ERROR);
    }

    private ResponseEntity<BaseResponse<Void>> errorResponse(BaseErrorCode errorCode) {
        return errorResponse(errorCode, errorCode.getMessage());
    }

    private ResponseEntity<BaseResponse<Void>> errorResponse(BaseErrorCode errorCode, String message) {
        return ResponseEntity
                .status(errorCode.getHttpStatus())
                .body(BaseResponse.failure(errorCode.getCode(), message));
    }
}
