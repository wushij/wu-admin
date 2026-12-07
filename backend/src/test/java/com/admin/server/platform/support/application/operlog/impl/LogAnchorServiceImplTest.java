package com.admin.server.platform.support.application.operlog.impl;

import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.util.Sm2Util;
import com.admin.server.platform.support.application.operlog.LogAnchorService;
import com.admin.server.platform.support.application.operlog.LogIntegrityService;
import com.admin.server.platform.support.infrastructure.persistence.mapper.OperLogAnchorMapper;
import com.admin.server.platform.support.infrastructure.persistence.mapper.OperLogMapper;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogAnchorDO;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogDO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 操作日志 SM2 链锚测试。
 *
 * <p>覆盖：封锚签名可验证、无新增日志返回 null、锚内容被篡改后验签失败、
 * 区间哈希链完整/断裂两种判定。</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("操作日志 SM2 链锚")
class LogAnchorServiceImplTest {

    private static final Sm2Util.Sm2KeyPair KEY_PAIR = Sm2Util.generateKeyPair();
    private static final String GENESIS = "0".repeat(64);

    @Mock
    private OperLogAnchorMapper operLogAnchorMapper;
    @Mock
    private OperLogMapper operLogMapper;
    @Mock
    private LogIntegrityService logIntegrityService;
    @Mock
    private SecurityCryptoProperties securityCryptoProperties;

