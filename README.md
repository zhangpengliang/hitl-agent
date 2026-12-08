# 人工介入（Human-in-the-Loop）Agent 服务

基于 Spring AI Alibaba 2.1.0 的 `HumanInTheLoopHook`，把 "Agent 调用高风险工具前暂停、等人拍板、再恢复执行" 封装成一个可本地启动的完整服务，自带前端审批页面。

技术栈：Spring Boot 4.2.0 / Spring AI 2.1.0 / Spring AI Alibaba 2.1.0.1 / JDK 17。

## 它做了什么

模型提出工具调用后，Hook 先按策略比对：命中就把整批工具调用挂起，图状态写进检查点，接口返回 "等待审批"。人在页面上给出 **批准 / 修改参数 / 拒绝（附理由）** 后，用同一个 `threadId` 恢复执行 —— 批准的原样执行，修改的按新参数执行，拒绝的把理由作为工具结果回灌给模型，让它自己调整方案。

## 目录结构



```
hitl-agent
├── src/main/java/com/example/hitl
│   ├── config/AgentConfig.java        # Agent、HITL Hook、检查点装配（审批策略在这里改）
│   ├── config/HitlProperties.java     # 所有可调参数
│   ├── agent/tools/FileTools.java     # 文件读写工具（写入要审批，读取放行）
│   ├── agent/tools/SqlTools.java      # SQL / 邮件工具（挂在 H2 演示库上）
│   ├── agent/mock/ScriptedChatModel.java  # 没有模型 key 时的本地替身
│   ├── service/AgentService.java      # 中断 → 决策 → 恢复 的中枢
│   ├── service/ApprovalStore.java     # 待审批清单，落盘到 data/approvals.json
│   └── web/AgentController.java       # REST 接口
└── src/main/resources/static/index.html   # 前端审批台
```

## 启动

**1. 没有模型 key，先用 mock 跑通链路**



```
cd hitl-agent
mvn spring-boot:run -Dspring-boot.run.profiles=mock
```

