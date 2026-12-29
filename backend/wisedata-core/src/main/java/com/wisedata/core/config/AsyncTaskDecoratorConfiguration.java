package com.wisedata.core.config;

import com.wisedata.common.observability.MdcTaskDecorator;
import com.wisedata.common.observability.ProjectContextTaskDecorator;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.core.task.support.CompositeTaskDecorator;

import java.util.List;

/**
 * Spring Boot 4 支持多 {@link TaskDecorator} Bean；自定义线程池统一注入 {@code wiseDataAsyncTaskDecorator}。
 */
@Configuration
public class AsyncTaskDecoratorConfiguration {

    @Bean
    @Qualifier("mdcTaskDecorator")
    TaskDecorator mdcTaskDecorator() {
        return new MdcTaskDecorator();
    }

    @Bean
    @Qualifier("projectContextTaskDecorator")
    TaskDecorator projectContextTaskDecorator() {
        return new ProjectContextTaskDecorator();
    }

    @Bean
    TaskDecorator wiseDataAsyncTaskDecorator(
            @Qualifier("mdcTaskDecorator") TaskDecorator mdc,
            @Qualifier("projectContextTaskDecorator") TaskDecorator projectContext) {
        return new CompositeTaskDecorator(List.of(mdc, projectContext));
    }
}