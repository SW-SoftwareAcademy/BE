package com.jogakbo.global.exception;

import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.domain.auth.exception.RetryAfterException;
import com.jogakbo.domain.file.exception.FileErrorCode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(CustomException.class)
    public ResponseEntity<BaseResponse<Object>> handleCustomException(CustomException exception) {
        BaseErrorCode code = exception.getErrorCode();
        var response = ResponseEntity.status(code.getHttpStatus());
        if (exception instanceof RetryAfterException retry) {
            response.header("Retry-After", Long.toString(retry.getRetryAfterSeconds()));
        }
        return response.body(BaseResponse.failure(code.getCode(), exception.getMessage(), exception.getData()));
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

    @ExceptionHandler(InvalidInputException.class)
    public ResponseEntity<BaseResponse<Void>> handleInvalidInput(InvalidInputException exception) {
        return errorResponse(GlobalErrorCode.INVALID_INPUT_VALUE, exception.getMessage());
    }

    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public ResponseEntity<BaseResponse<Void>> handleTypeMismatch(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException exception) {
        return errorResponse(GlobalErrorCode.INVALID_INPUT_VALUE, exception.getName() + ": 형식을 확인해 주세요.");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<BaseResponse<Void>> handleMissingParameter(MissingServletRequestParameterException exception) {
        return errorResponse(GlobalErrorCode.INVALID_INPUT_VALUE, exception.getParameterName() + ": 필수입니다.");
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<BaseResponse<Void>> handleMissingPart(MissingServletRequestPartException exception) {
        return errorResponse(GlobalErrorCode.INVALID_INPUT_VALUE, exception.getRequestPartName() + ": 필수입니다.");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<BaseResponse<Void>> handleUploadSizeExceeded(MaxUploadSizeExceededException exception) {
        return errorResponse(FileErrorCode.FILE_TOO_LARGE);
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
