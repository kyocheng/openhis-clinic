package com.geeke.flow;

import com.geeke.utils.SerialNoUtils;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.text.SimpleDateFormat;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 功能：处方流水号（MySQL sys_squence 计数 + 日期前缀 + 6 位递增）。
 */
public class SerialNoFlowTest extends FlowTestSupport {

    @Autowired
    private SerialNoUtils serialNoUtils;

    @Test
    public void serialNumbersAreUniqueAndCarryDatePrefix() {
        String first = serialNoUtils.generateSerialNo();
        String second = serialNoUtils.generateSerialNo();

        String today = new SimpleDateFormat("yyyyMMdd").format(new Date());
        assertTrue("流水号应以日期开头", first.startsWith(today));
        assertNotEquals("连续生成的流水号不应重复", first, second);
        assertEquals("流水号应为日期+6位数字", today.length() + 6, first.length());
    }

    @Test
    public void counterIsPersistedInSysSquence() {
        serialNoUtils.generateSerialNo();

        String today = new SimpleDateFormat("yyyyMMdd").format(new Date());
        Integer val = jdbcTemplate.queryForObject(
                "SELECT val FROM sys_squence WHERE company_id = 0 AND code = 'recipel_code' AND prefix = ?",
                Integer.class, today + "000000");
        assertNotNull("应在 sys_squence 中留下当天序号行", val);
        assertTrue("序号值应已递增", val >= 2);
    }
}
