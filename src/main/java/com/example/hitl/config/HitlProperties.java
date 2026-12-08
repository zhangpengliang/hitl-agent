package com.example.hitl.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

/**
 * 人工介入服务的可调参数，全部集中在 application.yml 的 hitl 前缀下。
 */
@ConfigurationProperties(prefix = "hitl")
public class HitlProperties {

    /** 工具被允许落盘的目录，防止 write_file 写到系统任意位置 */
    private String workspaceDir = "./workspace";

    private final Checkpoint checkpoint = new Checkpoint();

    private final Approval approval = new Approval();

    public String getWorkspaceDir() {
        return workspaceDir;
    }

    public void setWorkspaceDir(String workspaceDir) {
        this.workspaceDir = workspaceDir;
    }

    public Path workspacePath() {
        return Path.of(workspaceDir).toAbsolutePath().normalize();
    }

    public Checkpoint getCheckpoint() {
        return checkpoint;
    }

    public Approval getApproval() {
        return approval;
    }

    public static class Checkpoint {
        /** 检查点落盘目录，单机部署下重启不丢状态 */
        private String dir = "./data/checkpoints";

        public String getDir() {
            return dir;
        }

        public void setDir(String dir) {
            this.dir = dir;
        }
    }

    public static class Approval {
        /** 待审批列表的落盘文件，重启后前端仍能看到未处理的操作 */
        private String storeFile = "./data/approvals.json";
        /** 超过该时长未处理的审批自动作废 */
        private long timeoutMinutes = 30;

        public String getStoreFile() {
            return storeFile;
        }

        public void setStoreFile(String storeFile) {
            this.storeFile = storeFile;
        }

        public long getTimeoutMinutes() {
            return timeoutMinutes;
        }

        public void setTimeoutMinutes(long timeoutMinutes) {
            this.timeoutMinutes = timeoutMinutes;
        }
    }
}