打开 [http://localhost:8080](http://localhost:8080) ，输入 "帮我把会议纪要写到 notes.md"，会看到审批卡片。

页面右上角有「单 Agent / 多 Agent」切换开关：切到「多 Agent」时前端改打 `/api/multi` 端点，并自动换新会话（sessionId 带 `multi-` 前缀），与单 Agent 的检查点互不串号。选择会记在浏览器里，刷新后保持。

mock 模型只按脚本产出 `write_file` / `execute_sql` 调用，用来验证链路，不参与真实对话。

**2. 接真实模型**



```
export AI_API_KEY=sk-xxx
export AI_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode   # 阿里云百炼
export AI_MODEL=qwen-plus
mvn spring-boot:run
```

`AI_BASE_URL` 指向任何 OpenAI 兼容端点都行：百炼 compatible-mode、DeepSeek、火山方舟等，换模型只改环境变量。

**3. 打成 jar 运行**



```
mvn -DskipTests package
java -jar target/hitl-agent-1.0.0.jar
```

## 接口



| 方法   | 路径                           | 说明                                                                                               |
| ---- | ---------------------------- | ------------------------------------------------------------------------------------------------ |
| POST | `/api/chat`                  | 发起一轮对话。返回 `final`（带回复）或 `interrupted`（带待审列表）                                                     |
| POST | `/api/approvals`             | 提交决策，body 里每项 `{toolCallId, action, arguments?, reason?}`，action 取 `APPROVE/EDIT/REJECT/RESPOND` |
| GET  | `/api/approvals/{sessionId}` | 查当前未处理的审批，页面刷新后靠它恢复现场                                                                            |
| GET  | `/api/history/{sessionId}`   | 会话历史，直接从检查点里的消息列表读                                                                               |

`sessionId` 就是 `RunnableConfig.threadId`，恢复执行必须用同一个。

## 审批策略在哪改

`AgentConfig#humanInTheLoopHook`：



```
.approvalOn("write_file", ToolConfig.builder()
        .description("即将写入文件，请确认路径与内容")
        .allowedDecisions(APPROVED, EDITED, REJECTED)
        .build())
```



* 只写 `.approvalOn("toolName")` 就是默认策略（允许批准、修改、拒绝）

* `allowedDecisions` 决定单个工具能用哪种决策，比如 SQL 只给了批准和拒绝，不让在线改语句

* `ToolConfig.when(predicate)` 可以按参数内容做条件审批，例如只拦金额大于 1 万的订单

## 已验证的行为

本地实跑通过（`spring.profiles.active=mock`）：



* 发起写文件 → 中断 → 批准 → 文件真实落盘 → 模型收到工具结果并继续回答

* 拒绝 SQL → 拒绝理由作为工具结果回到模型 → 模型给出说明

* 修改参数 → 按改后的 JSON 执行，落盘内容是改后的

* 挂着待审批重启服务 → 待审批列表还在 → 批准后仍能从检查点恢复执行

## 上生产要动的三处



1. **检查点存储**：现在是 `FileSystemSaver` 落本地目录，单机够用。集群部署换成 `RedisSaver` 或 `PostgresSaver`，改 `AgentConfig#checkpointSaver` 一个方法即可，业务代码不用动。

2. **审批超时**：`ApprovalStore#purgeExpired` 已经写好，但没挂定时任务。加个 `@Scheduled` 定期清理，避免会话永久悬挂。

3. **鉴权与审计**：现在任何人都能提交决策。生产环境要在 `/api/approvals` 前加身份校验，并把 "谁批了什么" 记进审计表 ——`ApprovalStore` 的结构可以直接扩字段。

## 多智能体审批示例（父 Agent + 多个子 Agent）

在单 Agent 基础上，另加了一套「协调者 + 文件助手 + 数据助手」的最小多智能体示例，端点前缀 `/api/multi`，与单 Agent 的 `/api` 隔离。

**装配位置**：`config/MultiAgentConfig.java`

- 父 Agent（`multi_agent`）把两个子 Agent 通过 `AgentTool.getFunctionToolCallback(...)` 变成自己的工具
- 每个子 Agent 配各自的 `HumanInTheLoopHook`，审批策略互不干扰
- 父、子共享同一个 `FileSystemSaver`，跨层中断恢复才能对得上

**机制要点**：子 Agent 内部触发审批时，中断会通过框架的 `AgentTool$Interrupted` 异常自动冒泡成父 Agent 的中断；人工决策后，框架再通过 `AgentTool$Continuation` + 两级 `ChildCheckpoint` 下钻回子 Agent 续跑。对外接口因此和单 Agent 完全一致。

**验证**（mock 模式已实测）：

```bash
# 文件任务：父路由到 file_agent → write_file 触发审批
curl -X POST localhost:8080/api/multi/chat -H 'Content-Type: application/json' \
  -d '{"sessionId":"f1","message":"帮我把会议纪要写到 notes.md"}'
# → 返回 interrupted，pending 里是子 Agent 的 write_file

# 数据任务：父路由到 data_agent → execute_sql 触发审批
curl -X POST localhost:8080/api/multi/chat -H 'Content-Type: application/json' \
  -d '{"sessionId":"d1","message":"清理金额小于100的订单"}'
# → 返回 interrupted，pending 里是子 Agent 的 execute_sql

# 提交决策（toolCallId 从上一步 pending 里取）
curl -X POST localhost:8080/api/multi/approvals -H 'Content-Type: application/json' \
  -d '{"sessionId":"f1","decisions":[{"toolCallId":"<id>","action":"APPROVE"}]}'
```

前端验证：打开页面后右上角切到「多 Agent」，直接输入上面的文件 / 数据任务即可走完整审批，不用 curl。

mock 模型说明（`agent/mock/` 目录）：`RouterMockModel` 按关键词把任务路由给 `file_agent` 或 `data_agent`，`FileWorkerMockModel` / `DataWorkerMockModel` 分别固定产出 `write_file` / `execute_sql` 调用。真实模型下这些 mock 会被 `RealModelsConfig` 里的同一真实模型替换，不用改 Agent 配置。

## 已知坑



* `H2Saver` 在 2.1.0.1 上写检查点会抛 `This checkpoint requires checkpoint-v1`，属于该版本 JDBC saver 与新格式不兼容，所以默认用 `FileSystemSaver`。如果你坚持用关系库，选 `PostgresSaver`。

* Hook 生成的 `description` 带一段固定英文模板，`AgentService#cleanDescription` 已经裁掉，前端只显示你配置的那句中文。