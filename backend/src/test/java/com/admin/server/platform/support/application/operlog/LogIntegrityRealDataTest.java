package com.admin.server.platform.support.application.operlog;

import com.admin.server.platform.support.infrastructure.persistence.po.OperLogDO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用本地 dev 库中的真实操作日志验证哈希链。
 *
 * <p>这是「单元测试之外」的补充验证：单元测试证明算法对，本测试证明
 * <b>真实落库的数据</b>读回来后也能通过校验（即 DATETIME 截断问题已解决）。</p>
 *
 * <p><b>默认不执行</b>：本用例依赖本地 MySQL 与历史数据，历史记录可能被人工修正/迁移脚本改动，
 * 把真库数据混入标准单元测试会让构建随环境波动。需要验证真实库时显式设置
 * {@code RUN_DB_TESTS=true} 再执行。</p>
 */
@DisplayName("真实操作日志哈希链校验")
@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true")
class LogIntegrityRealDataTest {

    private static final String URL =
            "jdbc:mysql://127.0.0.1:3306/wu-admin?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true";

    @Test
    @DisplayName("库中已有日志读回后能通过 SM3 链校验")
    void realLogsPassVerification() throws Exception {
        List<OperLogDO> logs = new ArrayList<>();
        try (Connection conn = DriverManager.getConnection(URL, "root", "root");
             Statement st = conn.createStatement();
             // 只校验「时间精度修复之后」写入的日志。
             // 修复前的哈希用 LocalDateTime.toString()（带纳秒）计算，存进 DATETIME 后
             // 纳秒被截断，读回必然对不上 —— 属于历史脏数据，不是当前实现缺陷。
             // 后端在 2026-12-06 10:44:28 重启（新代码生效），因此校验 id >= 181 的记录。
             ResultSet rs = st.executeQuery(
                     "SELECT id,title,business_type,method,request_method,oper_name,oper_url,oper_ip,"
                             + "oper_param,json_result,status,error_msg,oper_time,prev_hash,curr_hash "
                             + "FROM sys_oper_log WHERE curr_hash IS NOT NULL AND id >= 181 "
                             + "ORDER BY id ASC LIMIT 200")) {
            while (rs.next()) {
                OperLogDO log = new OperLogDO();
                log.setId(rs.getLong("id"));
                log.setTitle(rs.getString("title"));
                log.setBusinessType((Integer) rs.getObject("business_type"));
                log.setMethod(rs.getString("method"));
                log.setRequestMethod(rs.getString("request_method"));
                log.setOperName(rs.getString("oper_name"));
                log.setOperUrl(rs.getString("oper_url"));
                log.setOperIp(rs.getString("oper_ip"));
                log.setOperParam(rs.getString("oper_param"));
                log.setJsonResult(rs.getString("json_result"));
                log.setStatus((Integer) rs.getObject("status"));
                log.setErrorMsg(rs.getString("error_msg"));
                java.sql.Timestamp ts = rs.getTimestamp("oper_time");
                log.setOperTime(ts == null ? null : ts.toLocalDateTime());
                log.setPrevHash(rs.getString("prev_hash"));
                log.setCurrHash(rs.getString("curr_hash"));
                logs.add(log);
            }
        } catch (Exception e) {
            // 本地没有数据库时跳过，不影响 CI
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "跳过：本地数据库不可用 " + e.getMessage());
            return;
        }

        org.junit.jupiter.api.Assumptions.assumeFalse(logs.isEmpty(), "跳过：库中暂无带哈希的日志");

        LogIntegrityService service = new LogIntegrityService();
        // 逐条校验内容完整性（时间精度问题的直接体现）
        for (OperLogDO log : logs) {
            assertTrue(service.verify(log),
                    "日志 id=" + log.getId() + " 的 curr_hash 与重算值不一致，"
                            + "说明写入与读回的时间精度/字段口径不一致");
        }
        // 校验链式串联（首条之外 prevHash 必须等于上一条 currHash）
        int brokenIndex = service.findFirstBrokenIndex(logs);
        String brokenDetail = brokenIndex < 0
                ? ""
                : "（id=" + logs.get(brokenIndex).getId() + "）";
        assertTrue(brokenIndex < 0, "哈希链在第 " + brokenIndex + " 条" + brokenDetail + "断开");
    }
}
