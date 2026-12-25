package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.governance.GovernanceService;
import com.wisedata.core.governance.dto.GovApprovalReviewView;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.server.governance.GovApprovalReviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/governance")
@RequiredArgsConstructor
public class GovernanceController {

    private final GovernanceService governanceService;
    private final GovApprovalReviewService approvalReviewService;

    @GetMapping("/approvals/pending")
    public R<PageResult<GovApproval>> pending(@RequestParam(defaultValue = "1") Long page,
                                              @RequestParam(defaultValue = "20") Long size) {
        return R.ok(governanceService.pagePending(PageQuery.of(page, size)));
    }

    @GetMapping("/approvals/pending/review")
    public R<PageResult<GovApprovalReviewView>> pendingWithReview(@RequestParam(defaultValue = "1") Long page,
                                                                  @RequestParam(defaultValue = "20") Long size) {
        return pageApprovalsReview(page, size, "pending");
    }

    @GetMapping("/approvals/review")
    public R<PageResult<GovApprovalReviewView>> pageApprovalsReview(
            @RequestParam(defaultValue = "1") Long page,
            @RequestParam(defaultValue = "20") Long size,
            @RequestParam(defaultValue = "pending") String status) {
        PageResult<GovApproval> pageData = governanceService.pageApprovals(PageQuery.of(page, size), status);
        List<GovApprovalReviewView> views = pageData.getRecords().stream()
                .map(approvalReviewService::build)
                .toList();
        return R.ok(PageResult.of(pageData.getTotal(), pageData.getPage(), pageData.getSize(), views));
    }

    @GetMapping("/approvals/{id}/review")
    public R<GovApprovalReviewView> review(@PathVariable Long id) {
        GovApproval approval = governanceService.requireApproval(id);
        return R.ok(approvalReviewService.build(approval));
    }

    @PostMapping("/approvals/{id}/decide")
    public R<GovApproval> decide(@PathVariable Long id,
                                 @RequestParam boolean approve,
                                 @RequestParam(required = false) String decidedBy,
                                 @RequestParam(required = false) String comment) {
        String actor = StringUtils.hasText(decidedBy) ? decidedBy
                : (UserContextHolder.currentUsername() != null ? UserContextHolder.currentUsername() : "admin");
        return R.ok(governanceService.decide(id, approve, actor, comment));
    }

    @GetMapping("/validate/metrics")
    public R<Map<String, Object>> validate() {
        return R.ok(governanceService.validateMetrics());
    }
}