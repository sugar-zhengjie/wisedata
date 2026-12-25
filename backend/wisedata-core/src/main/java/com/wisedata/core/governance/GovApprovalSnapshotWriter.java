package com.wisedata.core.governance;

import com.wisedata.core.entity.GovApproval;

/**
 * 提交审批后写入 {@code gov_approval.payload_json}；由 server 模块提供实现。
 */
public interface GovApprovalSnapshotWriter {

    void captureSnapshot(GovApproval approval);
}