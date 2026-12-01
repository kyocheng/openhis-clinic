package com.geeke.flow;

import com.geeke.utils.SerialNoUtils;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.text.SimpleDateFormat;
import java.util.Date;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * 功能：业务流水号（Redis 计数 + 日期前缀 + 6 位递增）。
 */
public class SerialNoFlowTest extends FlowTestSupport {

    @Autowired
    private SerialNoUtils serialNoUtils;

    @Test
    public void serialNumbersAreUniqueAndCarryDatePrefix() {
        String first = serialNoUtils.generateSerialNo("T");
        String second = serialNoUtils.generateSerialNo("T");

        String today = new SimpleDateFormat("yyyyMMdd").format(new Date());
        assertTrue("流水号应以 key+日期 开头", first.startsWith("T" + today));
        assertNotEquals("连续生成的流水号不应重复", first, second);
        assertTrue("流水号应为 key+日期+6位数字", first.length() == ("T" + today).length() + 6);
    }
}
