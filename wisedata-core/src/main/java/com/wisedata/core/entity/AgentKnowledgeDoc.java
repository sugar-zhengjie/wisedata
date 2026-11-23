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
@ApiModel(description = "Agent知识库文档")
@TableName("agent_knowledge_doc")
public class AgentKnowledgeDoc {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("project_id")
    private Long projectId;

    @TableField("filename")
    @ApiModelProperty(value = "文件名")
    private String filename;

    @TableField("storage_path")
    @ApiModelProperty(value = "存储路径")
    private String storagePath;

    @TableField("agent_id")
    @ApiModelProperty(value = "所属Agent ID")
    private String agentId;

    @TableField("status")
    @ApiModelProperty(value = "处理状态", example = "PENDING")
    private String status;

    @TableField("chunk_count")
    @ApiModelProperty(value = "分块数量")
    private Integer chunkCount;

    @TableField("created_at")
    @ApiModelProperty(value = "创建时间")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    @ApiModelProperty(value = "更新时间")
    private LocalDateTime updatedAt;
}
