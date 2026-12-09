package com.admin.server.framework.log.core;

import java.util.List;

/**
 * 操作日志动态上下文，用于在业务逻辑中记录精准的模块名称、具体操作动作与变更明细。
 *
 * <p>本类只承载线程内的临时数据，不含任何业务语义与框架依赖，
 * 因此放在 {@code framework/log/core} 供全部模块共享。</p>
 */
public class OperLogContext {

    private static final ThreadLocal<String> TITLE = new ThreadLocal<>();
    private static final ThreadLocal<String> ACTION = new ThreadLocal<>();
    private static final ThreadLocal<List<String>> DIFF_ITEMS = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> SKIP_LOG = new ThreadLocal<>();

    public static void setTitle(String title) {
        TITLE.set(title);
    }

    public static String getTitle() {
        return TITLE.get();
    }

    public static void setAction(String action) {
        ACTION.set(action);
    }

    public static String getAction() {
        return ACTION.get();
    }

    public static void setDiffItems(List<String> diffItems) {
        DIFF_ITEMS.set(diffItems);
    }

    public static List<String> getDiffItems() {
        return DIFF_ITEMS.get();
    }

    public static void setSkipLog(boolean skip) {
        SKIP_LOG.set(skip);
    }

    public static boolean isSkipLog() {
        return Boolean.TRUE.equals(SKIP_LOG.get());
    }

    /**
     * 操作摘要里展示的业务对象名称。
     *
     * <p>名称为空时返回空串，不再回退成 {@code #主键}：操作日志面向运营阅读，
     * 一串主键数字没有业务含义，摘要只保留动作本身更清晰。</p>
     */
    public static String displayName(String name, Object fallbackId) {
        return name == null || name.isBlank() ? "" : name;
    }

    public static void clear() {
        TITLE.remove();
        ACTION.remove();
        DIFF_ITEMS.remove();
        SKIP_LOG.remove();
    }
}
