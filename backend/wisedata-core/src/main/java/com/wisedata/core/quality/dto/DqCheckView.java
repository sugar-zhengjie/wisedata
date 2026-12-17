package com.wisedata.core.quality.dto;

import com.wisedata.core.entity.DqCheck;
import lombok.Data;

@Data
public class DqCheckView {
    private DqCheck check;
    private String summary;
    private String lastStatus;
    private String lastDetail;
}
