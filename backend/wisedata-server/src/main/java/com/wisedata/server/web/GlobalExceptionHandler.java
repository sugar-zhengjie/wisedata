package com.wisedata.server.web;



import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.R;
import org.slf4j.MDC;

import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;

import org.springframework.web.bind.annotation.ExceptionHandler;

import org.springframework.web.bind.annotation.ResponseStatus;

import org.springframework.web.bind.annotation.RestControllerAdvice;

import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.io.IOException;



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
     * 客户端在响应写完前断开（刷新、关标签、切路由、取消请求等），非服务端缺陷。
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleClientDisconnected(AsyncRequestNotUsableException ex) {
        if (log.isDebugEnabled()) {
            log.debug("Client disconnected before response completed requestId={}: {}",
                    MDC.get("requestId"), ex.getMessage());
        }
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
        if (isBenignClientDisconnect(ex)) {
            log.debug("Client disconnected requestId={}: {}", MDC.get("requestId"), ex.getMessage());
            return R.fail(499, "client closed request");
        }

        log.error("Unhandled exception requestId={}", MDC.get("requestId"), ex);

        return R.fail(500, "internal server error");

    }

    private static boolean isBenignClientDisconnect(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof AsyncRequestNotUsableException) {
                return true;
            }
            String name = t.getClass().getName();
            if (name.contains("ClientAbortException")) {
                return true;
            }
            if (t instanceof IOException io) {
                String msg = io.getMessage();
                if (msg != null && (msg.contains("Connection reset") || msg.contains("Broken pipe"))) {
                    return true;
                }
            }
        }
        return false;
    }

}

