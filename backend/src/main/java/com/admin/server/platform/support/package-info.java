/**
 * 平台支撑上下文（support）。
 *
 * <p>提供文件存储、代码生成、定时任务、监控运维、操作日志、回收站与导出等
 * 通用支撑能力，属于「分层不建模」档位：五层齐备但不建 {@code domain}，
 * 跨模块契约统一走 {@code api} 包，技术实现收敛在 {@code infrastructure}。</p>
 */
package com.admin.server.platform.support;
