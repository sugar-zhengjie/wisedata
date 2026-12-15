package com.wisedata.core.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 模型连通性测试结果。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ModelTestResult {

    private String modelType;

    private String message;
}
