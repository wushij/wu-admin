package com.admin.server.platform.security.interfaces.controller;

import com.admin.server.framework.security.core.HoneypotPaths;
import com.admin.server.platform.security.application.HoneypotResult;
import com.admin.server.platform.security.application.HoneypotService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 蜜罐统一入口。
 *
 * <p>覆盖两类诱饵：内部诱饵前缀（{@code /system/internal/**}）与全网高频漏扫路径
 * （{@code /.env}、{@code /.git/config}、{@code /backup.sql}、{@code /druid/**}、
 * {@code /phpMyAdmin/**}、{@code /wp-login.php} 等）。</p>
 *
 * <p>该 Controller 不出现在 Swagger、不挂权限注解，并且所有映射路径下不得存在任何真实业务接口。
 * 关闭蜜罐时返回与真实不存在路径一致的 404，避免攻击者通过状态码差异判断蜜罐是否开启。</p>
 */
@Hidden
@RestController
@RequiredArgsConstructor
public class HoneypotController {

    private final HoneypotService honeypotService;

    @RequestMapping(value = {
            HoneypotPaths.PREFIX,
            HoneypotPaths.PREFIX_ANT,
            "/.env",
            "/.env.local",
            "/.env.prod",
            "/.env.production",
            "/.git/config",
            "/.git/HEAD",
            "/.git/head",
            "/backup.sql",
            "/dump.sql",
            "/db.sql",
            "/druid",
            "/druid/**",
            "/phpmyadmin",
            "/phpmyadmin/**",
            "/phpMyAdmin",
            "/phpMyAdmin/**",
            "/wp-login.php"
    }, method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT,
            RequestMethod.DELETE, RequestMethod.PATCH, RequestMethod.OPTIONS})
    public ResponseEntity<Object> trap(HttpServletRequest request) {
        if (!honeypotService.isEnabled()) {
            Map<String, Object> notFound = new LinkedHashMap<>();
            notFound.put("code", 404);
            notFound.put("message", "Not Found");
            return ResponseEntity.status(404)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(notFound);
        }
        String trapId = HoneypotPaths.resolveTrapId(request.getRequestURI());
        HoneypotResult result = honeypotService.hit(request, trapId);
        return ResponseEntity.status(result.getHttpStatus())
                .contentType(MediaType.parseMediaType(result.getContentType()))
                .body(result.getBody());
    }
}
