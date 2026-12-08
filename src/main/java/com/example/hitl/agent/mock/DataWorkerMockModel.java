package com.example.hitl.agent.mock;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;

import java.util.List;

/**
 * 数据子 Agent 的替身模型：永远先产出一次 execute_sql 调用，验证 SQL 类审批链路。
 */
public class DataWorkerMockModel extends ScriptedBaseModel {

    @Override
    protected AssistantMessage.ToolCall plan(List<Message> messages) {
        return toolCall("execute_sql", "{\"query\":\"DELETE FROM orders WHERE amount < 100\"}");
    }

    @Override
    protected String finish(String toolResult) {
        return "（数据助手）" + toolResult;
    }
}
