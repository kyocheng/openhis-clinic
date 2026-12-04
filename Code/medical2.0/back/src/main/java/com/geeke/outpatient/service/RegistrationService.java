package com.geeke.outpatient.service;

import com.alibaba.fastjson.JSONObject;
import com.geeke.common.data.Page;
import com.geeke.common.data.PageRequest;
import com.geeke.common.data.Parameter;
import com.geeke.common.service.CrudService;
import com.geeke.outpatient.dao.MedicalRecordDao;
import com.geeke.outpatient.dao.RecipelInfoDao;
import com.geeke.outpatient.dao.RegistrationDao;
import com.geeke.outpatient.entity.*;
import com.geeke.sys.entity.Action;
import com.geeke.utils.IdGen;
import com.geeke.utils.SessionUtils;
import com.geeke.utils.StringUtils;
import org.apache.ibatis.annotations.Param;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 挂号信息Service
 * @author txl
 * @version 2022-06-15
 */
 
@Service("registrationService")
@Transactional(readOnly = true)
public class RegistrationService extends CrudService<RegistrationDao, Registration>{
    @Autowired
    private RegistrationDao registrationDao;

    @Autowired
    private MedicalRecordDao medicalRecordDao;

    @Autowired
    private PatientService patientService;

    @Autowired
    private MedicalRecordService medicalRecordService;

    @Transactional(readOnly = false)
    public int updateStatus(String id,String status,String departmentId,String doctorId)
    {
        return dao.updateStatus(id,status,departmentId,doctorId);
    }
    @Transactional(readOnly = false)
    public int updateStatusByCompanyId(String companyId){
        // 待就诊超时：以签到时间（或创建时间）为准；待签到超时：以预约时间为准。
        // 两者必须分开，否则“创建超过 24 小时”的未来预约会被误判为失效。
        long now = new Date().getTime();
        Date waitingBefore = new Date(now - 60 * 60 * 24 * 1000L);
        Date subscribeBefore = new Date(now - 60 * 60 * 24 * 1000L);
        return dao.updateStatusByCompanyId(companyId, waitingBefore, subscribeBefore);
    }
    /**
     * 退号
     * @author lin.zeng
     **/
    @Transactional(readOnly = false)
    public int refundRegistrationPay(String id,String status,
                              String refundRegistrationPayType, String refundRegistrationRemarks,Date exitNumberDate
    )
    {
        int i = dao.refundRegistrationPay(id, status, refundRegistrationPayType, refundRegistrationRemarks, exitNumberDate);
        if(i>0){

        }
        return i;
    }

    public Page<Registration> listConditionPage(String param, int offset, int limit) {
        int total = this.dao.countConditionList(param,SessionUtils.getLoginTenantId());
        List<Registration> list = null;
        if (total > 0) {
            list = this.dao.conditionList(param, SessionUtils.getLoginTenantId(),limit,offset);
        }

        return new Page((long)total, list);
    }
    @Transactional(readOnly = false)
    public void updateRecipeStatus(String id) {
        registrationDao.updateRecipeStatus(id);
    }

    @Transactional(readOnly = false)
    public Page<Registration> listPages(PageRegistration pageRegistration) {
        List<String> strings = this.dao.countId(pageRegistration);
        System.out.println(strings.size());
        int total=strings.size();
        List<Registration> list = null;
        if (total > 0) {

            List<String> strings1 = this.dao.listPages(pageRegistration);
            System.out.println(strings1);
            if(strings1.size()>0){
               list = this.dao.findById(strings1,pageRegistration);
            }
        }

        return new Page((long)total, list);
    }


    public List<String> whetherTheDispensing(PageRegistration pageRegistration) {
        List<String> strings = this.dao.countId(pageRegistration);
        return strings;
    }

    public List<String> whetherChargeOrNot(PageRegistration pageRegistration) {
        List<String> strings = this.dao.countId(pageRegistration);
        return strings;
    }

    @Transactional(readOnly = false)
    public Registration wxSave(Registration entity) {
        stampSignedDate(entity);
        if (StringUtils.isBlank(entity.getId())) {
            entity.preInsert();
            this.doInsert(entity);
            Action created = this.createAction("created", entity);
            created.setCreateBy("微信");
            created.setUpdateBy("微信");
            this.saveAction(created);
        } else {
            entity.preUpdate();
            this.doUpdate(entity);
            this.saveAction(this.createAction("updated", entity));
        }
        return entity;
    }

