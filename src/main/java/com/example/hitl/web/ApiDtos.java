package com.example.hitl.web;

import java.util.List;

/**
 * 前后端交互用的数据结构，集中放在一处便于对照。
 */
public final class ApiDtos {

    private ApiDtos() {
    }

    /** 前端发起一轮对话 */
    public record ChatRequest(String sessionId, String message) {
    }

    /** 人工对一个工具调用做出的决策：APPROVE / EDIT / REJECT / RESPOND */
    public record Decision(String toolCallId, String action, String arguments, String reason, String response) {
    }

    /** 提交审批结果 */
    public record DecideRequest(String sessionId, List<Decision> decisions) {
    }

    /** 单个待审工具调用的展示信息 */
    public record ApprovalView(String toolCallId,
                               String toolName,
                               String arguments,
                               String description,
                               List<String> allowedDecisions) {
    }

    /**
     * 一轮执行的结果。
     * type = "final"       执行完成，content 是模型回复
     * type = "interrupted" 已暂停，pending 里是等待人工决策的操作
     */
    public record TurnResponse(String sessionId, String type, String content, List<ApprovalView> pending) {
    }

    /** 会话历史中的一条消息 */
    public record ChatMessageView(String role, String content) {
    }
}