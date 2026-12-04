package com.geeke.flow;

import com.geeke.admin.entity.User;
import com.geeke.admin.service.UserService;
import com.geeke.org.service.CompanyService;
import com.geeke.outpatient.entity.DrugStuffEvt;
import com.geeke.outpatient.entity.MedicalRecord;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelDetail;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.RecipelInfoEvt;
import com.geeke.outpatient.entity.ReceptionEvt;
import com.geeke.outpatient.entity.Registration;
import com.geeke.outpatient.service.PatientService;
import com.geeke.outpatient.service.MedicalRecordService;
import com.geeke.outpatient.service.RecipelInfoService;
import com.geeke.outpatient.service.RegistrationService;
import com.geeke.stock.entity.Drug;
import com.geeke.stock.entity.Supplier;
import com.geeke.stock.entity.SupplierStock;
import com.geeke.stock.entity.SupplierStorage;
import com.geeke.stock.service.InventoryVerificationDetailService;
import com.geeke.stock.service.InventoryVerificationService;
import com.geeke.stock.service.MedicinalStorageControlService;
import com.geeke.stock.service.SupplierStockService;
import com.geeke.stock.service.SupplierStorageService;
import com.geeke.stock.service.DrugService;
import com.geeke.treatment.entity.CostItem;
import com.geeke.treatment.service.CostItemService;
import com.geeke.toll.entity.TollEvt;
import com.geeke.toll.entity.TollInfo;
import com.geeke.toll.service.TollInfoService;
import com.geeke.sys.entity.DictItem;
import com.geeke.utils.SessionUtils;
import org.apache.shiro.mgt.SecurityManager;
import org.apache.shiro.session.mgt.SimpleSession;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.After;
import org.junit.Before;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collections;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

/**
 * 业务流程集成测试基类。
 *
 * <p>测试连接独立的 md_yzs_test（deploy.sql 基线数据），
 * 每个测试方法运行在事务中并自动回滚，不会污染测试库。</p>
 *
 * <p>Shiro 会话通过 {@link SimpleSession} 直接绑定到 ThreadContext，
 * 使依赖 {@code SessionUtils.getUser()/getLoginTenant()} 的服务可以在无 HTTP 环境下运行。</p>
 */
@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Transactional
public abstract class FlowTestSupport {

    /** 花山诊所 */
    protected static final String COMPANY_ID = "2077468568630584464";
    /** 医生001（花山诊所） */
    protected static final String DOCTOR_ID = "2099436828135891046";
    /** 超级管理员 */
    protected static final String SUPER_ID = "1000";
    /** 花山诊所、有库存的药品：租户的药品03，单价 4.00 */
    protected static final String DRUG_ID = "2085072945667923980";
    protected static final String DRUG_NAME = "租户的药品03";
    protected static final BigDecimal DRUG_PRICE = new BigDecimal("4.00");

    @Autowired
    protected SecurityManager securityManager;

    @Autowired
    protected UserService userService;

    @Autowired
    protected CompanyService companyService;

    @Autowired
    protected PatientService patientService;

    @Autowired
    protected DrugService drugService;

    @Autowired
    protected CostItemService costItemService;

    @Autowired
    protected RegistrationService registrationService;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected MedicalRecordService medicalRecordService;

    @Autowired
    protected RecipelInfoService recipelInfoService;

    @Autowired
    protected TollInfoService tollInfoService;

    @Autowired
    protected SupplierStorageService supplierStorageService;

    @Autowired
    protected InventoryVerificationService inventoryVerificationService;

    @Autowired
    protected InventoryVerificationDetailService inventoryVerificationDetailService;

    @Autowired
    protected SupplierStockService supplierStockService;

    @Autowired
    protected MedicinalStorageControlService medicinalStorageControlService;