    @InjectMocks
    private LogAnchorServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        // 纯单元测试没有 Spring/MyBatis 启动流程，LambdaQueryWrapper 解析列名需要手动注册表元数据
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, OperLogDO.class);
        TableInfoHelper.initTableInfo(assistant, OperLogAnchorDO.class);
    }

    @BeforeEach
    void setUp() {
        SecurityCryptoProperties.Sm2Properties sm2 = new SecurityCryptoProperties.Sm2Properties();
        sm2.setKeyVersion(1);
        sm2.setPrivateKey(KEY_PAIR.privateKeyHex());
        sm2.setPublicKey(KEY_PAIR.publicKeyHex());
        lenient().when(securityCryptoProperties.getSm2()).thenReturn(sm2);
        lenient().when(securityCryptoProperties.getActiveSm2PrivateKey()).thenReturn(KEY_PAIR.privateKeyHex());
        lenient().when(securityCryptoProperties.resolveSm2PrivateKey(1)).thenReturn(KEY_PAIR.privateKeyHex());
        // 封锚前会逐条校验日志哈希，默认全部通过
        lenient().when(logIntegrityService.verify(any())).thenReturn(true);
    }

    @Test
    @DisplayName("封锚后签名可用公钥验证通过")
    void sealProducesVerifiableSignature() {
        OperLogDO first = log(1L, GENESIS, "hash-a");
        OperLogDO last = log(2L, "hash-a", "hash-b");
        when(operLogAnchorMapper.selectOne(any())).thenReturn(null);
        // findFirst 取一批，findLast 取同一批后 cursor 推进到 3，第三次必须返回空以结束循环
        when(operLogMapper.selectList(any()))
                .thenReturn(List.of(first, last), List.of(first, last), List.of());
        when(operLogAnchorMapper.insert(any(OperLogAnchorDO.class))).thenAnswer(invocation -> {
            OperLogAnchorDO inserted = invocation.getArgument(0);
            inserted.setId(100L);
            return 1;
        });

        OperLogAnchorDO anchor = service.sealLatest(1);

        assertNotNull(anchor);
        assertEquals(1L, anchor.getStartLogId());
        assertEquals(2L, anchor.getEndLogId());
        assertEquals(2, anchor.getLogCount());
        assertEquals(GENESIS, anchor.getStartHash());
        assertEquals("hash-b", anchor.getEndHash());
        assertEquals(1, anchor.getSm2KeyVersion());
        assertTrue(service.verifySignature(anchor), "链锚签名必须可被公钥验证");
        verify(operLogAnchorMapper).insert(any(OperLogAnchorDO.class));
    }

    @Test
    @DisplayName("没有新增日志时不产生空锚")
    void sealReturnsNullWhenNoNewLogs() {
        OperLogAnchorDO previous = new OperLogAnchorDO();
        previous.setEndLogId(10L);
        when(operLogAnchorMapper.selectOne(any())).thenReturn(previous);
        when(operLogMapper.selectList(any())).thenReturn(List.of());

        assertNull(service.sealLatest(1));
        verify(operLogAnchorMapper, never()).insert(any(OperLogAnchorDO.class));
    }

    @Test
    @DisplayName("链锚内容被篡改后验签失败")
    void tamperedAnchorFailsSignature() {
        OperLogAnchorDO anchor = new OperLogAnchorDO();
        anchor.setAnchorNo("anchor-1");
        anchor.setStartLogId(1L);
        anchor.setEndLogId(2L);
        anchor.setStartHash(GENESIS);
        anchor.setEndHash("hash-b");
        anchor.setLogCount(2);
        anchor.setSm2KeyVersion(1);
        String content = "anchor-1|1|2|" + GENESIS + "|hash-b|2";
        try {
            anchor.setSm2Signature(Sm2Util.signHex(KEY_PAIR.privateKeyHex(),
                    content.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception e) {
            fail("测试签名构造失败: " + e.getMessage());
        }
        assertTrue(service.verifySignature(anchor));

        anchor.setEndHash("tampered-hash");
        assertFalse(service.verifySignature(anchor), "篡改 endHash 后签名必须失效");
    }

    @Test
    @DisplayName("签名有效且区间链完整时校验通过")
    void verifyPassesForIntactChain() {
        OperLogAnchorDO anchor = signedAnchor();
        OperLogDO first = log(1L, GENESIS, "hash-a");
        OperLogDO last = log(2L, "hash-a", "hash-b");

        when(operLogAnchorMapper.selectById(1L)).thenReturn(anchor);
        when(operLogMapper.selectList(any())).thenReturn(List.of(first, last));
        when(logIntegrityService.verify(any())).thenReturn(true);

        LogAnchorService.AnchorVerifyResult result = service.verify(1L);

        assertTrue(result.signatureValid());
        assertTrue(result.chainValid());
        assertTrue(result.passed());
    }

    @Test
    @DisplayName("区间日志被篡改时链校验失败")
    void verifyFailsForTamperedChain() {
        OperLogAnchorDO anchor = signedAnchor();
        OperLogDO first = log(1L, GENESIS, "hash-a");
        OperLogDO last = log(2L, "hash-a", "hash-b");

        when(operLogAnchorMapper.selectById(1L)).thenReturn(anchor);
        when(operLogMapper.selectList(any())).thenReturn(List.of(first, last));
        when(logIntegrityService.verify(any())).thenReturn(false);

        LogAnchorService.AnchorVerifyResult result = service.verify(1L);

        assertTrue(result.signatureValid());
        assertFalse(result.chainValid());
        assertFalse(result.passed());
    }

    // ------------------------------------------------------------------ 辅助

    private OperLogAnchorDO signedAnchor() {
        OperLogAnchorDO anchor = new OperLogAnchorDO();
        anchor.setId(1L);
        anchor.setAnchorNo("anchor-1");
        anchor.setStartLogId(1L);
        anchor.setEndLogId(2L);
        anchor.setStartHash(GENESIS);
        anchor.setEndHash("hash-b");
        anchor.setLogCount(2);
        anchor.setSm2KeyVersion(1);
        String content = "anchor-1|1|2|" + GENESIS + "|hash-b|2";
        try {
            anchor.setSm2Signature(Sm2Util.signHex(KEY_PAIR.privateKeyHex(),
                    content.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception e) {
            fail("测试签名构造失败: " + e.getMessage());
        }
        return anchor;
    }

    private OperLogDO log(Long id, String prevHash, String currHash) {
        OperLogDO log = new OperLogDO();
        log.setId(id);
        log.setPrevHash(prevHash);
        log.setCurrHash(currHash);
        return log;
    }
}
