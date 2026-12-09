package com.admin.server.framework.security.core.crypto;

import java.util.List;

/**
 * 数据加密密钥查询 SPI。
 *
 * <p><b>为什么是接口：</b>framework 层是基础设施，严禁反向依赖业务模块。
 * 但字段级加密的 {@link Sm4CryptoBridge} 需要按别名 + 版本取密钥，
 * 而密钥版本表属于业务模块的持久化能力。因此这里定义接口，
 * 由业务模块实现并注入，framework 只依赖抽象。</p>
 *
 * <p>与 {@code DynamicConfigProvider} 采用同一套解耦思路。</p>
 */
public interface SecurityKeyProvider {

    /** 数据库字段加密密钥别名 */
    String ALIAS_DB_STORAGE = "db-storage-key";
    /** 盲索引密钥别名 */
    String ALIAS_SEARCH_INDEX = "search-index-key";

    /**
     * 获取指定别名的活跃密钥版本号。
     *
     * @param alias 密钥别名
     * @return 活跃版本号；无版本化密钥时返回 1（表示使用静态配置密钥）
     */
    int getActiveKeyVersion(String alias);

    /**
     * 解析指定版本的密钥字符串。
     *
     * @param alias 密钥别名
     * @param version 版本号
     * @return 密钥字符串
     */
    String resolveDataKey(String alias, int version);

    /**
     * 解析指定版本的候选密钥列表（新密钥在前），用于解密历史密文。
     *
     * @param alias 密钥别名
     * @param version 版本号
     * @return 候选密钥列表
     */
    List<String> resolveDataKeyCandidates(String alias, int version);

    /**
     * 判断指定版本的密钥是否已被吊销。
     *
     * <p>用于密文携带明确版本号时的短路判定：一旦该版本被吊销，
     * 解密链路必须立即拒绝，不得继续回退尝试候选列表或静态旧密钥。</p>
     *
     * @param alias   密钥别名
     * @param version 版本号
     * @return 已吊销返回 {@code true}
     */
    default boolean isKeyRevoked(String alias, int version) {
        return false;
    }
}
