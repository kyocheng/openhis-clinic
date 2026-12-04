package com.geeke.utils;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * 数值解析工具：数据库数量字段常以 "1.0"/"11.0000" 形式返回，不能直接用 Integer.parseInt。
 */
public class NumberUtilsTest {

    @Test
    public void parsesDecimalStringsWithoutCrashing() {
        assertEquals(1, NumberUtils.toInt("1.0"));
        assertEquals(11, NumberUtils.toInt("11.0000"));
        assertEquals(150, NumberUtils.toInt("150.0"));
    }

    @Test
    public void blankOrInvalidValuesFallBackToDefault() {
        assertEquals(0, NumberUtils.toInt(null));
        assertEquals(0, NumberUtils.toInt(""));
        assertEquals(0, NumberUtils.toInt("abc"));
        assertEquals(7, NumberUtils.toInt("abc", 7));
        assertEquals(7, NumberUtils.toInt(null, 7));
    }
}
