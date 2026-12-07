package com.admin.server.framework.log.core;

/**
 * 操作日志落库 SPI。
 *
 * <p>{@code framework} 只负责采集与脱敏，具体写哪张表、如何计算哈希链，
 * 由实现方（{@code platform/support}）决定。这样框架层不会反向依赖任何模块。</p>
 */
public interface OperLogWriter {

    /**
     * 写入一条操作日志。
     *
     * @param entry 已脱敏的日志快照
     */
    void write(OperLogEntry entry);
}
