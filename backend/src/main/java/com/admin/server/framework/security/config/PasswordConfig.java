package com.admin.server.framework.security.config;

import com.admin.server.framework.security.core.crypto.Sm3PasswordEncoder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 口令编码器配置。
 *
 * <p>对外暴露的口令编码器统一为国密 SM3-KDF（{@link Sm3PasswordEncoder}）。
 * 该类内部同时兼容 BCrypt 校验，因此存量账号无需重置密码即可继续登录，
 * 并在下次登录成功时由登录链路静默升级为 SM3-KDF 格式。</p>
 *
 * <p><b>Bean 唯一性：</b>容器中只允许存在一个 {@code PasswordEncoder} 类型的 Bean。
 * 因此 {@link Sm3PasswordEncoder} 本身不标注 {@code @Component}，
 * 由本配置类以具体类型声明，同时通过 {@link PasswordEncoder} 接口对外暴露。
 * 两处返回同一个实例，既能满足「按接口注入」的 5 处调用方，
 * 也能满足「按具体类型注入」以使用 {@code isNeedUpgrade} 等特有能力的调用方。</p>
 *
 * <p>只依赖 {@code spring-security-crypto} 提供的 {@code PasswordEncoder} 接口，
 * 不引入任何 Web 安全组件。</p>
 */
@Configuration
public class PasswordConfig {

    /**
     * 国密 SM3-KDF 口令编码器（容器内唯一实例）。
     *
     * <p>方法名固定为 {@code sm3PasswordEncoder}，使
     * {@code @Resource Sm3PasswordEncoder} 按名称注入也能命中。</p>
     */
    @Bean
    public Sm3PasswordEncoder sm3PasswordEncoder() {
        return new Sm3PasswordEncoder();
    }

    /**
     * 对外暴露的 {@link PasswordEncoder} 接口视图，复用上面同一个实例。
     */
    @Bean
    public PasswordEncoder passwordEncoder(Sm3PasswordEncoder sm3PasswordEncoder) {
        return sm3PasswordEncoder;
    }
}
