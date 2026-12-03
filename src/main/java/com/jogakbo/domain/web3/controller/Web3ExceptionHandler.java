package com.jogakbo.domain.web3.controller;

import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.global.common.BaseResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/** 안전결제 API 는 앱과 맞춘 WEB3 오류 코드를 쓴다. 나머지 오류는 공통 처리기를 따른다. */
@RestControllerAdvice(basePackageClasses = Web3ExceptionHandler.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class Web3ExceptionHandler {
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, MissingServletRequestPartException.class,
            HttpMediaTypeNotSupportedException.class, MultipartException.class})
    public ResponseEntity<BaseResponse<Void>> invalidRequest(Exception exception) {
        return ResponseEntity.status(Web3ErrorCode.INVALID.getHttpStatus())
                .body(BaseResponse.failure(Web3ErrorCode.INVALID));
    }
}
