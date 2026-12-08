package com.example.hitl.service;

import com.example.hitl.config.HitlProperties;
import com.example.hitl.web.ApiDtos.ApprovalView;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 待审批清单的独立存储。
 * 检查点里存的是图状态，查不了"谁在等我批"，所以业务侧单独维护一份，
 * 顺便落盘，服务重启后前端刷新还能看到未处理的操作。
 */
@Component
public class ApprovalStore {

    private static final Logger log = LoggerFactory.getLogger(ApprovalStore.class);

    private final Map<String, Record> records = new ConcurrentHashMap<>();
    private final ObjectMapper mapper = new ObjectMapper();
    private final Path storeFile;

    public ApprovalStore(HitlProperties properties) {
        this.storeFile = Path.of(properties.getApproval().getStoreFile()).toAbsolutePath().normalize();
    }

    @PostConstruct
    void load() {
        if (!Files.exists(storeFile)) {
            return;
        }
        try {
            List<Record> loaded = mapper.readValue(storeFile.toFile(), new TypeReference<List<Record>>() {
            });
            loaded.forEach(r -> records.put(r.sessionId(), r));
            log.info("从 {} 恢复了 {} 条待审批记录", storeFile, loaded.size());
        } catch (IOException e) {
            log.warn("读取待审批记录失败，忽略: {}", e.getMessage());
        }
    }

    public void put(String sessionId, List<ApprovalView> items) {
        records.put(sessionId, new Record(sessionId, System.currentTimeMillis(), items));
        flush();
    }

    public Optional<Record> get(String sessionId) {
        return Optional.ofNullable(records.get(sessionId));
    }

    public void remove(String sessionId) {
        if (records.remove(sessionId) != null) {
            flush();
        }
    }

    /** 超时未处理的审批直接丢弃，避免会话永久悬挂 */
    public int purgeExpired(long timeoutMinutes) {
        long deadline = System.currentTimeMillis() - timeoutMinutes * 60_000;
        List<String> expired = new ArrayList<>();
        records.forEach((k, v) -> {
            if (v.createdAt() < deadline) {
                expired.add(k);
            }
        });
        expired.forEach(records::remove);
        if (!expired.isEmpty()) {
            flush();
            log.info("清理了 {} 条超时审批：{}", expired.size(), expired);
        }
        return expired.size();
    }

    private synchronized void flush() {
        try {
            if (storeFile.getParent() != null) {
                Files.createDirectories(storeFile.getParent());
            }
            mapper.writerWithDefaultPrettyPrinter()
                    .writeValue(storeFile.toFile(), new ArrayList<>(records.values()));
        } catch (IOException e) {
            log.warn("写入待审批记录失败: {}", e.getMessage());
        }
    }

    public record Record(String sessionId, long createdAt, List<ApprovalView> items) {
    }
}