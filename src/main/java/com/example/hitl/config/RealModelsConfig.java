package com.example.hitl.config;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * 真实模型模式下，四个具名模型 Bean 都指向同一个自动配置的 ChatModel，
 * 这样 Agent 里的 @Qualifier 在真实模型下也能解析。
 */
@Configuration
@Profile("!mock")
public class RealModelsConfig {

    private final ChatModel delegate;

    public RealModelsConfig(ChatModel delegate) {
        this.delegate = delegate;
    }

    @Bean("opsModel")
    public ChatModel opsModel() {
        return delegate;
    }

    @Bean("routerModel")
    public ChatModel routerModel() {
        return delegate;
    }

    @Bean("fileModel")
    public ChatModel fileModel() {
        return delegate;
    }

    @Bean("dataModel")
    public ChatModel dataModel() {
        return delegate;
    }
}
