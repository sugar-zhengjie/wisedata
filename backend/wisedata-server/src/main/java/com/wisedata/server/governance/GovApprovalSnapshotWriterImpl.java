package com.wisedata.server.governance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.governance.GovApprovalSnapshotWriter;
import com.wisedata.core.governance.dto.GovApprovalReviewView;
import com.wisedata.core.mapper.GovApprovalMapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class GovApprovalSnapshotWriterImpl implements GovApprovalSnapshotWriter {

    private final GovApprovalReviewService reviewService;
    private final GovApprovalMapper approvalMapper;
    private final ObjectMapper objectMapper;

    @Override
    public void captureSnapshot(GovApproval approval) {
        if (approval == null || approval.getId() == null) {
            return;
        }
        GovApprovalReviewView view = reviewService.build(approval);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", view.getTitle());
        payload.put("dslJson", view.getDslJson());
        payload.put("sqlPreview", view.getSqlPreview());
        payload.put("compileNote", view.getCompileNote());
        try {
            String json = objectMapper.writeValueAsString(payload);
            approvalMapper.update(null, new LambdaUpdateWrapper<GovApproval>()
                    .eq(GovApproval::getId, approval.getId())
                    .set(GovApproval::getPayloadJson, json));
        } catch (Exception ex) {
            log.warn("approval snapshot update failed id={}: {}", approval.getId(), ex.getMessage());
        }
    }
}