package com.wisedata.core.dataset.dto;

import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsSyncLog;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ImportFileResult {

    private DsDataset dataset;

    private DsSyncLog fullImportLog;
}