package com.geeke.common.controller;

import com.geeke.config.exception.CommonJsonException;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * 所有报表/列表入口统一使用 getOrderby()，确保排序字段和方向都经过白名单校验。
 */
public class SearchParamsOrderTest {

    @Test
    public void acceptsIdentifierColumnAndDirection() {
        SearchParams params = new SearchParams();
        params.setColumnName("a.update_date");
        params.setOrder("desc");
        assertEquals("a.update_date desc", params.getOrderby());
    }

    @Test
    public void rejectsSqlFragmentInColumn() {
        SearchParams params = new SearchParams();
        params.setColumnName("update_date; drop table registration");
        params.setOrder("desc");
        try {
            params.getOrderby();
            fail("排序字段中的 SQL 片段应被拒绝");
        } catch (CommonJsonException expected) {
            // expected
        }
    }

    @Test
    public void rejectsInvalidDirection() {
        SearchParams params = new SearchParams();
        params.setColumnName("update_date");
        params.setOrder("desc; drop table registration");
        try {
            params.getOrderby();
            fail("非法排序方向应被拒绝");
        } catch (CommonJsonException expected) {
            // expected
        }
    }
}
