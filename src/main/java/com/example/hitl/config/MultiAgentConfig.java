package com.example.hitl.config;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.alibaba.cloud.ai.graph.action.InterruptionMetadata.ToolFeedback.FeedbackResult;
import com.alibaba.cloud.ai.graph.agent.AgentTool;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.hook.hip.HumanInTheLoopHook;
import com.alibaba.cloud.ai.graph.agent.hook.hip.ToolConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.example.hitl.agent.tools.FileTools;
import com.example.hitl.agent.tools.SqlTools;

/**
 * 多智能体审批示例：一个父 Agent（协调者）+ 两个子 Agent（文件助手、数据助手）。
 * <p>
 * 关键点：
 * <ul>
 *   <li>子 Agent 通过 {@link AgentTool#getFunctionToolCallback} 变成父 Agent 的工具</li>
 *   <li>每个子 Agent 配各自的 HumanInTheLoopHook，审批策略互不干扰</li>
 *   <li>父、子共享同一个检查点保存器，跨层中断恢复才能对得上</li>
 * </ul>
 */
@Configuration
public class MultiAgentConfig {

    /** 文件助手的审批策略：只拦 write_file */
    @Bean
    public HumanInTheLoopHook fileAgentHook() {
        return HumanInTheLoopHook.builder()
                .approvalOn("write_file", ToolConfig.builder()
                        .description("文件助手请求写入文件，请确认路径与内容")
                        .allowedDecisions(FeedbackResult.APPROVED, FeedbackResult.EDITED, FeedbackResult.REJECTED)
                        .build())
                .build();
    }

    /** 数据助手的审批策略：只拦 execute_sql，且不允许在线改语句 */
    @Bean
    public HumanInTheLoopHook dataAgentHook() {
        return HumanInTheLoopHook.builder()
                .approvalOn("execute_sql", ToolConfig.builder()
                        .description("数据助手请求执行 SQL，请确认")
                        .allowedDecisions(FeedbackResult.APPROVED, FeedbackResult.REJECTED)
                        .build())
                .build();
    }

    /** 子 Agent：文件助手 */
    @Bean
    public ReactAgent fileAgent(@Qualifier("fileModel") ChatModel model,
            BaseCheckpointSaver saver,
            @Qualifier("fileAgentHook") HumanInTheLoopHook hook,
            FileTools fileTools) {
        return ReactAgent.builder()
                .name("file_agent")
                .description("文件助手：负责把内容写入工作目录中的文件。当用户要求写文件、保存内容、生成文档或做会议纪要时使用。")
                .instruction("你是文件助手，负责把内容写入文件。需要写文件时直接调用 write_file。")
                .model(model)
                .methodTools(fileTools)
                .hooks(hook)
                .saver(saver)
                .build();
    }

    /** 子 Agent：数据助手 */
    @Bean
    public ReactAgent dataAgent(@Qualifier("dataModel") ChatModel model,
            BaseCheckpointSaver saver,
            @Qualifier("dataAgentHook") HumanInTheLoopHook hook,
            SqlTools sqlTools) {
        return ReactAgent.builder()
                .name("data_agent")
                .description("数据助手：负责执行 SQL 查询。当用户要求查询、清理、统计订单数据时使用。")
                .instruction("你是数据助手，负责执行 SQL。需要操作数据时直接调用 execute_sql。")
                .model(model)
                .methodTools(sqlTools)
                .hooks(hook)
                .saver(saver)
                .build();
    }

    /** 父 Agent：协调者，把两个子 Agent 当作工具来调用 */
    @Bean
    public ReactAgent multiAgent(@Qualifier("routerModel") ChatModel model,
            BaseCheckpointSaver saver,
            @Qualifier("fileAgent") ReactAgent fileAgent,
            @Qualifier("dataAgent") ReactAgent dataAgent) {
        return ReactAgent.builder()
                .name("multi_agent")
                .description("多智能体协调者")
                .instruction("你是协调者，根据用户需求把任务分配给合适的子助手（文件助手或数据助手）。")
                .model(model)
                .tools(AgentTool.getFunctionToolCallback(fileAgent),
                        AgentTool.getFunctionToolCallback(dataAgent))
                .saver(saver)
                .build();
    }
}
