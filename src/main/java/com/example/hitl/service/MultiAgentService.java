package com.example.hitl.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;

/**
 * 多智能体场景：绑定父 Agent（multi_agent）。
 * 子 Agent 的中断会自动冒泡成父 Agent 的中断，因此对外逻辑与单 Agent 完全一致。
 */
@Service
public class MultiAgentService extends AbstractAgentService {

    public MultiAgentService(@Qualifier("multiAgent") ReactAgent agent, ApprovalStore approvalStore) {
        super(agent, approvalStore);
    }
}