    /**
     * 流水号改为走 DB 的 sys_squence 后，测试库若还没执行迁移，这里幂等补一条编号规则，
     * 避免开发者忘了重新执行 deploy/test-db.sh 时出现与流水号无关的大量失败。
     */
    @Before
    public void bindDefaultSession() {
        jdbcTemplate.update("INSERT IGNORE INTO sys_code_rule"
                + " (id, code, name, rule_def, remarks, create_by, create_date, update_by, update_date, del_flag)"
                + " VALUES (2026120200001, 'recipel_code', '处方编号',"
                + " '${biz.createDate?string(''yyyyMMdd'')}${seq?left_pad(6, \"0\")}',"
                + " '测试用', 'system', NOW(), 'system', NOW(), '0')");
        bindSession(DOCTOR_ID, COMPANY_ID);
    }

    @After
    public void unbindSubject() {
        ThreadContext.unbindSubject();
    }

    /** 绑定一个带用户与诊所信息的 Shiro 会话（服务层依赖它取租户/操作人）。 */
    protected Subject bindSession(String userId, String companyId) {
        Subject subject = bindBareSubject();
        if (userId != null) {
            User user = userService.get(userId);
            SessionUtils.setUser(user);
        }
        if (companyId != null) {
            SessionUtils.setLoginTenantId(companyId);
            SessionUtils.setLoginTenant(companyService.get(companyId));
        }
        return subject;
    }

    /** 只绑定空会话（登录流程本身会写入用户信息）。 */
    protected Subject bindBareSubject() {
        ThreadContext.unbindSubject();
        SimpleSession session = new SimpleSession();
        session.setTimeout(3600_000L);
        Subject subject = new Subject.Builder(securityManager).session(session).buildSubject();
        ThreadContext.bind(subject);
        return subject;
    }

    /**
     * 管理员入库：新增供应商入库单 + 入库明细，并触发动库存初始化。
     *
     * @return 本次生成的供应商入库单
     */
    protected SupplierStorage stockIn(String drugId, int quantity, Date endDate) {
        String supplierId = jdbcTemplate.queryForObject(
                "select id from supplier where company_id = ? and del_flag = '0' limit 1",
                String.class, COMPANY_ID);
        Supplier supplier = new Supplier();
        supplier.setId(supplierId);

        SupplierStorage storage = new SupplierStorage();
        storage.setCompany(companyService.get(COMPANY_ID));
        storage.setSupplier(supplier);
        storage.setCode("RK" + System.currentTimeMillis());
        storage.setExamine(dict("supplierStorageExamineStatus_0"));
        storage.setInitial(quantity);
        storage = supplierStorageService.save(storage);

        SupplierStock stock = new SupplierStock();
        stock.setCompany(companyService.get(COMPANY_ID));
        stock.setSupplierStorage(storage);
        stock.setSupplierId(supplier);
        Drug drug = new Drug();
        drug.setId(drugId);
        stock.setDrug(drug);
        stock.setBatchNo("B" + System.currentTimeMillis());
        stock.setProduceDate(new Date());
        stock.setEndDate(endDate);
        stock.setNumber(quantity);
        stock.setInitial(quantity);
        stock.setBid(new BigDecimal("4.00"));
        stock.setLeastBid(new BigDecimal("4.00"));
        stock.setRetailPrice(new BigDecimal("4.00"));
        stock.setAllBid(new BigDecimal("4.00").multiply(BigDecimal.valueOf(quantity)));
        stock.setAllRetailPrice(new BigDecimal("4.00").multiply(BigDecimal.valueOf(quantity)));
        supplierStockService.save(stock);

        medicinalStorageControlService.addStorageStock(storage);
        return storage;
    }

