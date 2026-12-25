package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@ApiModel(description = "数据源")
@TableName("ds_datasource")
public class DsDatasource {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("project_id")
    private Long projectId;

    @TableField("name")
    @ApiModelProperty(value = "数据源名称")
    private String name;

    @TableField("type")
    @ApiModelProperty(value = "数据源类型", example = "MYSQL, PGSQL, DORIS")
    private String type;

    @TableField("jdbc_url")
    @ApiModelProperty(value = "JDBC连接地址")
    private String jdbcUrl;

    @TableField("username")
    @ApiModelProperty(value = "用户名")
    private String username;

    @TableField("password_cipher")
    @ApiModelProperty(value = "密码密文")
    private String passwordCipher;

    @TableField("remark")
    @ApiModelProperty(value = "备注")
    private String remark;

    @TableField("enabled")
    @ApiModelProperty(value = "是否启用")
    private Boolean enabled;

    @TableField("created_at")
    @ApiModelProperty(value = "创建时间")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    @ApiModelProperty(value = "更新时间")
    private LocalDateTime updatedAt;
}
