package com.wisedata.core.quality.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class DqAiApplyResult {
    private boolean applied;
    private String message;
    private List<DqCheckView> checks = new ArrayList<>();
}
