package com.admin.server.business.workorder.infrastructure.persistence.query;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 读模型 SQL 拼接辅助工具。
 */
final class ScopeSqlSupport {

    private ScopeSqlSupport() {
    }

    /**
     * 生成 MyBatis-Plus {@code exists(sql, args...)} 所需的索引占位符序列（{@code {0},{1},...}）。
     *
     * <p>MyBatis-Plus 底层仅解析 {@code {index}} 形式的参数占位符，若直接写 {@code ?}
     * 会导致运行时 JDBC 报参数未绑定异常。</p>
     */
    static String indexedPlaceholders(int count) {
        if (count <= 0) {
            return "";
        }
        return IntStream.range(0, count)
                .mapToObj(i -> "{" + i + "}")
                .collect(Collectors.joining(","));
    }
}
