package com.geeke.flow;

import com.geeke.member.entity.MemberItem;
import com.geeke.member.entity.MemberManagement;
import com.geeke.member.entity.MemberManagementDetail;
import com.geeke.member.entity.MemberSet;
import com.geeke.member.service.MemberManagementService;
import com.geeke.member.service.MemberManagementDetailService;
import com.geeke.member.service.MemberSetService;
import com.geeke.outpatient.entity.Patient;
import com.geeke.treatment.entity.CostItem;
import com.geeke.treatment.service.CostItemService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 功能：会员卡（会员卡配置 + 绑定会员卡扣减数量 + 明细生成）。
 */
public class MemberCardFlowTest extends FlowTestSupport {

    @Autowired
    private CostItemService costItemService;

    @Autowired
    private MemberSetService memberSetService;

    @Autowired
    private MemberManagementService memberManagementService;

    @Autowired
    private MemberManagementDetailService memberManagementDetailService;

    @Test
    public void memberSetSavesItems() {
        CostItem costItem = createCostItem();
        MemberSet set = createMemberSet(costItem);

        Integer items = jdbcTemplate.queryForObject(
                "select count(*) from member_item where member_id = ?", Integer.class, set.getId());
        assertEquals(Integer.valueOf(1), items);
    }

    @Test
    public void bindingCardCreatesDetailsAndDecrementsCardNumber() {
        CostItem costItem = createCostItem();
        MemberSet set = createMemberSet(costItem);
        Patient patient = newPatient("会员卡测试患者");

        MemberManagement management = new MemberManagement();
        management.setCompany(companyService.get(COMPANY_ID));
        management.setPatient(patient);
        management.setMemberSet(set);
        management.setType(dict("memberType_0"));
        management.setStatus("0");
        management.setPhone("13900000000");

        MemberManagement saved = memberManagementService.save(management);
        assertNotNull(saved.getId());
        assertEquals("卡号应为 8 位", 8, saved.getCard().length());

        Integer details = jdbcTemplate.queryForObject(
                "select count(*) from member_management_detail where member_management_id = ?",
                Integer.class, saved.getId());
        assertEquals("应生成会员卡项目明细", Integer.valueOf(1), details);

        MemberSet reloaded = memberSetService.get(set.getId());
        assertTrue("绑卡后剩余数量应减少", reloaded.getNumber() < 10);
    }

    @Test
    public void memberCardUsageIncrementsUseNumber() {
        CostItem costItem = createCostItem();
        MemberSet set = createMemberSet(costItem);
        Patient patient = newPatient("会员卡消费患者");

        MemberManagement management = new MemberManagement();
        management.setCompany(companyService.get(COMPANY_ID));
        management.setPatient(patient);
        management.setMemberSet(set);
        management.setType(dict("memberType_0"));
        management.setStatus("0");
        management.setPhone("13900000001");
        management = memberManagementService.save(management);

        MemberManagementDetail detail = memberManagementDetailService.getByManagementId(management.getId()).get(0);
        detail.setUseNumber(1);
        management.setMemberManagementDetails(Collections.singletonList(detail));
        memberManagementDetailService.updateUseNumber(management);

        Integer useNumber = jdbcTemplate.queryForObject(
                "select use_number from member_management_detail where id = ?",
                Integer.class, detail.getId());
        assertEquals(Integer.valueOf(1), useNumber);
    }

    private CostItem createCostItem() {
        CostItem item = new CostItem();
        item.setCompany(companyService.get(COMPANY_ID));
        item.setItemCode("FLOW_" + System.currentTimeMillis());
        item.setItemName("会员项目-" + System.currentTimeMillis());
        item.setPinyinCode("HYXM");
        item.setIsPackage("0");
        item.setIsUse("0");
        item.setCostPrice(new BigDecimal("10.00"));
        item.setSalePrice(new BigDecimal("20.00"));
        return costItemService.save(item);
    }

    private MemberSet createMemberSet(CostItem costItem) {
        MemberItem memberItem = new MemberItem();
        memberItem.setName(costItem.getId()); // MemberSetService 以 name 作为 costItem id
        memberItem.setNumber(3);

        MemberSet set = new MemberSet();
        set.setCompany(companyService.get(COMPANY_ID));
        set.setName("会员卡-" + System.currentTimeMillis());
        set.setType(dict("memberType_0"));
        set.setMoney(new BigDecimal("100.00"));
        set.setAmount(10);
        set.setNumber(10);
        set.setStatus("0");
        set.setFailure("0");
        set.setMemberItem(Collections.singletonList(memberItem));
        return memberSetService.save(set);
    }
}
