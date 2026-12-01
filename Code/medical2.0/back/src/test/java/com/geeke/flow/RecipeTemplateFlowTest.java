package com.geeke.flow;

import com.geeke.outpatient.entity.RecipeTemplateInfo;
import com.geeke.outpatient.entity.Recipetemplate;
import com.geeke.outpatient.service.RecipetemplateService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * 功能：处方模板（模板 + 模板处方信息保存与查询）。
 */
public class RecipeTemplateFlowTest extends FlowTestSupport {

    @Autowired
    private RecipetemplateService recipetemplateService;

    @Test
    public void templateWithInfoCanBeSavedAndQueried() {
        Recipetemplate template = new Recipetemplate();
        template.setCompany(companyService.get(COMPANY_ID));
        template.setRecipetemplateName("流程模板-" + System.currentTimeMillis());
        template.setCode("MB000000001");
        template.setType(dict("recipelType_0"));

        RecipeTemplateInfo info = new RecipeTemplateInfo();
        info.setCompany(companyService.get(COMPANY_ID));
        info.setFee(new java.math.BigDecimal("10.00"));
        template.setRecipeTemplateInfo(info);
        template.setRecipeTemplateDetail(Collections.emptyList());

        recipetemplateService.allSave(template);
        assertNotNull(template.getId());

        Recipetemplate loaded = recipetemplateService.getById(template.getId());
        assertNotNull(loaded);
        assertEquals(template.getRecipetemplateName(), loaded.getRecipetemplateName());
        assertNotNull("模板处方信息应随模板保存", loaded.getRecipeTemplateInfo());
        assertNotNull("模板编码应自动生成", loaded.getCode());
    }
}
