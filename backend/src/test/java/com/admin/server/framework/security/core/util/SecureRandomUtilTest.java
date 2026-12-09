package com.admin.server.framework.security.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 安全随机数工具测试。
 *
 * <p>重点验证三件事：输出形态（长度、字符集）、区间边界、随机性没有被固定种子削弱。
 * 输出是否「看起来随机」无法用单测证明，这里只守住可判定的性质。</p>
 */
@DisplayName("密码学安全随机数工具")
class SecureRandomUtilTest {

    @Test
    @DisplayName("十六进制随机串：长度与字符集正确，两次生成不相同")
    void randomHexHasExpectedShape() {
        String key = SecureRandomUtil.randomHex(64);
        assertEquals(64, key.length());
        assertTrue(key.matches("[0-9a-f]{64}"), "只能包含小写十六进制字符");

        String sm4Key = SecureRandomUtil.randomHex(32);
        assertEquals(32, sm4Key.length());
        assertTrue(sm4Key.matches("[0-9a-f]{32}"));

        assertNotEquals(key, SecureRandomUtil.randomHex(64), "连续两次生成的密钥不应相同");
    }

    @Test
    @DisplayName("奇数长度也必须返回恰好该长度的结果")
    void randomHexSupportsOddLength() {
        String value = SecureRandomUtil.randomHex(33);
        assertEquals(33, value.length());
        assertTrue(value.matches("[0-9a-f]{33}"));
    }

    @Test
    @DisplayName("数字随机串：长度与字符集正确，首位允许为 0")
    void randomDigitsHasExpectedShape() {
        Set<Character> firstChars = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String digits = SecureRandomUtil.randomDigits(6);
            assertEquals(6, digits.length());
            assertTrue(digits.matches("[0-9]{6}"));
            firstChars.add(digits.charAt(0));
        }
        // 200 次里首位覆盖到全部 10 个数字的概率接近 1；若有固定前缀会立刻暴露
        assertEquals(10, firstChars.size(), "首位数字应覆盖 0~9");
    }

    @Test
    @DisplayName("区间随机数：落在左闭右开区间内，且能取到两端")
    void randomIntRespectsBounds() {
        int origin = 100_000;
        int bound = 1_000_000;
        boolean hitNearMin = false;
        boolean hitNearMax = false;
        // 边缘窗口 10,000（占比 1/90），抽样 5,000 次单端未命中概率 < 10^-24，消除偶发误报
        for (int i = 0; i < 5_000; i++) {
            int value = SecureRandomUtil.randomInt(origin, bound);
            assertTrue(value >= origin && value < bound, "取值越界: " + value);
            hitNearMin |= value < origin + 10_000;
            hitNearMax |= value >= bound - 10_000;
        }
        assertTrue(hitNearMin, "应能取到靠近下界的值");
        assertTrue(hitNearMax, "应能取到靠近上界的值");

        // 小区间验证精确覆盖下界 origin 与上界 bound - 1（左闭右开）
        boolean hitExactMin = false;
        boolean hitExactMax = false;
        for (int i = 0; i < 500; i++) {
            int value = SecureRandomUtil.randomInt(10, 20);
            assertTrue(value >= 10 && value < 20, "小区间取值越界: " + value);
            hitExactMin |= value == 10;
            hitExactMax |= value == 19;
        }
        assertTrue(hitExactMin, "应能取到精确下界 10");
        assertTrue(hitExactMax, "应能取到精确上界 19");
    }

    @Test
    @DisplayName("只有一个取值的区间恒返回该值")
    void randomIntWithSingleValueRange() {
        for (int i = 0; i < 50; i++) {
            assertEquals(7, SecureRandomUtil.randomInt(7, 8));
        }
    }

    @Test
    @DisplayName("自定义字符集：结果只包含字符集内的字符，且每个字符都应出现")
    void randomFromAlphabetCoversEveryChar() {
        char[] alphabet = {'a', 'b', 'c'};
        String value = SecureRandomUtil.randomFromAlphabet(alphabet, 300);
        assertEquals(300, value.length());
        Set<Character> seen = new HashSet<>();
        for (char c : value.toCharArray()) {
            assertTrue(c == 'a' || c == 'b' || c == 'c', "出现字符集之外的字符: " + c);
            seen.add(c);
        }
        assertEquals(3, seen.size(), "字符集内每个字符都应能被取到");
    }

    @Test
    @DisplayName("非法参数必须被拒绝")
    void invalidArgumentsRejected() {
        assertThrows(IllegalArgumentException.class, () -> SecureRandomUtil.randomHex(0));
        assertThrows(IllegalArgumentException.class, () -> SecureRandomUtil.randomHex(-1));
        assertThrows(IllegalArgumentException.class, () -> SecureRandomUtil.randomDigits(0));
        assertThrows(IllegalArgumentException.class, () -> SecureRandomUtil.randomInt(5, 5));
        assertThrows(IllegalArgumentException.class, () -> SecureRandomUtil.randomInt(6, 5));
        assertThrows(IllegalArgumentException.class, () -> SecureRandomUtil.randomFromAlphabet(new char[0], 8));
        assertThrows(IllegalArgumentException.class, () -> SecureRandomUtil.randomFromAlphabet(null, 8));
        assertThrows(IllegalArgumentException.class, () -> SecureRandomUtil.randomFromAlphabet(new char[] {'a'}, 0));
    }
}
