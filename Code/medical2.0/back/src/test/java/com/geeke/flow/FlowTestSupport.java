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
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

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

    /** 测试不依赖外部 Redis：用内存 Map 模拟流水号等缓存操作。 */
    @MockBean
    protected StringRedisTemplate stringRedisTemplate;

    private final Map<String, String> redisStore = new ConcurrentHashMap<>();

    @Before
    public void bindDefaultSession() {
        ValueOperations<String, String> ops = Mockito.mock(ValueOperations.class);
        Mockito.when(stringRedisTemplate.opsForValue()).thenReturn(ops);
        Mockito.when(ops.get(Mockito.anyString()))
                .thenAnswer(invocation -> redisStore.get(invocation.<String>getArgument(0)));
        Mockito.doAnswer(invocation -> {
            redisStore.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(ops).set(Mockito.anyString(), Mockito.anyString(), Mockito.anyLong(), Mockito.any(TimeUnit.class));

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

    /** 收费（整单已收费）：返回已收费的处方信息。 */
    protected RecipelInfoEvt charge(Registration registration, Patient patient, RecipelInfo info) {
        ReceptionEvt queried = medicalRecordService.allNewQuery(registration.getId(), null);
        RecipelInfoEvt infoEvt = queried.getRecipelInfoEvtList().get(0);
        saveToll(registration, patient, queried, infoEvt, "amountStatus_1", "2");
        return infoEvt;
    }

    /** 退费：未发药 / 已退药两种情况由 saveToll 自行判断库存回退方式。 */
    protected void refund(Registration registration, Patient patient, RecipelInfo info) {
        ReceptionEvt queried = medicalRecordService.allNewQuery(registration.getId(), null);
        RecipelInfoEvt infoEvt = queried.getRecipelInfoEvtList().get(0);
        saveToll(registration, patient, queried, infoEvt, "amountStatus_2", "4");
    }

    private void saveToll(Registration registration, Patient patient, ReceptionEvt queried,
                          RecipelInfoEvt infoEvt, String amountStatus, String chargeStatus) {
        TollInfo tollInfo = new TollInfo();
        tollInfo.setCompany(companyService.get(COMPANY_ID));
        tollInfo.setPatient(patient);
        tollInfo.setMedical(queried.getMedicalRecord());
        tollInfo.setAmountStatus(dict(amountStatus));
        tollInfo.setTollType(dict("tollType_0"));
        tollInfo.setDiscount(1.0F);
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

    protected Patient newPatient(String name) {
        Patient patient = new Patient();
        patient.setCompany(companyService.get(COMPANY_ID));
        patient.setName(name);
        patient.setGender(dict("gender_1"));
        patient.setAge("30");
        patient.setMonth("0");
        patient.setCard("");
        patient.setPhone("13900000000");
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
        return registrationService.save(registration);
    }
}
