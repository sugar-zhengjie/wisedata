package com.wisedata.common.i18n;

import com.wisedata.common.exception.BizException;
import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 返回给终端用户的中文/英文文案（不暴露英文堆栈与框架原始消息）。
 */
public final class UserFacingMessages {

    private UserFacingMessages() {
    }

    public static String internalServerError() {
        return internalServerError(RequestLocaleHolder.get());
    }

    public static String internalServerError(Locale locale) {
        return english(locale)
                ? "Something went wrong. Please try again later."
                : "服务内部错误，请稍后重试。";
    }

    public static String clientClosedRequest() {
        return english(RequestLocaleHolder.get())
                ? "Request was cancelled."
                : "请求已取消。";
    }

    public static String uploadTooLarge() {
        return english(RequestLocaleHolder.get())
                ? "Upload exceeds the server size limit. Use chunked upload for large files."
                : "上传文件超过服务端大小限制，请刷新页面后使用分片上传。";
    }

    public static String askWorkflowFailed(Throwable cause) {
        return askWorkflowFailed(RequestLocaleHolder.get(), cause);
    }

    public static String askWorkflowFailed(Locale locale, Throwable cause) {
        return switch (classifyAskWorkflow(cause)) {
            case CHECKPOINT ->
                    english(locale)
                            ? "Ask workflow could not save its state. Please retry, or turn off graph checkpoint and ask again."
                            : "问数编排状态保存失败，请重试；若仍失败，可在配置中关闭 Graph 澄清断点续答后重新提问。";
            case NO_AGENT_RESPONSE ->
                    english(locale)
                            ? "Ask workflow finished without a result. Please retry."
                            : "问数编排未生成有效结果，请重试。";
            default ->
                    english(locale)
                            ? "Ask workflow failed. Please retry in a moment."
                            : "问数编排执行失败，请稍后重试。";
        };
    }

    /** ETL 建仓草案生成失败（优先使用 BizException 中文说明）。 */
    public static String etlMaterializeFailed(Throwable cause) {
        return etlMaterializeFailed(RequestLocaleHolder.get(), cause);
    }

    public static String etlMaterializeFailed(Locale locale, Throwable cause) {
        for (Throwable t = cause; t != null; t = t.getCause()) {
            if (t instanceof BizException biz && StringUtils.hasText(biz.getMessage())) {
                return biz.getMessage().trim();
            }
        }
        return english(locale)
                ? "Failed to generate the warehouse ETL draft. Open ETL flows to fix the graph or ask again."
                : "自动生成建仓 ETL 草案失败。问数结果仍可用；请到 ETL 流程页检查或调整 DAG，也可修改问题后重新建仓。";
    }

    private static AskWorkflowErrorKind classifyAskWorkflow(Throwable cause) {
        for (Throwable t = cause; t != null; t = t.getCause()) {
            String msg = t.getMessage();
            if (msg != null) {
                if (msg.contains("Cannot encode checkpoint")) {
                    return AskWorkflowErrorKind.CHECKPOINT;
                }
                if (msg.contains("ask workflow graph ended without AgentResponse")) {
                    return AskWorkflowErrorKind.NO_AGENT_RESPONSE;
                }
            }
            if (t instanceof IllegalStateException && msg != null && msg.contains("AgentResponse")) {
                return AskWorkflowErrorKind.NO_AGENT_RESPONSE;
            }
        }
        return AskWorkflowErrorKind.GENERIC;
    }

    private static boolean english(Locale locale) {
        return locale != null && Locale.ENGLISH.getLanguage().equals(locale.getLanguage());
    }

    private enum AskWorkflowErrorKind {
        CHECKPOINT,
        NO_AGENT_RESPONSE,
        GENERIC
    }
}