    /**
     * 医生接诊并开具一张西药处方（含一条明细），返回已落库的处方主表。
     */
    protected RecipelInfo prescribe(Registration registration, Patient patient, int total) throws Exception {
        RecipelInfoEvt infoEvt = new RecipelInfoEvt();
        RecipelInfo info = new RecipelInfo();
        info.setName("西药处方1");
        info.setRecipelType(dict("recipelType_0"));
        info.setFee(DRUG_PRICE.multiply(BigDecimal.valueOf(total)));
        info.setCompany(companyService.get(COMPANY_ID));
        infoEvt.setRecipelInfo(info);

        RecipelDetail detail = new RecipelDetail();
        DrugStuffEvt drug = new DrugStuffEvt();
        drug.setDrugStuffId(DRUG_ID);
        detail.setDrugStuffId(drug);
        detail.setStuffType("0");
        detail.setSingleDosage(BigDecimal.ONE);
        detail.setTotal(total);
        detail.setUnitPrice(DRUG_PRICE);
        detail.setAllFee(DRUG_PRICE.multiply(BigDecimal.valueOf(total)));
        detail.setIsExtra(0);
        detail.setSeq(1);
        detail.setIsUnpackSell(0);
        detail.setFrequency(dict("chineseMedicineRecipelTakeFrequency_1"));
        detail.setDays(dict("chineseMedicineRecipelDays_1"));
        detail.setWesternMedicineUse(dict("westernMedicineUse_0"));
        infoEvt.setRecipelDetailEvtList(Collections.singletonList(detail));

        ReceptionEvt evt = new ReceptionEvt();
        evt.setType(0);
        evt.setId(registration.getId());
        evt.setPatient(patient);
        evt.setRegistration(registration);
        MedicalRecord record = new MedicalRecord();
        record.setPatientTell("头痛三天");
        evt.setMedicalRecord(record);
        evt.setRecipelInfoEvtList(Collections.singletonList(infoEvt));

        medicalRecordService.allNewSave(evt, null, null, null);
        return info;
    }

    /**
     * 医生接诊并开具一张指定药品的西药处方（用于多批次/效期场景）。
     */
    protected RecipelInfo prescribeWithDrug(Registration registration, Patient patient,
                                            String drugId, int total) throws Exception {
        RecipelInfoEvt infoEvt = new RecipelInfoEvt();
        RecipelInfo info = new RecipelInfo();
        info.setName("西药处方1");
        info.setRecipelType(dict("recipelType_0"));
        info.setFee(DRUG_PRICE.multiply(BigDecimal.valueOf(total)));
        info.setCompany(companyService.get(COMPANY_ID));
        infoEvt.setRecipelInfo(info);

        RecipelDetail detail = new RecipelDetail();
        DrugStuffEvt drug = new DrugStuffEvt();
        drug.setDrugStuffId(drugId);
        detail.setDrugStuffId(drug);
        detail.setStuffType("0");
        detail.setSingleDosage(BigDecimal.ONE);
        detail.setTotal(total);
        detail.setUnitPrice(DRUG_PRICE);
        detail.setAllFee(DRUG_PRICE.multiply(BigDecimal.valueOf(total)));
        detail.setIsExtra(0);
        detail.setSeq(1);
        detail.setIsUnpackSell(0);
        detail.setFrequency(dict("chineseMedicineRecipelTakeFrequency_1"));
        detail.setDays(dict("chineseMedicineRecipelDays_1"));
        detail.setWesternMedicineUse(dict("westernMedicineUse_0"));
        infoEvt.setRecipelDetailEvtList(Collections.singletonList(detail));

        ReceptionEvt evt = new ReceptionEvt();
        evt.setType(0);
        evt.setId(registration.getId());
        evt.setPatient(patient);
        evt.setRegistration(registration);
        MedicalRecord record = new MedicalRecord();
        record.setPatientTell("头痛三天");
        evt.setMedicalRecord(record);
        evt.setRecipelInfoEvtList(Collections.singletonList(infoEvt));

        medicalRecordService.allNewSave(evt, null, null, null);
        return info;
    }

    /** 收费（整单已收费）：返回已收费的处方信息。 */
    protected RecipelInfoEvt charge(Registration registration, Patient patient, RecipelInfo info) {
        return charge(registration, patient, info, 1.0F, null);
    }

    /** 收费（可指定折扣与支付方式）。discount=0 表示不打折。 */
    protected RecipelInfoEvt charge(Registration registration, Patient patient, RecipelInfo info,
                                    Float discount, String paymentType) {
        ReceptionEvt queried = medicalRecordService.allNewQuery(registration.getId(), null);
        RecipelInfoEvt infoEvt = queried.getRecipelInfoEvtList().get(0);
        saveToll(registration, patient, queried, infoEvt, "amountStatus_1", "2", discount, paymentType);
        return infoEvt;
    }

