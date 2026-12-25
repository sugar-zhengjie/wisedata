package com.wisedata.etl.flow.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EtlSchemaColumnDto {
    private String name;
    private String type;
}