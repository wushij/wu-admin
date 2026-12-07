package com.admin.server.framework.log.aspect;
import lombok.RequiredArgsConstructor;

import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.framework.log.core.OperLogContext;
import com.admin.server.framework.log.core.OperLogEntry;
import com.admin.server.framework.log.core.OperLogWriter;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 操作日志切面。
 *
 * <p><b>为什么放在 {@code framework/log}</b>：本切面只做「采集 + 脱敏 + 交给 SPI」，
 * 不认识任何业务表与持久化对象。落库实现由 {@link OperLogWriter} 提供，
 * 因此框架层不会反向依赖 {@code platform} 或 {@code business}。</p>
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class LogAspect {

    private static final ThreadLocal<Long> START_TIME = new ThreadLocal<>();

    private static final Pattern SENSITIVE_JSON_PATTERN = Pattern.compile(
            "(\"(?:password|oldPassword|newPassword|confirmPassword|secret|secretKey|accessKey|accessKeySecret|privateKey|publicKey|apiV3Key|clientSecret|appSecret|sm4SecretKey|sm3SignKey|token|apiKey|certSerialNo)\"\\s*:\\s*)\"[^\"]*\"",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SENSITIVE_ESCAPED_JSON_PATTERN = Pattern.compile(
            "(\\\\\"(?:password|oldPassword|newPassword|confirmPassword|secret|secretKey|accessKey|accessKeySecret|privateKey|publicKey|apiV3Key|clientSecret|appSecret|sm4SecretKey|sm3SignKey|token|apiKey|certSerialNo)\\\\\"\s*:\\s*\\\\\")[^\\\\\"]*(\\\\\")",
            Pattern.CASE_INSENSITIVE
    );

    private final OperLogWriter operLogWriter;

    private final ObjectMapper objectMapper;

    @Before("@annotation(controllerLog)")
    public void doBefore(JoinPoint joinPoint, Log controllerLog) {
        START_TIME.set(System.currentTimeMillis());
        OperLogContext.clear();
    }

    @AfterReturning(pointcut = "@annotation(controllerLog)", returning = "jsonResult")
    public void doAfterReturning(JoinPoint joinPoint, Log controllerLog, Object jsonResult) {
        handleLog(joinPoint, controllerLog, null, jsonResult);
    }

    @AfterThrowing(pointcut = "@annotation(controllerLog)", throwing = "e")
    public void doAfterThrowing(JoinPoint joinPoint, Log controllerLog, Exception e) {
        handleLog(joinPoint, controllerLog, e, null);
    }

    protected void handleLog(JoinPoint joinPoint, Log controllerLog, Exception e, Object jsonResult) {
        try {
            if (OperLogContext.isSkipLog()) {
                return;
            }
            Integer status = 0;
            String requestUrl = null;
            String requestMethod = null;
            String operatorIp = null;

            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                requestUrl = request.getRequestURI();
                operatorIp = ClientIpUtils.resolve(request);
                requestMethod = request.getMethod();
            }

            String className = joinPoint.getTarget().getClass().getName();
            String methodName = joinPoint.getSignature().getName();
            String method = className + "." + methodName + "()";

            String customTitle = OperLogContext.getTitle();
            String customAction = OperLogContext.getAction();
            List<String> diffItems = OperLogContext.getDiffItems();

            String title = customTitle != null && !customTitle.isBlank() ? customTitle : controllerLog.title();

            String requestParams = null;
            if (controllerLog.isSaveRequestData()) {
                requestParams = buildRequestParams(joinPoint, customAction, diffItems);
            }

            String responseResult = null;
            if (controllerLog.isSaveResponseData() && jsonResult != null) {
                responseResult = truncate(maskSensitive(objectMapper.writeValueAsString(jsonResult)), 2000);
            }

            String errorMsg = null;
            if (e != null) {
                status = 1;
                errorMsg = truncate(e.getMessage(), 2000);
            }

            Long startTime = START_TIME.get();
            Long costTime = startTime == null ? null : System.currentTimeMillis() - startTime;

            OperLogEntry entry = OperLogEntry.builder()
                    .title(title)
                    .businessType(controllerLog.businessType().getValue())
                    .method(method)
                    .requestMethod(requestMethod)
                    .requestUrl(requestUrl)
                    .requestParams(requestParams)
                    .responseResult(responseResult)
                    .status(status)
                    .errorMsg(errorMsg)
                    .costTime(costTime)
                    .operatorName(SecurityUtils.getLoginUserDisplayName())
                    .operatorIp(operatorIp)
                    .operateTime(LocalDateTime.now())
                    .build();

            operLogWriter.write(entry);
        } catch (Exception ex) {
            log.error("记录操作日志异常", ex);
        } finally {
            START_TIME.remove();
            OperLogContext.clear();
        }
    }

    private String buildRequestParams(JoinPoint joinPoint, String customAction, List<String> diffItems) {
        try {
            Object[] args = joinPoint.getArgs();
            Map<String, Object> reqData = new LinkedHashMap<>();
            if (customAction != null && !customAction.isBlank()) {
                reqData.put("action", customAction);
            }
            if (diffItems != null && !diffItems.isEmpty()) {
                reqData.put("diffItems", diffItems);
            }

            List<Object> validArgs = new ArrayList<>();
            if (args != null) {
                for (Object arg : args) {
                    if (arg != null && !isFilterObject(arg)) {
                        validArgs.add(arg);
                    }
                }
            }

            if (!reqData.isEmpty()) {
                if (validArgs.size() == 1) {
                    reqData.put("params", validArgs.get(0));
                } else if (!validArgs.isEmpty()) {
                    reqData.put("params", validArgs);
                }
                return truncate(maskSensitive(objectMapper.writeValueAsString(reqData)), 2000);
            }
            if (!validArgs.isEmpty()) {
                StringBuilder params = new StringBuilder();
                for (Object arg : validArgs) {
                    String jsonArg = objectMapper.writeValueAsString(arg);
                    params.append(maskSensitive(jsonArg)).append(' ');
                }
                return truncate(params.toString().trim(), 2000);
            }
            return null;
        } catch (Exception ex) {
            log.error("获取请求参数异常", ex);
            return null;
        }
    }

    private String maskSensitive(String json) {
        if (json == null) {
            return null;
        }
        String masked = SENSITIVE_ESCAPED_JSON_PATTERN.matcher(json).replaceAll("$1******$2");
        return SENSITIVE_JSON_PATTERN.matcher(masked).replaceAll("$1\"******\"");
    }

    private boolean isFilterObject(Object obj) {
        if (obj instanceof MultipartFile || obj instanceof HttpServletRequest || obj instanceof HttpServletResponse) {
            return true;
        }
        Class<?> clazz = obj.getClass();
        if (clazz.isArray()) {
            return MultipartFile.class.isAssignableFrom(clazz.getComponentType());
        }
        if (Collection.class.isAssignableFrom(clazz)) {
            for (Object item : (Collection<?>) obj) {
                if (item instanceof MultipartFile) {
                    return true;
                }
            }
        }
        if (Map.class.isAssignableFrom(clazz)) {
            for (Object value : ((Map<?, ?>) obj).values()) {
                if (value instanceof MultipartFile) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
