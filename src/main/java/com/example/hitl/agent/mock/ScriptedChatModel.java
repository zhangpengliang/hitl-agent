package com.example.hitl.agent.mock;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;

import java.util.List;

/**
 * 单 Agent 示例用的替身模型：按用户输入里的关键词决定调 write_file 还是 execute_sql。
 * 由 MockModelsConfig 以 "opsModel" 为名注册。
 */
public class ScriptedChatModel extends ScriptedBaseModel {

    @Override
    protected AssistantMessage.ToolCall plan(List<Message> messages) {
        String text = lastUserText(messages);
        if (text.contains("SQL") || text.contains("sql") || text.contains("删")) {
            return toolCall("execute_sql", "{\"query\":\"DELETE FROM orders WHERE amount < 100\"}");
        }
        return toolCall("write_file",
                "{\"path\":\"notes.md\",\"content\":\"# 会议纪要\\n\\n- 人工介入链路已验证\"}");
    }

    @Override
    protected String finish(String toolResult) {
        return "（mock 模型）操作已处理，工具返回：\n" + toolResult;
    }
}
