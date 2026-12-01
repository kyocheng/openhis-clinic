package com.geeke.flow;

import com.geeke.common.data.Parameter;
import com.geeke.common.sequence.service.SequenceService;
import com.geeke.sys.entity.DictItem;
import com.geeke.sys.entity.DictType;
import com.geeke.sys.entity.SysParamConfig;
import com.geeke.sys.service.DictItemService;
import com.geeke.sys.service.DictTypeService;
import com.geeke.sys.service.SysParamConfigService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 功能：系统配置（字典类型/字典项、系统参数、业务流水号）。
 */
public class SysConfigFlowTest extends FlowTestSupport {

    @Autowired
    private DictTypeService dictTypeService;

    @Autowired
    private DictItemService dictItemService;

    @Autowired
    private SysParamConfigService sysParamConfigService;

    @Autowired
    private SequenceService sequenceService;

    @Test
    public void dictTypeAndItemsCanBeManaged() {
        DictType type = new DictType();
        type.setCode("FLOW_TYPE_" + System.currentTimeMillis());
        type.setName("流程字典类型");
        type.setIsSystem("0");
        dictTypeService.save(type);
        assertNotNull(type.getId());

        DictItem item = new DictItem();
        item.setDictType(type);
        item.setValue("FLOW_ITEM");
        item.setName("流程字典项");
        dictItemService.save(item);

        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("dict_type_id", "=", type.getId()));
        assertEquals(1, dictItemService.listAll(params, "").size());
        assertEquals("FLOW_ITEM", dictItemService.listAll(params, "").get(0).getValue());
    }

    @Test
    public void sysParamConfigIsScopedByCompany() {
        SysParamConfig config = new SysParamConfig();
        config.setCompanyId(COMPANY_ID);
        config.setCategory("FLOW");
        config.setConfigName("flowParam" + System.currentTimeMillis());
        config.setConfigValue("60");
        sysParamConfigService.save(config);

        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("company_id", "=", COMPANY_ID));
        params.add(new Parameter("config_name", "=", config.getConfigName()));
        List<SysParamConfig> found = sysParamConfigService.listAll(params, "");
        assertEquals(1, found.size());
        assertEquals("60", found.get(0).getConfigValue());
    }

    @Test
    public void businessSequenceGeneratesDistinctNumbers() {
        String first = sequenceService.generate(COMPANY_ID, "medical_code", null);
        String second = sequenceService.generate(COMPANY_ID, "medical_code", null);
        assertNotNull(first);
        assertNotNull(second);
        assertFalse("流水号应递增且不重复", first.equals(second));
        assertTrue("流水号不应为空字符串", first.length() > 0 && second.length() > 0);
    }
}
