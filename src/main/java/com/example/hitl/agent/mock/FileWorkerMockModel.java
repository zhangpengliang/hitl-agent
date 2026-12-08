package com.example.hitl.agent.mock;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;

import java.util.List;

/**
 * 文件子 Agent 的替身模型：永远先产出一次 write_file 调用，验证文件类审批链路。
 */
public class FileWorkerMockModel extends ScriptedBaseModel {

    @Override
    protected AssistantMessage.ToolCall plan(List<Message> messages) {
        return toolCall("write_file",
                "{\"path\":\"notes.md\",\"content\":\"# 多智能体审批验证\\n\\n- 文件助手写入成功\"}");
    }

    @Override
    protected String finish(String toolResult) {
        return "（文件助手）" + toolResult;
    }
}
