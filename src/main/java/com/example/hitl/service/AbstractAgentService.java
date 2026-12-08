package com.example.hitl.service;

import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.action.InterruptionMetadata;
import com.alibaba.cloud.ai.graph.action.InterruptionMetadata.ToolFeedback;
import com.alibaba.cloud.ai.graph.action.InterruptionMetadata.ToolFeedback.FeedbackResult;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.example.hitl.web.ApiDtos.ApprovalView;
import com.example.hitl.web.ApiDtos.ChatMessageView;
import com.example.hitl.web.ApiDtos.Decision;
import com.example.hitl.web.ApiDtos.TurnResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 人工介入的中枢逻辑：单 Agent 与多智能体共用。
 * 一轮执行要么跑完给出回复，要么停在工具调用前等人拍板。
 * 具体子类只需注入不同的 ReactAgent（单 Agent 用 opsAgent，多智能体用父 Agent）。
 */
public abstract class AbstractAgentService {

    private static final Logger log = LoggerFactory.getLogger(AbstractAgentService.class);

    protected final ReactAgent agent;
    private final ApprovalStore approvalStore;
    private final Map<String, Object> sessionLocks = new ConcurrentHashMap<>();

    protected AbstractAgentService(ReactAgent agent, ApprovalStore approvalStore) {
        this.agent = agent;
        this.approvalStore = approvalStore;
    }

    /** 发起一轮对话 */
    public TurnResponse chat(String sessionId, String message) {
        RunnableConfig config = RunnableConfig.builder().threadId(sessionId).build();
        synchronized (lockOf(sessionId)) {
            try {
                Optional<NodeOutput> output = agent.invokeAndGetOutput(message, config);
                return toResponse(sessionId, output.orElse(null));
            } catch (Exception e) {
                log.error("执行失败 session={}", sessionId, e);
                throw new IllegalStateException("执行失败：" + rootMessage(e), e);
            }
        }
    }

    /** 提交人工决策并恢复执行 */
    public TurnResponse decide(String sessionId, List<Decision> decisions) {
        synchronized (lockOf(sessionId)) {
            RunnableConfig base = RunnableConfig.builder().threadId(sessionId).build();
            InterruptionMetadata pending = agent.getPendingInterruption(base)
                    .orElseThrow(() -> new IllegalStateException("当前会话没有待审批的操作"));

            Map<String, Decision> byToolCallId = new HashMap<>();
            decisions.forEach(d -> byToolCallId.put(d.toolCallId(), d));

            InterruptionMetadata.Builder feedbackBuilder =
                    new InterruptionMetadata.Builder(pending.node(), pending.state());
            pending.interruptionId().ifPresent(feedbackBuilder::interruptionId);
            if (!pending.getToolsAutomaticallyApproved().isEmpty()) {
                feedbackBuilder.toolsAutomaticallyApproved(pending.getToolsAutomaticallyApproved());
            }

            for (ToolFeedback toolFeedback : pending.toolFeedbacks()) {
                Decision decision = byToolCallId.get(toolFeedback.getId());
                if (decision == null) {
                    throw new IllegalArgumentException(
                            "工具调用 " + toolFeedback.getName() + " 缺少决策，每个待审操作都需要给出结果");
                }
                feedbackBuilder.addToolFeedback(applyDecision(toolFeedback, decision));
            }

            InterruptionMetadata feedback = feedbackBuilder.build();
            RunnableConfig resumeConfig = RunnableConfig.builder()
                    .threadId(sessionId)
                    .addHumanFeedback(feedback)
                    .build();

            try {
                Optional<NodeOutput> output = agent.invokeAndGetOutput("", resumeConfig);
                return toResponse(sessionId, output.orElse(null));
            } catch (Exception e) {
                log.error("恢复执行失败 session={}", sessionId, e);
                throw new IllegalStateException("恢复执行失败：" + rootMessage(e), e);
            }
        }
    }

    private ToolFeedback applyDecision(ToolFeedback origin, Decision decision) {
        ToolFeedback.Builder builder = ToolFeedback.builder(origin);
        String action = decision.action() == null ? "" : decision.action().toUpperCase();
        switch (action) {
            case "APPROVE" -> builder.result(FeedbackResult.APPROVED);
            case "EDIT" -> {
                String args = decision.arguments();
                if (args == null || args.isBlank()) {
                    throw new IllegalArgumentException("选择修改时必须提供新的 JSON 参数");
                }
                builder.arguments(args).result(FeedbackResult.EDITED);
            }
            case "REJECT" -> builder
                    .result(FeedbackResult.REJECTED)
                    .description(decision.reason() == null || decision.reason().isBlank()
                            ? "操作被人工拒绝" : decision.reason());
            case "RESPOND" -> builder
                    .result(FeedbackResult.RESPONDED)
                    .response(decision.response() == null ? "" : decision.response());
            default -> throw new IllegalArgumentException("不支持的决策类型：" + decision.action());
        }
        return builder.build();
    }

