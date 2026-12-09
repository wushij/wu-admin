package com.admin.server.platform.support.infrastructure.quartz;

import com.admin.server.framework.quartz.annotation.AllowedJobTarget;
import com.admin.server.framework.quartz.util.SpringUtils;
import com.admin.server.platform.support.infrastructure.persistence.po.SysJobDO;
import com.admin.server.platform.support.infrastructure.task.SystemJobTask;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.lang.NonNull;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.util.Objects;
import java.util.regex.Pattern;

@Slf4j
public final class JobInvokeUtil {

    /** Bean 名与方法名仅允许安全标识符字符，防止 SpEL/特殊字符注入 */
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");

    private JobInvokeUtil() {
    }

    /**
     * 校验调用目标是否位于允许执行的 {@link AllowedJobTarget} 白名单中。
     * <p>保存/修改任务与反射执行前必须同时通过此校验。</p>
     */
    public static void validateAllowedTarget(String invokeTarget) {
        resolveTarget(invokeTarget, false);
    }

    public static void invokeMethod(SysJobDO job) throws Exception {
        ResolvedTarget resolved = resolveTarget(job != null ? job.getInvokeTarget() : null, true);
        if (resolved.params().length > 0) {
            resolved.method().invoke(resolved.bean(), resolved.params());
        } else {
            resolved.method().invoke(resolved.bean());
        }
    }

    private static ResolvedTarget resolveTarget(String invokeTarget, boolean requireBeanInstance) {
        if (!StringUtils.hasText(invokeTarget)) {
            throw new IllegalArgumentException("调用目标不能为空");
        }
        String trimmed = invokeTarget.trim();
        if (!trimmed.contains(".")) {
            throw new IllegalArgumentException("调用目标格式错误，正确格式：beanName.methodName 或 beanName.methodName('参数')");
        }

        String beanName = getBeanName(trimmed);
        String methodName = getMethodName(trimmed);
        if (!SAFE_IDENTIFIER.matcher(beanName).matches() || !SAFE_IDENTIFIER.matcher(methodName).matches()) {
            throw new IllegalArgumentException("调用目标包含非法字符，仅允许标准 Bean 与方法名");
        }
        Object[] methodParams = getMethodParams(trimmed);
        Class<?>[] paramTypes = getMethodParamsType(methodParams);

        Object bean = null;
        Class<?> targetClass;
        if (SpringUtils.hasApplicationContext()) {
            if (!SpringUtils.containsBean(beanName)) {
                throw new IllegalArgumentException("未注册或不允许调度的任务 Bean: " + beanName);
            }
            bean = SpringUtils.getBean(beanName);
            targetClass = AopUtils.getTargetClass(bean);
        } else {
            if (requireBeanInstance) {
                throw new IllegalStateException("Spring 容器尚未就绪，拒绝反射调用定时任务");
            }
            // 无 Spring 容器环境（如纯单测）仅认可内建受控的任务 Bean 名与静态类型
            if (!"systemJobTask".equals(beanName)) {
                throw new IllegalArgumentException("禁止使用未列入白名单的任务 Bean: " + beanName);
            }
            targetClass = SystemJobTask.class;
        }

        if (!AnnotatedElementUtils.hasAnnotation(targetClass, AllowedJobTarget.class)) {
            throw new IllegalArgumentException("拒绝执行未授权 @AllowedJobTarget 的定时任务 Bean: " + beanName);
        }

        Method method = findPublicMethod(targetClass, methodName, paramTypes);
        if (!AnnotatedElementUtils.hasAnnotation(method, AllowedJobTarget.class)) {
            throw new IllegalArgumentException(
                    "拒绝执行未授权 @AllowedJobTarget 的定时任务方法: " + beanName + "." + methodName);
        }
        return new ResolvedTarget(bean, method, methodParams);
    }

    private static Method findPublicMethod(Class<?> targetClass, String methodName, Class<?>[] paramTypes) {
        try {
            return paramTypes.length > 0
                    ? targetClass.getMethod(methodName, paramTypes)
                    : targetClass.getMethod(methodName);
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException("定时任务目标方法不存在或参数类型不匹配: "
                    + targetClass.getSimpleName() + "." + methodName, e);
        }
    }

    private record ResolvedTarget(Object bean, Method method, Object[] params) {
    }

    private static @NonNull String getBeanName(String invokeTarget) {
        int dotIndex = invokeTarget.indexOf('.');
        if (dotIndex < 1) {
            throw new IllegalArgumentException("调用目标格式错误，缺少 bean 名称");
        }
        return Objects.requireNonNull(invokeTarget.substring(0, dotIndex));
    }

    private static @NonNull String getMethodName(String invokeTarget) {
        int dotIndex = invokeTarget.indexOf('.');
        if (dotIndex < 0 || dotIndex >= invokeTarget.length() - 1) {
            throw new IllegalArgumentException("调用目标格式错误，缺少方法名");
        }
        String methodName = invokeTarget.substring(dotIndex + 1);
        if (methodName.contains("(")) {
            methodName = methodName.substring(0, methodName.indexOf('('));
        }
        if (!StringUtils.hasText(methodName)) {
            throw new IllegalArgumentException("调用目标格式错误，方法名不能为空");
        }
        return Objects.requireNonNull(methodName);
    }

    private static Object[] getMethodParams(String invokeTarget) {
        int start = invokeTarget.indexOf('(');
        int end = invokeTarget.lastIndexOf(')');
        if (start < 0 || end < 0 || end <= start + 1) {
            return new Object[0];
        }
        String rawParams = invokeTarget.substring(start + 1, end).trim();
        if (!StringUtils.hasText(rawParams)) {
            return new Object[0];
        }

        String[] parts = rawParams.split(",");
        Object[] result = new Object[parts.length];
        for (int i = 0; i < parts.length; i++) {
            result[i] = parseParam(parts[i].trim());
        }
        return result;
    }

    private static Object parseParam(String str) {
        if (str == null || str.isBlank()) {
            return "";
        }
        if ((str.startsWith("'") && str.endsWith("'")) || (str.startsWith("\"") && str.endsWith("\""))) {
            return str.substring(1, str.length() - 1);
        }
        if ("true".equalsIgnoreCase(str)) {
            return true;
        }
        if ("false".equalsIgnoreCase(str)) {
            return false;
        }
        if (str.endsWith("L") || str.endsWith("l")) {
            return Long.parseLong(str.substring(0, str.length() - 1));
        }
        if (str.endsWith("D") || str.endsWith("d")) {
            return Double.parseDouble(str.substring(0, str.length() - 1));
        }
        try {
            return Integer.parseInt(str);
        } catch (NumberFormatException ignored) {
        }
        try {
            return Long.parseLong(str);
        } catch (NumberFormatException ignored) {
        }
        try {
            return Double.parseDouble(str);
        } catch (NumberFormatException ignored) {
        }
        return str;
    }

    private static Class<?>[] getMethodParamsType(Object[] methodParams) {
        Class<?>[] classs = new Class<?>[methodParams.length];
        for (int i = 0; i < methodParams.length; i++) {
            classs[i] = methodParams[i].getClass();
        }
        return classs;
    }
}
