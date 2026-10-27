package com.dataagent.common.exception;

public class BizException extends RuntimeException {

    private final int code;

    /**
     * 构造默认 400 码的业务异常。
     *
     * @param message 错误消息
     */
    public BizException(String message) {
        this(400, message);
    }

    /**
     * 构造指定错误码的业务异常。
     *
     * @param code    错误码
     * @param message 错误消息
     */
    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * 获取业务错误码。
     *
     * @return 错误码
     */
    public int getCode() {
        return code;
    }
}
