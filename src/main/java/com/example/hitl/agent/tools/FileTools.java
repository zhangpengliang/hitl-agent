package com.example.hitl.agent.tools;

import com.example.hitl.config.HitlProperties;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 文件类工具。写入属于高风险动作，交给 HITL Hook 拦截审批；读取放行。
 */
@Component
public class FileTools {

    private final HitlProperties properties;

    public FileTools(HitlProperties properties) {
        this.properties = properties;
    }

    @Tool(name = "write_file", description = "在受限工作目录内创建或覆盖一个文本文件，返回写入的字节数")
    public String writeFile(
            @ToolParam(description = "相对工作目录的文件路径，例如 report.md") String path,
            @ToolParam(description = "要写入的完整文本内容") String content) {

        Path target = resolve(path);
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            Files.write(target, bytes);
            return "已写入 " + bytes.length + " 字节到 " + properties.workspacePath().relativize(target);
        } catch (IOException e) {
            return "写入失败：" + e.getMessage();
        }
    }

    @Tool(name = "read_file", description = "读取受限工作目录内某个文本文件的全部内容")
    public String readFile(
            @ToolParam(description = "相对工作目录的文件路径，例如 report.md") String path) {

        Path target = resolve(path);
        try {
            if (!Files.exists(target)) {
                return "文件不存在：" + path;
            }
            return Files.readString(target, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "读取失败：" + e.getMessage();
        }
    }

    @Tool(name = "list_files", description = "列出受限工作目录下已有的文件")
    public String listFiles() {
        Path root = properties.workspacePath();
        try {
            if (!Files.exists(root)) {
                return "工作目录为空";
            }
            try (Stream<Path> stream = Files.walk(root, 2)) {
                String files = stream.filter(Files::isRegularFile)
                        .map(p -> root.relativize(p).toString())
                        .collect(Collectors.joining(", "));
                return files.isBlank() ? "工作目录为空" : files;
            }
        } catch (IOException e) {
            return "列目录失败：" + e.getMessage();
        }
    }

    /** 阻断 ../ 越权访问，工具本身也要有自己的边界 */
    private Path resolve(String relativePath) {
        Path root = properties.workspacePath();
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("路径越界，只允许访问工作目录内的文件：" + relativePath);
        }
        return target;
    }
}