package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("bi_dashboard_item")
public class BiDashboardItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long dashboardId;
    private Long reportId;
    private Integer rowIndex;
    private Integer colIndex;
    private Integer colSpan;
    /** 这块卡片单独的图形，同一张报表可以在看板上用不同样式出现多次 */
    private String chartType;
    private String chartJson;
    private String narrative;
    private LocalDateTime refreshedAt;
}
