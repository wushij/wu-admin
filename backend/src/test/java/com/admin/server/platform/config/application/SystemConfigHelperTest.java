package com.admin.server.platform.config.application;

import cn.hutool.json.JSONUtil;
import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.Sm2KeyManager;
import com.admin.server.framework.storage.StorageConfig;
import com.admin.server.platform.config.infrastructure.cache.SysConfigCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 配置中心核心解析与降级测试。
 *
 * <p>SystemConfigHelper 是 1000+ 行的配置读出口，配置值来自 Redis/DB 中的自由 JSON，
 * 任何字段缺失、类型错误或越界都必须收敛到安全默认值，不能把非法值透传给业务。
 * 本测试只覆盖「解析、边界收敛、降级、密钥优先级」四类高风险路径，
 * 不追求逐 getter 覆盖。</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("SystemConfigHelper 配置解析与降级")
class SystemConfigHelperTest {

    @Mock
    private SysConfigCacheService sysConfigCacheService;
    @Mock
    private Sm2KeyManager sm2KeyManager;
    @Mock
    private SecurityCryptoProperties securityCryptoProperties;
    @InjectMocks
    private SystemConfigHelper helper;

    @BeforeEach
    void setUp() {
        // 模拟 @Value 注入的 yml 默认值；测试不启动 Spring 容器
        ReflectionTestUtils.setField(helper, "defaultCaptchaEnabled", true);
        ReflectionTestUtils.setField(helper, "defaultMaxSizeMb", 50);
        ReflectionTestUtils.setField(helper, "defaultLocalPath", "./data/uploads");
        ReflectionTestUtils.setField(helper, "defaultAllowedExtensions", "jpg,jpeg,png");
        ReflectionTestUtils.setField(helper, "defaultCaptchaPerIpMinute", 40);
        ReflectionTestUtils.setField(helper, "defaultLoginPerIpMinute", 30);
        ReflectionTestUtils.setField(helper, "defaultRegisterPerIpMinute", 10);
        mockEmptyGroups();
    }

    private void mockEmptyGroups() {
        for (String group : List.of(
                SystemConfigHelper.GROUP_SITE,
                SystemConfigHelper.GROUP_SESSION,
                SystemConfigHelper.GROUP_FILE,
                SystemConfigHelper.GROUP_RATE_LIMIT,
                SystemConfigHelper.GROUP_LOGIN,
                SystemConfigHelper.GROUP_REGISTER,
                SystemConfigHelper.GROUP_SECURITY,
                SystemConfigHelper.GROUP_SMS,
                SystemConfigHelper.GROUP_EMAIL,
                SystemConfigHelper.GROUP_AI)) {
            when(sysConfigCacheService.getGroupJson(group)).thenReturn(JSONUtil.parseObj("{}"));
        }
    }

    private void mockGroup(String group, String json) {
        when(sysConfigCacheService.getGroupJson(group)).thenReturn(JSONUtil.parseObj(json));
    }

    @Test
    @DisplayName("配置全空时回退到 yml 默认值")
    void emptyConfigFallsBackToYmlDefaults() {
        assertEquals("Admin Platform", helper.getPlatformName());
        assertEquals("统一运维 · 高效管控", helper.getPlatformSubtitle());
        assertEquals(50, helper.getFileMaxSizeMb());
        assertEquals("jpg,jpeg,png", helper.getFileAllowedExtensions());
        assertTrue(helper.isCaptchaEnabled());
        assertEquals(24, helper.getTokenExpireHours());
        assertEquals(30, helper.getLoginPerIpMinute());
        assertEquals("./data/uploads", helper.parseStorageConfig(JSONUtil.parseObj("{}")).getLocalPath());
    }

    @Test
    @DisplayName("数值配置越界时收敛到安全区间")
    void numericValuesAreClamped() {
        mockGroup(SystemConfigHelper.GROUP_SESSION, "{\"tokenExpireHours\":9999}");
        mockGroup(SystemConfigHelper.GROUP_FILE, "{\"maxSizeMb\":9999}");
        mockGroup(SystemConfigHelper.GROUP_RATE_LIMIT,
                "{\"loginPerIpMinute\":9999,\"apiPerIpMinute\":9999,\"smsSendIntervalSeconds\":5}");

        assertEquals(720, helper.getTokenExpireHours());
        assertEquals(SystemConfigHelper.PLATFORM_MAX_FILE_MB, helper.getFileMaxSizeMb());
        assertEquals(200, helper.getLoginPerIpMinute());
        assertEquals(2000, helper.getApiPerIpMinute());
        assertEquals(30, helper.getSmsSendIntervalSeconds());
    }

