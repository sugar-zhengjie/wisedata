package com.wisedata.common.observability;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ProjectContextTaskDecoratorTest {

    @AfterEach
    void tearDown() {
        ProjectContextHolder.clear();
        MDC.clear();
    }

    @Test
    void propagatesProjectContextAndMdcToWorkerThread() throws Exception {
        ProjectContextTaskDecorator decorator = new ProjectContextTaskDecorator();
        ProjectContextHolder.set(new ProjectContext(2L, "test"));
        AtomicReference<Long> seenId = new AtomicReference<>();
        AtomicReference<String> seenMdcProject = new AtomicReference<>();
        var latch = new java.util.concurrent.CountDownLatch(1);

        Runnable task =
                decorator.decorate(
                        () -> {
                            seenId.set(ProjectContextHolder.requireProjectId());
                            seenMdcProject.set(MDC.get(RequestMdc.PROJECT_ID));
                            latch.countDown();
                        });
        new Thread(task).start();
        latch.await();

        assertThat(seenId.get()).isEqualTo(2L);
        assertThat(seenMdcProject.get()).isEqualTo("2");
        assertThat(MDC.get(RequestMdc.PROJECT_ID)).isNull();
    }
}