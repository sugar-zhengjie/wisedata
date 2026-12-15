package com.wisedata.server.web;



import com.wisedata.common.exception.BizException;

import com.wisedata.common.web.R;

import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;

import org.springframework.web.bind.annotation.ExceptionHandler;

import org.springframework.web.bind.annotation.ResponseStatus;

import org.springframework.web.bind.annotation.RestControllerAdvice;

import org.springframework.web.multipart.MaxUploadSizeExceededException;



@Slf4j

@RestControllerAdvice

public class GlobalExceptionHandler {



    /**
     * 处理业务异常，返回对应错误码与消息。
     *
     * @param ex 业务异常
     * @return 失败响应
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
    public R<Void> handleMaxUpload(MaxUploadSizeExceededException ex) {
        log.warn("Upload too large: {}", ex.getMessage());
        return R.fail(
                413,
                "upload exceeds server multipart limit; refresh the UI and use chunked upload "
                        + "(/api/knowledge/docs/uploads) for large knowledge documents");
    }

    @ExceptionHandler(BizException.class)

    @ResponseStatus(HttpStatus.BAD_REQUEST)

    public R<Void> handleBiz(BizException ex) {

        log.warn("Business error [{}]: {}", ex.getCode(), ex.getMessage(), ex);

        return R.fail(ex.getCode(), ex.getMessage());

    }



    /**
     * 处理未捕获的系统异常，记录日志并返回通用错误。
     *
     * @param ex 异常
     * @return 500 失败响应
     */
    @ExceptionHandler(Exception.class)

    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)

    public R<Void> handleOther(Exception ex) {

        log.error("Unhandled exception", ex);

        return R.fail(500, "internal server error");

    }

}