    @Test
    @DisplayName("非正数配置按约定归零或回退默认值")
    void nonPositiveValuesFollowContract() {
        mockGroup(SystemConfigHelper.GROUP_SESSION, "{\"tokenExpireHours\":0}");
        mockGroup(SystemConfigHelper.GROUP_FILE, "{\"maxSizeMb\":0}");
        mockGroup(SystemConfigHelper.GROUP_RATE_LIMIT, "{\"loginPerIpMinute\":-5}");
        mockGroup(SystemConfigHelper.GROUP_LOGIN, "{\"maxRetryCount\":0,\"lockTime\":0}");

        assertEquals(1, helper.getTokenExpireHours());
        assertEquals(50, helper.getFileMaxSizeMb());
        assertEquals(0, helper.getLoginPerIpMinute());
        assertEquals(5, helper.getMaxRetryCount());
        assertEquals(10, helper.getLockTimeMinutes());
    }

    @Test
    @DisplayName("显式 false 不被默认值覆盖，未配置时才继承上级开关")
    void explicitFalseWinsOverDefaults() {
        mockGroup(SystemConfigHelper.GROUP_LOGIN, "{\"captchaEnabled\":false}");
        assertFalse(helper.isCaptchaEnabled());
        // register 未配置 captchaEnabled 时继承 login
        assertFalse(helper.isRegisterCaptchaEnabled());

        mockGroup(SystemConfigHelper.GROUP_REGISTER, "{\"captchaEnabled\":true}");
        assertTrue(helper.isRegisterCaptchaEnabled());
    }

    @Test
    @DisplayName("验证码类型只接受 image/slider，sms 与未知值统一降级")
    void captchaTypeOnlyAcceptsKnownValues() {
        mockGroup(SystemConfigHelper.GROUP_LOGIN, "{\"captchaType\":\"sms\"}");
        assertEquals(SystemConfigHelper.CAPTCHA_TYPE_IMAGE, helper.getCaptchaType());

        mockGroup(SystemConfigHelper.GROUP_LOGIN, "{\"captchaType\":\"slider\"}");
        assertEquals(SystemConfigHelper.CAPTCHA_TYPE_SLIDER, helper.getCaptchaType());

        mockGroup(SystemConfigHelper.GROUP_LOGIN, "{\"captchaType\":\"unknown\"}");
        assertEquals(SystemConfigHelper.CAPTCHA_TYPE_IMAGE, helper.getCaptchaType());
    }

    @Test
    @DisplayName("风控阈值即使配置乱序也必须保持严格递增")
    void riskThresholdsStayOrdered() {
        mockGroup(SystemConfigHelper.GROUP_SECURITY,
                "{\"riskNoticeScore\":500,\"riskWarnScore\":100,\"riskChallengeScore\":50,"
                        + "\"riskBlockScore\":10,\"riskBanScore\":1}");

        int notice = helper.getRiskNoticeScore();
        int warn = helper.getRiskWarnScore();
        int challenge = helper.getRiskChallengeScore();
        int block = helper.getRiskBlockScore();
        int ban = helper.getRiskBanScore();

        assertEquals(500, notice);
        assertEquals(501, warn);
        assertEquals(502, challenge);
        assertEquals(503, block);
        assertEquals(504, ban);
        assertTrue(notice < warn && warn < challenge && challenge < block && block < ban);
    }

    @Test
    @DisplayName("AI token 配额：非正数归零，超大值封顶，非法角色项跳过")
    void aiTokenQuotaIsClampedAndDirtyRowsSkipped() {
        mockGroup(SystemConfigHelper.GROUP_AI,
                "{\"tokensPerUserDaily\":-1,"
                        + "\"roleTokenQuotas\":["
                        + "{\"roleId\":1,\"tokensDaily\":-5},"
                        + "{\"roleId\":0,\"tokensDaily\":10},"
                        + "{\"roleId\":2,\"tokensDaily\":99999999999}]}");

        assertEquals(0L, helper.getAiTokensPerUserDaily());
        Map<Long, Long> quotas = helper.getAiRoleTokenQuotas();
        assertEquals(2, quotas.size());
        assertEquals(0L, quotas.get(1L));
        assertEquals(10_000_000L, quotas.get(2L));
        assertFalse(quotas.containsKey(0L));
    }

