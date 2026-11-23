package com.wisedata.harness.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("harness_eval_golden_run")
public class HarnessEvalGoldenRun {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long goldenId;
    private String actualReply;
    private Double similarity;
    private Boolean passed;
    private LocalDateTime ranAt;
}