    /** 退费：未发药 / 已退药两种情况由 saveToll 自行判断库存回退方式。 */
    protected void refund(Registration registration, Patient patient, RecipelInfo info) {
        ReceptionEvt queried = medicalRecordService.allNewQuery(registration.getId(), null);
        RecipelInfoEvt infoEvt = queried.getRecipelInfoEvtList().get(0);
        saveToll(registration, patient, queried, infoEvt, "amountStatus_2", "4", 1.0F, null);
    }

    protected void saveToll(Registration registration, Patient patient, ReceptionEvt queried,
                          RecipelInfoEvt infoEvt, String amountStatus, String chargeStatus,
                          Float discount, String paymentType) {
        TollInfo tollInfo = new TollInfo();
        tollInfo.setCompany(companyService.get(COMPANY_ID));
        tollInfo.setPatient(patient);
        tollInfo.setMedical(queried.getMedicalRecord());
        tollInfo.setAmountStatus(dict(amountStatus));
        tollInfo.setTollType(dict("tollType_0"));
        tollInfo.setDiscount(discount);
        if (paymentType != null) {
            tollInfo.setPaymentType(dict(paymentType));
        }
        BigDecimal amount = infoEvt.getRecipelInfo().getFee();
        tollInfo.setAmountReceivable(amount);
        tollInfo.setAmountReceived(amount);

        TollEvt evt = new TollEvt();
        evt.setTollInfo(tollInfo);
        evt.setRecipelInfos(Collections.singletonList(infoEvt));
        evt.setChargeStatus(chargeStatus);
        tollInfoService.saveToll(evt, "null");
    }

    protected DictItem dict(String value) {
        DictItem item = new DictItem();
        item.setValue(value);
        return item;
    }

    private static java.util.concurrent.atomic.AtomicLong PHONE_SEQ = new java.util.concurrent.atomic.AtomicLong();

    private String uniquePhone() {
        long value = System.currentTimeMillis() * 1000 + PHONE_SEQ.incrementAndGet();
        return "1" + String.format("%010d", Math.abs(value) % 10000000000L);
    }

    protected Patient newPatient(String name) {
        Patient patient = new Patient();
        patient.setCompany(companyService.get(COMPANY_ID));
        patient.setName(name);
        patient.setGender(dict("gender_1"));
        patient.setAge("30");
        patient.setMonth("0");
        patient.setCard("");
        patient.setPhone(uniquePhone());
        return patientService.save(patient);
    }

    protected Registration newRegistration(Patient patient) {
        Registration registration = new Registration();
        registration.setCompany(companyService.get(COMPANY_ID));
        registration.setPatientId(patient);
        registration.setDoctor(userService.get(DOCTOR_ID));
        registration.setStatus(dict("registrationStatus_0"));
        registration.setTreatType(dict("treatType_0"));
        registration.setInfectType(dict("infectType_0"));
        registration.setSource(dict("registrationSource_0"));
        registration.setRegistrationFee(new BigDecimal("10.00"));
        registration.setReceptionStartDate(new Date());
        registration.setRecipeStatus("0");
        registration.setOverlook("0");
        registration.setDispensingStatus("0");
        return registrationService.save(registration);
    }

    /** 创建诊疗项目（itemType: treatmentItemType_0/1/2/3）。 */
    protected CostItem newCostItem(String name, String itemType, BigDecimal salePrice) {
        CostItem item = new CostItem();
        item.setCompany(companyService.get(COMPANY_ID));
        item.setItemCode("FLOW_" + System.nanoTime());
        item.setItemName(name);
        item.setPinyinCode("FLOW");
        item.setItemType(dict(itemType));
        item.setUnit(dict("treatmentItemUnit_10"));
        item.setCostPrice(salePrice);
        item.setSalePrice(salePrice);
        item.setIsUse("1");
        item.setIsPackage("0");
        return costItemService.save(item);
    }

