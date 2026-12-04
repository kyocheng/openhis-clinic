package com.geeke.outpatient.entity;

import com.geeke.config.exception.CommonJsonException;
import com.geeke.utils.ResultUtil;
import com.geeke.utils.constants.ErrorEnum;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class PageRegistration {
    private String columnName;
    private int limit;

    /**
     * 排序字段会以 ${columnName} 方式拼入 SQL，必须在入口做白名单校验。
     */
    public void setColumnName(String columnName) {
        if (columnName == null || columnName.trim().isEmpty()) {
            this.columnName = columnName;
            return;
        }
        String value = columnName.trim();
        if (!value.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)?")) {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_60001, "排序字段包含非法字符"));
        }
        this.columnName = value;
    }
    private int offset;
    private String order;
    private String companyId;
    private String recipeStatus;
    private Date updateDate;
    private String status;
    private int chargeStatus=3;
    private int dispensionStatus=3;
    private String recipelType;
    private String patientName;
    private String patientCode;
    private int cureType=3;
    private int infuseType=3;
    private String overlook="3";
    private String doctorid;
    private String openId;

}
