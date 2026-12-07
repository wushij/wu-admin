package com.admin.server.platform.support.infrastructure.monitor.config;
import lombok.RequiredArgsConstructor;

import com.admin.server.platform.support.infrastructure.monitor.ApiAccessCollectInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.annotation.Resource;

@Configuration
@RequiredArgsConstructor
public class ApiAccessLogWebConfig implements WebMvcConfigurer {

    private final ApiAccessCollectInterceptor apiAccessCollectInterceptor;

    @Override
    public void addInterceptors(@NonNull InterceptorRegistry registry) {
        if (apiAccessCollectInterceptor != null) {
            registry.addInterceptor(apiAccessCollectInterceptor)
                    .addPathPatterns("/**")
                    .order(10);
        }
    }
}