    /** 会话历史直接从检查点里的消息列表读，不另存一份 */
    @SuppressWarnings("unchecked")
    public List<ChatMessageView> history(String sessionId) {
        RunnableConfig config = RunnableConfig.builder().threadId(sessionId).build();
        try {
            var snapshot = agent.getCurrentState(config);
            if (snapshot == null || snapshot.state() == null) {
                return List.of();
            }
            Optional<Object> messagesOpt = snapshot.state().value("messages");
            if (messagesOpt.isEmpty() || !(messagesOpt.get() instanceof List<?> list)) {
                return List.of();
            }
            List<ChatMessageView> views = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof AssistantMessage am) {
                    if (am.hasToolCalls()) {
                        String names = am.getToolCalls().stream()
                                .map(AssistantMessage.ToolCall::name)
                                .reduce((a, b) -> a + ", " + b)
                                .orElse("");
                        views.add(new ChatMessageView("tool", "调用工具：" + names));
                    } else if (am.getText() != null && !am.getText().isBlank()) {
                        views.add(new ChatMessageView("assistant", am.getText()));
                    }
                } else if (item instanceof org.springframework.ai.chat.messages.UserMessage um) {
                    views.add(new ChatMessageView("user", um.getText()));
                }
            }
            return views;
        } catch (Exception e) {
            log.debug("读取历史失败 session={}: {}", sessionId, e.getMessage());
            return List.of();
        }
    }

    public Optional<List<ApprovalView>> pendingApprovals(String sessionId) {
        RunnableConfig config = RunnableConfig.builder().threadId(sessionId).build();
        Optional<InterruptionMetadata> interruption = agent.getPendingInterruption(config);
        if (interruption.isPresent()) {
            storeIfNeeded(sessionId, interruption.get());
            return Optional.of(toViews(interruption.get()));
        }
        return approvalStore.get(sessionId).map(ApprovalStore.Record::items);
    }

    private TurnResponse toResponse(String sessionId, NodeOutput output) {
        if (output instanceof InterruptionMetadata interruption) {
            storeIfNeeded(sessionId, interruption);
            return new TurnResponse(sessionId, "interrupted", null, toViews(interruption));
        }
        if (output == null) {
            return new TurnResponse(sessionId, "final", "没有产生输出", List.of());
        }
        String text = extractText(output.state());
        return new TurnResponse(sessionId, "final", text, List.of());
    }

    private void storeIfNeeded(String sessionId, InterruptionMetadata interruption) {
        approvalStore.put(sessionId, toViews(interruption));
    }

    private List<ApprovalView> toViews(InterruptionMetadata interruption) {
        List<ApprovalView> views = new ArrayList<>();
        for (ToolFeedback feedback : interruption.toolFeedbacks()) {
            List<String> allowed = feedback.getAllowedDecisions() == null ? List.of()
                    : feedback.getAllowedDecisions().stream().map(Enum::name).toList();
            views.add(new ApprovalView(
                    feedback.getId(),
                    feedback.getName(),
                    feedback.getArguments(),
                    cleanDescription(feedback.getDescription()),
                    allowed));
        }
        return views;
    }

    /**
     * Hook 会把描述包进一段固定的英文模板里，这里只留下真正有用的那句，
     * 前端不必再面对 "The AI is requesting to use the tool..." 这类噪音。
     */
    private String cleanDescription(String raw) {
        if (raw == null || raw.isBlank()) {
            return "该工具调用需要人工确认";
        }
        String text = raw;
        int descIdx = text.indexOf("Description:");
        if (descIdx >= 0) {
            text = text.substring(descIdx + "Description:".length());
        }
        int argsIdx = text.indexOf("With the following arguments:");
        if (argsIdx >= 0) {
            text = text.substring(0, argsIdx);
        }
        int approveIdx = text.indexOf("Do you approve?");
        if (approveIdx >= 0) {
            text = text.substring(0, approveIdx);
        }
        text = text.trim();
        return text.isBlank() ? "该工具调用需要人工确认" : text;
    }

    /** 取最后一条没有工具调用的 assistant 消息作为最终回复 */
    @SuppressWarnings("unchecked")
    private String extractText(OverAllState state) {
        if (state == null) {
            return "";
        }
        Optional<Object> messagesOpt = state.value("messages");
        if (messagesOpt.isEmpty() || !(messagesOpt.get() instanceof List<?> list)) {
            return "";
        }
        String last = "";
        for (Object item : list) {
            if (item instanceof AssistantMessage am && !am.hasToolCalls()
                    && am.getText() != null && !am.getText().isBlank()) {
                last = am.getText();
            }
        }
        return last;
    }

    private Object lockOf(String sessionId) {
        return sessionLocks.computeIfAbsent(sessionId, k -> new Object());
    }

    private String rootMessage(Throwable e) {
        Throwable cur = e;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur.getMessage() == null ? cur.getClass().getSimpleName() : cur.getMessage();
    }
}
