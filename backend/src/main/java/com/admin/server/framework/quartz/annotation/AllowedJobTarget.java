package com.admin.server.framework.quartz.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 定时任务允许调用目标白名单注解。
 *
 * <p>必须同时标注在定时任务 Spring Bean 类及具体允许暴露调度的方法上；
 * 防止任意 Spring Bean 与高危方法通过 Quartz 反射触发后台 RCE。</p>
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AllowedJobTarget {
}
