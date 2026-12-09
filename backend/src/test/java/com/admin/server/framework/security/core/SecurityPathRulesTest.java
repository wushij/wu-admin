package com.admin.server.framework.security.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityPathRulesTest {

    @Test
    @DisplayName("public/ 目录保持匿名可读")
    void publicFilesRemainAnonymous() {
        assertTrue(SecurityPathRules.isPermitAll("GET", "/files/public/logo.png"));
        assertTrue(SecurityPathRules.isPermitAll("GET", "/storage/files/wu-admin/public/logo.png"));
        assertTrue(SecurityPathRules.isPermitAll("GET", "/api/storage/files/wu-admin/public/logo.png"));
    }

    @Test
    @DisplayName("public/../ 路径穿越不允许匿名放行")
    void traversalInsidePublicPathRequiresLogin() {
        assertFalse(SecurityPathRules.isPermitAll("GET", "/files/public/../files/private.pdf"));
        assertFalse(SecurityPathRules.isPermitAll("GET", "/files/public/%2e%2e/files/private.pdf"));
        assertFalse(SecurityPathRules.isPermitAll(
                "GET", "/storage/files/wu-admin/public/../files/private.pdf"));
        assertFalse(SecurityPathRules.isPermitAll(
                "GET", "/storage/files/wu-admin/public/%2e%2e/files/private.pdf"));
    }

    @Test
    @DisplayName("私有文件路径必须登录")
    void privateFilesRequireLogin() {
        assertFalse(SecurityPathRules.isPermitAll("GET", "/files/files/documents/20261019/report.pdf"));
        assertFalse(SecurityPathRules.isPermitAll("GET", "/files/chat/images/20261019/a.png"));
        assertFalse(SecurityPathRules.isPermitAll("GET", "/storage/files/wu-admin/files/documents/a.pdf"));
        assertFalse(SecurityPathRules.isPermitAll("GET", "/api/storage/files/wu-admin/chat/files/a.pdf"));
    }

    @Test
    @DisplayName("支付回调等非文件路径保持原有放行规则")
    void nonFilePermitAllPathsUnchanged() {
        assertTrue(SecurityPathRules.isPermitAll("POST", "/pay/notify/wechat"));
        assertTrue(SecurityPathRules.isPermitAll("POST", "/pay/notify/wechat/refund"));
        assertTrue(SecurityPathRules.isPermitAll("POST", "/pay/notify/alipay"));
        assertFalse(SecurityPathRules.isPermitAll("GET", "/system/user/page"));
    }

    @Test
    @DisplayName("normalizePath：规范化双斜杠、矩阵参数与百分号编码路径穿越")
    void normalizePathSanitizesTricks() {
        org.junit.jupiter.api.Assertions.assertEquals("/api/auth/login",
                SecurityPathRules.normalizePath("//api//auth/login;jsessionid=123"));
        org.junit.jupiter.api.Assertions.assertEquals("/api/system/internal/debug",
                SecurityPathRules.normalizePath("/api/system/foo/%2e%2e/internal/debug"));
    }

    @Test
    @DisplayName("isAuthenticatedAuthPath：精准覆盖需要登录态的认证端点")
    void authenticatedAuthPathsDetected() {
        assertTrue(SecurityPathRules.isAuthenticatedAuthPath("/auth/info"));
        assertTrue(SecurityPathRules.isAuthenticatedAuthPath("/api/auth/ws-ticket"));
        assertTrue(SecurityPathRules.isAuthenticatedAuthPath("/auth/session-sign-init"));
        assertTrue(SecurityPathRules.isAuthenticatedAuthPath("/api/auth/session-sign-init"));
        assertTrue(SecurityPathRules.isAuthenticatedAuthPath("/auth/profile/password"));
        assertFalse(SecurityPathRules.isAuthenticatedAuthPath("/auth/login"));
        assertFalse(SecurityPathRules.isAuthenticatedAuthPath("/auth/slider-verify"));
    }
}
