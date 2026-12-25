package com.wisedata.harness.orchestration;

import com.wisedata.common.event.EtlFlowRunCompletedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EtlCompletionResumeCoordinator {

    private final ObjectProvider<EtlCompletionResumeHandler> resumeHandler;

    @Async("plannerResumeExecutor")
    @EventListener
    public void onEtlFlowCompleted(EtlFlowRunCompletedEvent event) {
        resumeHandler.ifAvailable(h -> h.onEtlFlowCompleted(event));
    }
}