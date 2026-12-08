package com.example.hitl.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;

/**
 * 单 Agent 场景：绑定 ops_agent。
 */
@Service
public class AgentService extends AbstractAgentService {

    public AgentService(@Qualifier("opsAgent") ReactAgent agent, ApprovalStore approvalStore) {
        super(agent, approvalStore);
    }
}