    /**
     * 保存挂号信息。
     *
     * <p>现场登记时若直接进入“待就诊”，补记签到时间，保证大屏叫号能按当天队列取号。</p>
     */
    @Override
    @Transactional(readOnly = false)
    public Registration save(Registration entity) {
        stampSignedDate(entity);
        return super.save(entity);
    }

    /**
     * 挂号进入“待就诊”且尚未签到过时，记录签到时间。
     */
    private void stampSignedDate(Registration entity) {
        if (entity != null
                && entity.getStatus() != null
                && "registrationStatus_0".equals(entity.getStatus().getValue())
                && entity.getSignedDate() == null) {
            entity.setSignedDate(new Date());
        }
    }

    @Transactional(readOnly = false)
    public Page<Registration> getRegistrationByOpenId(List<Parameter> parameters, int offset, int limit, String orderby) {
        PageRequest pageRequest = new PageRequest(offset, limit, parameters, orderby);
        List<Parameter> params = pageRequest.getParams();
        String openId = (String) params.get(1).getValue();
        String companyId = (String) params.get(0).getValue();
        TreeSet<Registration> registrations = new TreeSet<>(new Comparator<Registration>() {
            @Override
            public int compare(Registration o1, Registration o2) {
                long t1 = o1.getUpdateDate() == null ? 0L : o1.getUpdateDate().getTime();
                long t2 = o2.getUpdateDate() == null ? 0L : o2.getUpdateDate().getTime();
                int byTime = Long.compare(t2, t1);
                return byTime != 0 ? byTime : o1.getId().compareTo(o2.getId());
            }
        });
        //通过openid获取到对应的用户
        List<Patient> byOpenId = patientService.getByOpenId(openId,companyId);
        for (Patient patient : byOpenId) {
            List<Registration> registrationList = this.dao.getByPatientId(patient.getId());
            for (Registration registration : registrationList) {
                registrations.add(registration);
            }
        }
        List<Registration> list = new ArrayList<>(registrations);
        int from = Math.min(Math.max(offset, 0), list.size());
        int to = Math.min(from + limit, list.size());
        List<Registration> registrationList = list.subList(from, to);
        return new Page(list.size(),registrationList);
    }

    @Transactional(readOnly = false)
    public int wxReturnPay(Registration registrations) {
        int i = dao.wxReturnPay(registrations);

        return i;
    }


    public Page<ReceptionEvt> wxListPages(PageRegistration pageRegistration) {
        List<String> strings = this.dao.wxCount(pageRegistration);
        int total=strings.size();
        List<Registration> list = null;
        List<ReceptionEvt> lists = new ArrayList<>();
        if (total > 0) {

            List<String> strings1 = this.dao.wxListPages(pageRegistration);
            System.out.println(strings1);

            if(strings1.size()>0){
               // list = this.dao.findById(strings1,pageRegistration);
                for (String s : strings1) {
                    ReceptionEvt receptionEvt = medicalRecordService.allNewQuery(s, null);
                    lists.add(receptionEvt);
                }
            }
        }

        return new Page((long)total, lists);
    }

    public Page<ReceptionEvt> wxDispensingListPages(PageRegistration pageRegistration) {
        List<String> strings = this.dao.wxDispensingCount(pageRegistration);
        int total=strings.size();
        List<Registration> list = null;
        List<ReceptionEvt> lists = new ArrayList<>();
        if (total > 0) {

            List<String> strings1 = this.dao.wxDispensingListPages(pageRegistration);
            System.out.println(strings1);

            if(strings1.size()>0){
                // list = this.dao.findById(strings1,pageRegistration);
                for (String s : strings1) {
                    ReceptionEvt receptionEvt = medicalRecordService.allNewQuery(s, null);
                    lists.add(receptionEvt);
                }
            }
        }

        return new Page((long)total, lists);
    }

    @Transactional(readOnly = false)
    public int registrationupdate(Registration registrations) {
        int i = dao.registrationupdate(registrations);

        return i;
    }

    @Transactional(readOnly = false)
    public int medicalrecordinserts(MedicalRecord medicalRecord) {
        medicalRecord.setDiagnose("");
        medicalRecord.setId(IdGen.uuid());
        medicalRecord.setCompany(SessionUtils.getUser().getCompany());
        medicalRecord.setCreateBy(SessionUtils.getUser().getUpdateBy());
        medicalRecord.setCreateDate(SessionUtils.getUser().getUpdateDate());
        medicalRecord.setUpdateBy(SessionUtils.getUser().getUpdateBy());
        medicalRecord.setUpdateDate(SessionUtils.getUser().getUpdateDate());
        medicalRecord.setDelFlag("0");
        int result = medicalRecordDao.insert(medicalRecord);
        return result;
    }

}