package com.geeke.common.dao;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 机构参数配置（sys_param_config）读写。
 *
 * <p>预约/大屏令牌等按公司存放，匿名预约页只读取，写操作只发生在登录后的设置页。</p>
 *
 * @author openhis
 * @version 2026-12-03
 */
@Mapper
public interface ParamConfigDao {

    @Select("SELECT config_value FROM sys_param_config"
            + " WHERE company_id = #{companyId} AND config_name = #{configName}"
            + " AND del_flag = '0' LIMIT 1")
    String getValue(@Param("companyId") String companyId,
                    @Param("configName") String configName);

    @Insert("INSERT INTO sys_param_config"
            + " (id, config_name, config_value, company_id, create_by, create_date, update_by, update_date, del_flag)"
            + " VALUES (#{id}, #{configName}, #{configValue}, #{companyId}, #{operator}, NOW(), #{operator}, NOW(), '0')")
    int insert(@Param("id") String id,
               @Param("companyId") String companyId,
               @Param("configName") String configName,
               @Param("configValue") String configValue,
               @Param("operator") String operator);

    @Update("UPDATE sys_param_config SET config_value = #{configValue},"
            + " update_by = #{operator}, update_date = NOW()"
            + " WHERE company_id = #{companyId} AND config_name = #{configName} AND del_flag = '0'")
    int update(@Param("companyId") String companyId,
               @Param("configName") String configName,
               @Param("configValue") String configValue,
               @Param("operator") String operator);
}
