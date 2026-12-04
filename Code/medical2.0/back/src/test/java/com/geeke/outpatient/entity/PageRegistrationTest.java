package com.geeke.outpatient.entity;

import com.geeke.config.exception.CommonJsonException;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * 排序字段会拼入 ORDER BY ${columnName}，必须只允许标识符。
 */
public class PageRegistrationTest {

    @Test
    public void acceptsIdentifierAndTableQualifiedColumn() {
        PageRegistration page = new PageRegistration();
        page.setColumnName("create_date");
        assertEquals("create_date", page.getColumnName());
        page.setColumnName("a.update_date");
        assertEquals("a.update_date", page.getColumnName());
    }

    @Test
    public void rejectsSqlFragment() {
        PageRegistration page = new PageRegistration();
        try {
            page.setColumnName("update_date desc; drop table registration");
            fail("非法排序字段应被拒绝");
        } catch (CommonJsonException expected) {
            // expected
        }
    }
}
