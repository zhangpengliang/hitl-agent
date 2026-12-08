package com.example.hitl.config;

import com.example.hitl.agent.mock.DataWorkerMockModel;
import com.example.hitl.agent.mock.FileWorkerMockModel;
import com.example.hitl.agent.mock.RouterMockModel;
import com.example.hitl.agent.mock.ScriptedChatModel;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * mock 模式下，给每个 Agent 一个行为固定的替身模型，方便离线验证审批链路。
 * 具名 Bean 与 AgentConfig / MultiAgentConfig 里的 @Qualifier 一一对应。
 */
@Configuration
@Profile("mock")
public class MockModelsConfig {

    @Bean("opsModel")
    public ChatModel opsModel() {
        return new ScriptedChatModel();
    }

    @Bean("routerModel")
    public ChatModel routerModel() {
        return new RouterMockModel();
    }

    @Bean("fileModel")
    public ChatModel fileModel() {
        return new FileWorkerMockModel();
    }

    @Bean("dataModel")
    public ChatModel dataModel() {
        return new DataWorkerMockModel();
    }
}
