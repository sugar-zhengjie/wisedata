package com.wisedata.common.context;

/**
 * @param projectId   项目主键
 * @param projectCode 项目编码（用于物理表前缀）
 */
public record ProjectContext(Long projectId, String projectCode) {
}