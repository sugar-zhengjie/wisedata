package com.wisedata.core.analytics;

import java.util.regex.Pattern;

public final class AnalyticsBoundaryGuard {

    public static final String CROSS_PROJECT_MESSAGE = "当前只能访问顶栏所选项目的数据。请切换项目后重试，或联系管理员开通权限。";
    public static final String COMPILE_CROSS_PROJECT = "当前项目无权访问该指标/数据集，请切换顶栏项目后重试。";

    private static final Pattern CROSS_PROJECT = Pattern.compile(
            "另一个项目|别的项目|其他项目|切换项目|跨项目|\\w+项目(的|里).*(对比|比较|和)");

    private AnalyticsBoundaryGuard() {
    }

    public static boolean looksCrossProject(String question) {
        if (question == null || question.isBlank()) {
            return false;
        }
        return CROSS_PROJECT.matcher(question).find();
    }
}