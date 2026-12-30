package com.wisedata.core.analytics;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * 问数 LLM 调用走独立有界线程池。超时后调用方先返回，许可要等模型调用真正结束才释放，
 * 避免超时请求继续占满模型配额。
 */
@Component
public class AskLlmCallSupport {

    private final ExecutorService executor;

    public AskLlmCallSupport(@Qualifier("askLlmExecutor") ExecutorService executor) {
        this.executor = executor;
    }

    public String call(Supplier<String> action, int timeoutSec) throws TimeoutException, Exception {
        Future<String> future;
        try {
            future = executor.submit(action::get);
        } catch (RejectedExecutionException ex) {
            throw new IllegalStateException("问数模型调用繁忙，请稍后重试", ex);
        }
        try {
            return future.get(Math.max(1, timeoutSec), TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            future.cancel(true);
            throw ex;
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            if (cause instanceof Exception e) {
                throw e;
            }
            throw new IllegalStateException(cause);
        }
    }
}