    /** 医生开具一张诊疗处方（含一条诊疗项目明细）。 */
    protected RecipelInfo prescribeTreatment(Registration registration, Patient patient,
                                             CostItem costItem, int total, String name) throws Exception {
        RecipelInfoEvt infoEvt = new RecipelInfoEvt();
        RecipelInfo info = new RecipelInfo();
        info.setName(name);
        info.setRecipelType(dict("recipelType_3"));
        info.setFee(costItem.getSalePrice().multiply(BigDecimal.valueOf(total)));
        info.setCompany(companyService.get(COMPANY_ID));
        infoEvt.setRecipelInfo(info);

        RecipelDetail detail = new RecipelDetail();
        DrugStuffEvt item = new DrugStuffEvt();
        item.setDrugStuffId(costItem.getId());
        item.setName(costItem.getItemName());
        item.setPrice(costItem.getSalePrice());
        detail.setDrugStuffId(item);
        detail.setStuffType("3");
        detail.setSingleDosage(BigDecimal.ONE);
        detail.setTotal(total);
        detail.setUnitPrice(costItem.getSalePrice());
        detail.setAllFee(costItem.getSalePrice().multiply(BigDecimal.valueOf(total)));
        detail.setIsExtra(0);
        detail.setSeq(1);
        detail.setIsUnpackSell(0);
        infoEvt.setRecipelDetailEvtList(Collections.singletonList(detail));

        ReceptionEvt evt = new ReceptionEvt();
        evt.setType(0);
        evt.setId(registration.getId());
        evt.setPatient(patient);
        evt.setRegistration(registration);
        MedicalRecord record = new MedicalRecord();
        record.setPatientTell("诊疗项目");
        evt.setMedicalRecord(record);
        evt.setRecipelInfoEvtList(Collections.singletonList(infoEvt));

        medicalRecordService.allNewSave(evt, null, null, null);
        return info;
    }

    /** 快速接诊：自动建档、自动挂号、保存病历与处方。 */
    protected Registration quickVisit(Patient patient, RecipelInfo info, RecipelDetail detail) throws Exception {
        RecipelInfoEvt infoEvt = new RecipelInfoEvt();
        info.setCompany(companyService.get(COMPANY_ID));
        infoEvt.setRecipelInfo(info);
        infoEvt.setRecipelDetailEvtList(Collections.singletonList(detail));

        Registration registration = new Registration();
        registration.setCompany(companyService.get(COMPANY_ID));
        registration.setTreatType(dict("treatType_0"));
        registration.setInfectType(dict("infectType_0"));

        ReceptionEvt evt = new ReceptionEvt();
        evt.setType(1);
        evt.setPatient(patient);
        evt.setRegistration(registration);
        MedicalRecord record = new MedicalRecord();
        record.setPatientTell("快速接诊");
        evt.setMedicalRecord(record);
        evt.setRecipelInfoEvtList(Collections.singletonList(infoEvt));

        String registrationId = medicalRecordService.allNewSave(evt, null, null, null);
        return registrationService.get(registrationId);
    }

    /** 创建可控价格/制剂/预警阈值的药品。 */
    protected Drug newDrug(String name, BigDecimal price, String preparation,
                           String inventoryFloor, String indate) {
        Drug drug = new Drug();
        drug.setCompany(companyService.get(COMPANY_ID));
        drug.setGoodsName(name);
        drug.setType(dict("medicalType_0"));
        drug.setStatus("1");
        drug.setInventory(0);
        drug.setPrice(price);
        drug.setPreparation(preparation);
        drug.setRetailPrice(price.divide(new BigDecimal(preparation), 4, BigDecimal.ROUND_HALF_UP));
        drug.setInventoryFloor(inventoryFloor);
        drug.setIndate(indate);
        return drugService.save(drug);
    }

    /** 当天 0 点。 */
    protected Date startOfDay() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTime();
    }

    protected Date daysFromNow(int days) {
        return new Date(System.currentTimeMillis() + days * 24L * 3600 * 1000);
    }

    protected String dateTime(Date date) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(date);
    }
}
