package com.example.hitl.agent.mock;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;
import java.util.UUID;

/**
 * 脚本化 mock 模型的公共骨架，让 mock 模型的行为可预测：
 * <ul>
 *   <li>消息里还没有工具返回 → 调 {@link #plan} 产出下一次工具调用</li>
 *   <li>消息里已有工具返回 → 调 {@link #finish} 产出最终回复</li>
 * </ul>
 * 子类只负责决定"调哪个工具、带什么参数"和"拿到结果后说什么"，其余都由这里处理。
 */
public abstract class ScriptedBaseModel implements ChatModel {

    @Override
    public final ChatResponse call(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        String toolResult = lastToolResult(messages);
        if (toolResult != null) {
            return respond(finish(toolResult));
        }
        AssistantMessage.ToolCall planned = plan(messages);
        if (planned == null) {
            return respond(finish(""));
        }
        AssistantMessage msg = AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(planned))
                .build();
        return new ChatResponse(List.of(new Generation(msg)));
    }

    /** 决定下一步调哪个工具；返回 null 表示直接收尾 */
    protected abstract AssistantMessage.ToolCall plan(List<Message> messages);

    /** 拿到工具返回后给出最终回复 */
    protected abstract String finish(String toolResult);

    protected ChatResponse respond(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    protected static AssistantMessage.ToolCall toolCall(String name, String jsonArgs) {
        return new AssistantMessage.ToolCall("call_" + UUID.randomUUID(), "function", name, jsonArgs);
    }

    protected static String lastUserText(List<Message> messages) {
        String last = "";
        for (Message m : messages) {
            if (m instanceof UserMessage) {
                last = m.getText();
            }
        }
        return last;
    }

    protected static String lastToolResult(List<Message> messages) {
        String last = null;
        for (Message m : messages) {
            if (m instanceof ToolResponseMessage trm) {
                var responses = trm.getResponses();
                if (responses != null && !responses.isEmpty()) {
                    last = responses.get(0).responseData();
                }
            }
        }
        return last;
    }

    protected static String json(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
