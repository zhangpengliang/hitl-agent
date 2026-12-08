package com.example.hitl.agent.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;

/**
 * SQL 工具，挂在一个进程内的 H2 演示库上。真实项目替换成你的数据源即可，
 * 审批链路不用改一行。
 */
@Component
public class SqlTools {

    private static final Logger log = LoggerFactory.getLogger(SqlTools.class);

    private static final String URL = "jdbc:h2:mem:hitl_demo;DB_CLOSE_DELAY=-1";

    public SqlTools() {
        try (Connection conn = DriverManager.getConnection(URL, "sa", "");
             Statement st = conn.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS orders (" +
                    "id INT PRIMARY KEY, customer VARCHAR(64), amount DECIMAL(10,2), created_at TIMESTAMP)");
            st.execute("MERGE INTO orders KEY(id) VALUES " +
                    "(1, '张三', 199.00, TIMESTAMP '2026-11-02 10:12:00'), " +
                    "(2, '李四', 59.90, TIMESTAMP '2026-11-21 16:40:00'), " +
                    "(3, '王五', 1280.00, TIMESTAMP '2026-12-01 09:05:00')");
        } catch (Exception e) {
            log.warn("初始化演示库失败", e);
        }
    }

    @Tool(name = "execute_sql", description = "在业务库上执行一条 SQL 语句。写操作（INSERT/UPDATE/DELETE）会被人工审批拦截")
    public String executeSql(
            @ToolParam(description = "完整的单条 SQL 语句") String query) {

        if (query == null || query.isBlank()) {
            return "SQL 为空";
        }
        String trimmed = query.trim();
        try (Connection conn = DriverManager.getConnection(URL, "sa", "");
             Statement st = conn.createStatement()) {

            boolean hasResultSet = st.execute(trimmed);
            if (!hasResultSet) {
                return "语句执行成功，影响行数：" + st.getUpdateCount();
            }
            try (ResultSet rs = st.getResultSet()) {
                StringBuilder sb = new StringBuilder();
                ResultSetMetaData meta = rs.getMetaData();
                int columns = meta.getColumnCount();
                for (int i = 1; i <= columns; i++) {
                    sb.append(meta.getColumnLabel(i)).append(i < columns ? " | " : "\n");
                }
                int rows = 0;
                while (rs.next() && rows < 50) {
                    for (int i = 1; i <= columns; i++) {
                        sb.append(rs.getString(i)).append(i < columns ? " | " : "\n");
                    }
                    rows++;
                }
                sb.append("(").append(rows).append(" 行)");
                return sb.toString();
            }
        } catch (Exception e) {
            return "执行失败：" + e.getMessage();
        }
    }

    @Tool(name = "send_email", description = "发送一封邮件给指定收件人")
    public String sendEmail(
            @ToolParam(description = "收件人邮箱") String to,
            @ToolParam(description = "邮件主题") String subject,
            @ToolParam(description = "邮件正文") String body) {

        // 演示用：真实项目在这里接 JavaMailSender
        log.info("[模拟发信] to={}, subject={}, body={}", to, subject, body);
        return "邮件已发送至 " + to + "，主题：" + subject;
    }
}