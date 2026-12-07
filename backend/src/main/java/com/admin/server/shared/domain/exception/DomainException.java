package com.admin.server.shared.domain.exception;

/**
 * 领域异常。
 *
 * <p>领域层与外部框架、Web 协议完全无关，因此不能直接复用 {@code common} 里的
 * {@code BusinessException}。由 {@code interfaces} 层或全局异常处理器统一转换为 HTTP 响应。</p>
 *
 * <p>{@code code} 语义与 HTTP 状态码对齐：400 参数/规则不合法、401 未登录、403 无权限、404 不存在、409 并发冲突。</p>
 */
public class DomainException extends RuntimeException {

    private final int code;

    public DomainException(String message) {
        this(400, message);
    }

    public DomainException(int code, String message) {
        super(message);
        this.code = code;
    }

    public DomainException(int code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
