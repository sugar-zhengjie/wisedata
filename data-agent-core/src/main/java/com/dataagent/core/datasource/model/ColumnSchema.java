package com.dataagent.core.datasource.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ColumnSchema {

    private String name;
    private String type;
    private boolean nullable;
    private String comment;
}
