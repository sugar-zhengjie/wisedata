package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@ApiModel(description = "AI模型配置")
@TableName("ai_model_config")
public class AiModelConfig {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("project_id")
    @ApiModelProperty(value = "所属项目 ID")
    private Long projectId;

    @TableField("name")
    @ApiModelProperty(value = "配置名称")
    private String name;

    @TableField("model_type")
    @ApiModelProperty(value = "模型类型", example = "CHAT, EMBEDDING, RERANK")
    private String modelType;

    @TableField("provider")
    @ApiModelProperty(value = "模型提供商")
    private String provider;

    @TableField("base_url")
    @ApiModelProperty(value = "API基础地址")
    private String baseUrl;

    @JsonIgnore
    @TableField("api_key_cipher")
    @ApiModelProperty(value = "API Key密文", hidden = true)
    private String apiKeyCipher;

    @TableField(exist = false)
    @ApiModelProperty(value = "API Key明文，查询与保存后回显")
    private String apiKey;

    @TableField("model_name")
    @ApiModelProperty(value = "模型名称")
    private String modelName;

    @TableField("extra_params")
    @ApiModelProperty(value = "扩展参数 JSON", notes = "temperature/maxTokens/topP/dimensions/vectorTableName 等")
    private String extraParams;

    @TableField("is_default")
    @ApiModelProperty(value = "是否默认模型")
    private Boolean isDefault;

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
