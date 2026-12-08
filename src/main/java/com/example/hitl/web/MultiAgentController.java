package com.example.hitl.web;

import com.example.hitl.service.ApprovalStore;
import com.example.hitl.service.MultiAgentService;
import com.example.hitl.web.ApiDtos.ApprovalView;
import com.example.hitl.web.ApiDtos.ChatMessageView;
import com.example.hitl.web.ApiDtos.ChatRequest;
import com.example.hitl.web.ApiDtos.DecideRequest;
import com.example.hitl.web.ApiDtos.TurnResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 多智能体审批入口，端点前缀 /api/multi，与单 Agent 的 /api 隔离，避免 sessionId 串号。
 */
@RestController
@RequestMapping("/api/multi")
public class MultiAgentController {

    private final MultiAgentService multiAgentService;
    private final ApprovalStore approvalStore;

    public MultiAgentController(MultiAgentService multiAgentService, ApprovalStore approvalStore) {
        this.multiAgentService = multiAgentService;
        this.approvalStore = approvalStore;
    }

    @PostMapping("/chat")
    public TurnResponse chat(@RequestBody ChatRequest request) {
        if (request.sessionId() == null || request.sessionId().isBlank()) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        return multiAgentService.chat(request.sessionId(), request.message());
    }

    @PostMapping("/approvals")
    public TurnResponse decide(@RequestBody DecideRequest request) {
        if (request.decisions() == null || request.decisions().isEmpty()) {
            throw new IllegalArgumentException("至少需要一条决策");
        }
        TurnResponse response = multiAgentService.decide(request.sessionId(), request.decisions());
        if ("final".equals(response.type())) {
            approvalStore.remove(request.sessionId());
        }
        return response;
    }

    @GetMapping("/approvals/{sessionId}")
    public Map<String, Object> pending(@PathVariable String sessionId) {
        List<ApprovalView> items = multiAgentService.pendingApprovals(sessionId).orElse(List.of());
        return Map.of("sessionId", sessionId, "pending", items);
    }

    @GetMapping("/history/{sessionId}")
    public List<ChatMessageView> history(@PathVariable String sessionId) {
        return multiAgentService.history(sessionId);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> conflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }
}