    @Test
    @DisplayName("存储配置空值回退 yml 路径与 local 类型，并兼容旧密钥字段")
    void storageConfigFallsBackAndKeepsLegacyKeys() {
        StorageConfig config = helper.parseStorageConfig(JSONUtil.parseObj(
                "{\"localPath\":\"   \",\"type\":\"\",\"accessKey\":\"ak\",\"secretKey\":\"sk\"}"));

        assertEquals("./data/uploads", config.getLocalPath());
        assertEquals("local", config.getType());
        assertEquals("ak", config.getMinioAccessKey());
        assertEquals("sk", config.getMinioSecretKey());
        assertEquals("wu-admin", config.getMinioBucket());
    }

    @Test
    @DisplayName("SM2 密钥优先级：配置文件 > 数据库配置 > 运行时托管")
    void sm2KeyPriorityIsStable() {
        when(securityCryptoProperties.getActiveSm2PublicKey()).thenReturn("configured-key");
        assertEquals("configured-key", helper.getSm2PublicKey());

        when(securityCryptoProperties.getActiveSm2PublicKey()).thenReturn("");
        mockGroup(SystemConfigHelper.GROUP_SECURITY, "{\"sm2PublicKey\":\"db-key\"}");
        assertEquals("db-key", helper.getSm2PublicKey());

        mockGroup(SystemConfigHelper.GROUP_SECURITY, "{}");
        when(sm2KeyManager.getPublicKey()).thenReturn("runtime-key");
        assertEquals("runtime-key", helper.getSm2PublicKey());
    }

    @Test
    @DisplayName("公开配置只下发开关与公钥，不得出现任何私钥或对称密钥")
    void publicConfigNeverLeaksSecretMaterial() {
        mockGroup(SystemConfigHelper.GROUP_SECURITY,
                "{\"sm4SecretKey\":\"sm4-secret\",\"sm3SignKey\":\"sm3-secret\","
                        + "\"sm2PrivateKey\":\"sm2-private\",\"sm2PublicKey\":\"sm2-public\"}");
        when(securityCryptoProperties.getActiveSm2PublicKey()).thenReturn("");
        when(securityCryptoProperties.getActiveSm2PrivateKey()).thenReturn("");
        when(securityCryptoProperties.resolveSearchIndexKeyQuietly()).thenReturn("blind-index");
        when(securityCryptoProperties.getSm2()).thenReturn(new SecurityCryptoProperties.Sm2Properties());

        Map<String, Object> result = helper.buildPublicConfig();
        @SuppressWarnings("unchecked")
        Map<String, Object> security = (Map<String, Object>) result.get("security");

        assertEquals("sm2-public", security.get("sm2PublicKey"));
        assertFalse(security.containsKey("sm4SecretKey"));
        assertFalse(security.containsKey("sm3SignKey"));
        assertFalse(security.containsKey("sm2PrivateKey"));
        assertFalse(security.containsKey("sm4Key"));
    }

    @Test
    @DisplayName("审计人列表过滤空值、非法 ID 并去重")
    void registerAuditorIdsAreFilteredAndDeduplicated() {
        mockGroup(SystemConfigHelper.GROUP_REGISTER,
                "{\"auditorUserIds\":[1,1,\"2\",null,-1]}");

        assertEquals(List.of(1L, 2L), helper.getRegisterAuditorUserIds());
    }

    @Test
    @DisplayName("通用键值读取在字段缺失时返回调用方默认值")
    void configFacadeFallsBackToCallerDefault() {
        mockGroup(SystemConfigHelper.GROUP_SITE, "{\"platformName\":\"Wu\",\"icpEnabled\":false}");

        assertEquals("Wu", helper.getString(SystemConfigHelper.GROUP_SITE, "platformName", "fallback"));
        assertEquals("fallback", helper.getString(SystemConfigHelper.GROUP_SITE, "missing", "fallback"));
        assertEquals(7, helper.getInt(SystemConfigHelper.GROUP_SITE, "missing", 7));
        assertFalse(helper.getBoolean(SystemConfigHelper.GROUP_SITE, "icpEnabled", true));
        assertTrue(helper.getStringList(SystemConfigHelper.GROUP_SITE, "missing").isEmpty());
    }
}
