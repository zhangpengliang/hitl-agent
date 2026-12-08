package com.example.hitl.config;

import java.nio.file.Path;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.alibaba.cloud.ai.graph.action.InterruptionMetadata.ToolFeedback.FeedbackResult;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.hook.hip.HumanInTheLoopHook;
import com.alibaba.cloud.ai.graph.agent.hook.hip.ToolConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.file.FileSystemSaver;
import com.example.hitl.agent.tools.FileTools;
import com.example.hitl.agent.tools.SqlTools;

@Configuration
@EnableConfigurationProperties(HitlProperties.class)
public class AgentConfig {

	private static final Logger log = LoggerFactory.getLogger(AgentConfig.class);

	private static final String SYSTEM_PROMPT = """
			你是一个运维助手，可以读写工作目录中的文件、执行 SQL、发送邮件。
			规则：
			1. 需要落地任何写操作时，直接调用对应工具，不要向用户反复确认——审批由系统的人工介入环节负责。
			2. 工具返回"被拒绝"时，不要重试同一个操作，向用户说明被拒绝的原因并给出替代方案。
			3. 回答简洁，用中文。
			""";

	/**
	 * 检查点保存器：单机用文件目录落盘，重启后中断现场还在。 换成集群部署时，这里替换为 RedisSaver / PostgresSaver
	 * 即可，其余代码不动。
	 */
	@Bean
	public BaseCheckpointSaver checkpointSaver(HitlProperties properties) {
		Path dir = Path.of(properties.getCheckpoint().getDir()).toAbsolutePath().normalize();
		log.info("检查点目录: {}", dir);
		return FileSystemSaver.builder().targetFolder(dir).build();
	}

	/**
	 * 人工介入策略：哪些工具必须审批、每个工具允许哪些决策。
	 */
	@Bean
	public HumanInTheLoopHook humanInTheLoopHook() {
		return HumanInTheLoopHook.builder()
				.approvalOn("write_file",
						ToolConfig.builder().description("即将写入文件，请确认路径与内容")
								.allowedDecisions(FeedbackResult.APPROVED, FeedbackResult.EDITED,
										FeedbackResult.REJECTED).when(request->{
											String arguments=request.getArguments();
											Map<String,Object> ctx= request.getContext();
											System.out.println(arguments);
											return true;
										})
								.build())
				.approvalOn("execute_sql",
						ToolConfig.builder().description("即将执行 SQL，可能导致数据变更")
								.allowedDecisions(FeedbackResult.APPROVED, FeedbackResult.REJECTED).build())
				.approvalOn("send_email", ToolConfig.builder().description("即将对外发送邮件，请核对收件人与正文")
						.allowedDecisions(FeedbackResult.APPROVED, FeedbackResult.EDITED, FeedbackResult.REJECTED)
						.build())
				.build();
	}

	@Bean
	public ReactAgent opsAgent(@org.springframework.beans.factory.annotation.Qualifier("opsModel") ChatModel chatModel,
			BaseCheckpointSaver checkpointSaver, HumanInTheLoopHook humanInTheLoopHook, FileTools fileTools,
			SqlTools sqlTools) {
		return ReactAgent.builder().name("ops_agent").model(chatModel).instruction(SYSTEM_PROMPT)
				.methodTools(fileTools, sqlTools).hooks(humanInTheLoopHook).saver(checkpointSaver).build();
	}
}