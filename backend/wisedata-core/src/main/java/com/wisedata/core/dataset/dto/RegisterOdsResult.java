package com.wisedata.core.dataset.dto;

import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsSyncLog;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RegisterOdsResult {

    private DsDataset dataset;

    /** 全量同步任务日志（状态多为 RUNNING） */
    private DsSyncLog fullSyncLog;
}