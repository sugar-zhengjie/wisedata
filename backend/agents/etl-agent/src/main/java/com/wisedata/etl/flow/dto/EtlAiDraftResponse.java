package com.wisedata.etl.flow.dto;

import com.wisedata.core.entity.EtlFlow;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class EtlAiDraftResponse {

    private EtlFlow flow;
    private String conversationSessionKey;
    private List<String> warnings;
    private String clarifyHint;
    /** 未自动 save 时（对话改图）返回草案供前端应用 */
    private FlowSaveRequest draftGraph;
}