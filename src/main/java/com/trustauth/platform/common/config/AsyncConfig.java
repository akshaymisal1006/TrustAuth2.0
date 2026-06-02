package com.trustauth.platform.common.config;

import org.slf4j.MDC;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Map;
import java.util.concurrent.Executor;

// TrustAuth | Module: common.config | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_14_PERFORMANCE.md
@Configuration
@EnableAsync
@EnableScheduling
@EnableCaching
public class AsyncConfig {

    @Bean
    public TaskDecorator contextCopyingDecorator() {
        return runnable -> {
            Map<String, String> contextMap = MDC.getCopyOfContextMap();
            SecurityContext securityContext = SecurityContextHolder.getContext();
            // Copy authentication to avoid stale reference after JwtAuthFilter clears context
            org.springframework.security.core.Authentication auth =
                    securityContext != null ? securityContext.getAuthentication() : null;
            return () -> {
                try {
                    if (contextMap != null) {
                        MDC.setContextMap(contextMap);
                    }
                    SecurityContext newContext = SecurityContextHolder.createEmptyContext();
                    if (auth != null) {
                        newContext.setAuthentication(auth);
                    }
                    SecurityContextHolder.setContext(newContext);
                    runnable.run();
                } finally {
                    MDC.clear();
                    SecurityContextHolder.clearContext();
                }
            };
        };
    }

    @Bean(name = "authEventExecutor")
    public Executor authEventExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(5);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("auth-event-");
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
        executor.setTaskDecorator(contextCopyingDecorator());
        executor.initialize();
        return executor;
    }
}
