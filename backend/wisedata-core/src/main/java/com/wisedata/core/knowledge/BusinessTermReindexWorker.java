package com.wisedata.core.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.core.config.KnowledgeTermReindexProperties;
import com.wisedata.core.entity.BizKnowledgeTerm;
import com.wisedata.core.mapper.BizKnowledgeTermMapper;
import com.wisedata.core.platform.PlatformJobService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class BusinessTermReindexWorker {

    private final BizKnowledgeTermMapper termMapper;
    private final BusinessKnowledgeService businessKnowledgeService;
    private final PlatformJobService platformJobService;
    private final KnowledgeTermReindexProperties properties;

    @Async("knowledgeDocExecutor")
    public void run(Long platformJobId, long projectId, ProjectContext projectContext) {
        if (projectContext != null) {
            ProjectContextHolder.set(projectContext);
        }
        try {
            platformJobService.markRunning(platformJobId);
            List<BizKnowledgeTerm> terms = termMapper.selectList(new LambdaQueryWrapper<BizKnowledgeTerm>()
                    .eq(BizKnowledgeTerm::getProjectId, projectId)
                    .orderByAsc(BizKnowledgeTerm::getId));
            int total = terms.size();
            int vectorized = 0;
            int failed = 0;
            List<String> errors = new ArrayList<>();
            int batchSize = Math.max(1, properties.getBatchSize());

            log.info("术语向量化作业开始 jobId={} projectId={} total={}", platformJobId, projectId, total);
            platformJobService.updateProgress(platformJobId,
                    String.format("进行中：0/%d（每批 %d 条，限流保护）", total, batchSize));

            for (int i = 0; i < terms.size(); i++) {
                BizKnowledgeTerm term = terms.get(i);
                boolean ok = vectorizeWithRetry(term, errors);
                if (ok) {
                    vectorized++;
                } else {
                    failed++;
                }
                int done = i + 1;
                if (done % batchSize == 0 && done < terms.size()) {
                    platformJobService.updateProgress(platformJobId,
                            String.format("进行中：%d/%d，成功 %d，失败 %d", done, total, vectorized, failed));
                    sleepQuiet(properties.getBatchDelayMs());
                }
            }

            String summary = String.format("完成：成功 %d/%d，失败 %d", vectorized, total, failed);
            if (!errors.isEmpty()) {
                summary += "；摘要：" + String.join(" | ", errors.stream().limit(5).toList());
            }
            log.info("术语向量化作业结束 jobId={} {}", platformJobId, summary);
            JobRunStatus status = failed > 0 && vectorized == 0 ? JobRunStatus.FAILED : JobRunStatus.SUCCESS;
            platformJobService.markFinished(platformJobId, status, summary);
        } catch (Exception e) {
            log.error("术语向量化作业异常 jobId={}", platformJobId, e);
            platformJobService.markFinished(platformJobId, JobRunStatus.FAILED, e.getMessage());
        } finally {
            ProjectContextHolder.clear();
        }
    }

    private boolean vectorizeWithRetry(BizKnowledgeTerm term, List<String> errors) {
        int attempts = 0;
        int max = Math.max(1, properties.getMaxRetriesPerTerm());
        while (attempts < max) {
            attempts++;
            try {
                businessKnowledgeService.reindexOne(term);
                return true;
            } catch (Exception e) {
                if (EmbeddingApiThrottle.isRateLimited(e) && attempts < max) {
                    log.warn("术语 id={} 嵌入限流，{}ms 后重试 ({}/{})",
                            term.getId(), properties.getRateLimitBackoffMs(), attempts, max);
                    sleepQuiet(properties.getRateLimitBackoffMs());
                    continue;
                }
                if (errors.size() < 20) {
                    errors.add("id=" + term.getId() + " " + term.getTerm() + ": " + shorten(e.getMessage()));
                }
                log.warn("术语向量化失败 id={} term={}: {}", term.getId(), term.getTerm(), e.getMessage());
                return false;
            }
        }
        return false;
    }

    private static boolean isRateLimited(Throwable e) {
        Throwable cur = e;
        while (cur != null) {
            String msg = cur.getMessage();
            if (msg != null && (msg.contains("429") || msg.contains("request limit"))) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    private static String shorten(String msg) {
        if (msg == null) {
            return "unknown";
        }
        return msg.length() > 200 ? msg.substring(0, 200) + "…" : msg;
    }

    private static void sleepQuiet(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}