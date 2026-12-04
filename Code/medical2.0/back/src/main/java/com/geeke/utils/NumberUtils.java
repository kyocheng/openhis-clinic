package com.geeke.utils;

import java.math.BigDecimal;

/**
 * 数值解析工具：兼容数据库里以字符串形式返回的小数（如 "1.0"、"11.0000"）。
 * 报表/导出中的数量字段历史上用 Integer.parseInt 解析，遇到小数会直接抛异常，
 * 统一改走本工具，非法或空值返回默认值。
 */
public final class NumberUtils {

    private NumberUtils() {
    }

    public static int toInt(String value) {
        return toInt(value, 0);
    }

    public static int toInt(String value, int defaultValue) {
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return new BigDecimal(value.trim()).intValue();
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
