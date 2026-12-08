package com.example.hitl.agent.mock;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;

import java.util.List;

/**
 * 父 Agent（协调者）的替身模型：根据用户输入决定把任务路由给哪个子 Agent。
 * 子 Agent 作为工具时，工具名 = 子 Agent 的 name，入参固定是 {"input": "任务描述"}。
 */
public class RouterMockModel extends ScriptedBaseModel {

    @Override
    protected AssistantMessage.ToolCall plan(List<Message> messages) {
        String text = lastUserText(messages);
        boolean dataTask = text.matches(".*(订单|数据|SQL|sql|删除|清理|统计|查询|金额).*");
        String toolName = dataTask ? "data_agent" : "file_agent";
        return toolCall(toolName, "{\"input\":\"" + json(text) + "\"}");
    }

    @Override
    protected String finish(String toolResult) {
        return "（协调者）子助手已完成任务，结果：\n" + toolResult;
    }
}
