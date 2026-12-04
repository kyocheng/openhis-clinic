-- ============================================================================
-- 南美社区卫生服务中心 · 重装后只读验证
-- 用法：mysql ... md_yzs < deploy/verify-nanmei-init.sql
-- 说明：只读，不修改数据；所有检查输出 OK/FAIL，最后输出汇总。
-- ============================================================================
SET NAMES utf8mb4;

SELECT 'clinic_exists' AS check_name,
       IF(COUNT(*) = 1, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM org_company
WHERE id = 2097952229740306433 AND name = '南美社区卫生服务中心';

SELECT 'clinic_parent' AS check_name,
       IF(COUNT(*) = 1, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM org_company
WHERE id = 2026120400000000100 AND parent_id = 0 AND is_institution = 1;

SELECT 'clinic_version' AS check_name,
       IF(COUNT(*) = 1, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM clinic_version
WHERE id = 2026120400000000009 AND role_id = 2026120400000000000 AND code = 'nanmei';

SELECT 'roles' AS check_name,
       IF(COUNT(*) = 5, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM sys_role
WHERE id IN (2026120400000000001,2026120400000000002,2026120400000000003,
             2026120400000000004,2026120400000000005)
  AND company_id = 2097952229740306433 AND del_flag = '0';

SELECT 'users' AS check_name,
       IF(COUNT(*) = 7, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM sys_user
WHERE company_id = 2097952229740306433 AND del_flag = '0';

SELECT 'user_ext' AS check_name,
       IF(COUNT(*) = 7, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM sys_user_ext
WHERE company_id = 2097952229740306433 AND del_flag = '0';

SELECT 'user_tenant' AS check_name,
       IF(COUNT(*) = 7, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM user_tenant
WHERE tenant_id = 2097952229740306433 AND del_flag = '0';

SELECT 'user_role' AS check_name,
       IF(COUNT(*) = 7, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM sys_user_role
WHERE company_id = '2097952229740306433' AND del_flag = '0';

SELECT 'offices' AS check_name,
       IF(COUNT(*) = 4, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM clinic_office
WHERE company_id = 2097952229740306433 AND del_flag = '0'
  AND code IN ('QK001','HL001','GH001','YF001');

SELECT 'drugs' AS check_name,
       IF(COUNT(*) = 34, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM drug
WHERE company_id = 2097952229740306433 AND del_flag = '0';

SELECT 'cost_items' AS check_name,
       IF(COUNT(*) = 8, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM cost_item
WHERE company_id = 2097952229740306433 AND del_flag = '0';

SELECT 'stock_batches' AS check_name,
       IF(COUNT(*) = 34, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM supplier_stock
WHERE company_id = 2097952229740306433 AND del_flag = '0';

SELECT 'stock_inventory_mismatch' AS check_name,
       IF(COUNT(*) = 0, 'OK', 'FAIL') AS ok,
       CONCAT('mismatch=', COUNT(*)) AS detail
FROM drug d
JOIN medicinal_stock_control m
  ON m.drug_stuff_id = d.id AND m.company_id = d.company_id
WHERE d.company_id = 2097952229740306433 AND d.del_flag = '0'
  AND m.surplus_stock <> d.inventory;

SELECT 'stock_layer_mismatch' AS check_name,
       IF(COUNT(*) = 0, 'OK', 'FAIL') AS ok,
       CONCAT('mismatch=', COUNT(*)) AS detail
FROM medicinal_stock_control m
WHERE m.company_id = 2097952229740306433
  AND m.surplus_stock <> (
    SELECT IFNULL(SUM(s.surplus_stock), 0)
    FROM medicinal_storage_control s
    WHERE s.drug_stuff_id = m.drug_stuff_id
      AND s.company_id = m.company_id
      AND s.del_flag = '0'
  );

SELECT 'case_templates' AS check_name,
       IF(COUNT(*) = 12, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM casehistorymbgl
WHERE company_id = '2097952229740306433' AND del_flag = '0' AND mblx = '0';

SELECT 'case_vitals_blank' AS check_name,
       IF(COUNT(*) = 0, 'OK', 'FAIL') AS ok,
       CONCAT('non_blank=', COUNT(*)) AS detail
FROM casehistorymbgl
WHERE company_id = '2097952229740306433' AND del_flag = '0'
  AND (temperature IS NOT NULL AND temperature <> ''
       OR pulse IS NOT NULL AND pulse <> ''
       OR breathe IS NOT NULL AND breathe <> ''
       OR blood_pressure IS NOT NULL AND blood_pressure <> '');

SELECT 'recipe_templates' AS check_name,
       IF(COUNT(*) = 16, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM recipetemplate
WHERE company_id = 2097952229740306433 AND del_flag = '0' AND category = '1';

SELECT 'recipe_types' AS check_name,
       IF(COUNT(DISTINCT type) >= 3, 'OK', 'FAIL') AS ok,
       CONCAT('types=', GROUP_CONCAT(DISTINCT type ORDER BY type)) AS detail
FROM recipetemplate
WHERE company_id = 2097952229740306433 AND del_flag = '0';

SELECT 'orphan_drug_detail' AS check_name,
       IF(COUNT(*) = 0, 'OK', 'FAIL') AS ok,
       CONCAT('orphan=', COUNT(*)) AS detail
FROM recipetemplate_detail d
JOIN recipetemplate_info i ON i.id = d.recipetemplate_info_id
JOIN recipetemplate t ON t.id = i.recipetemplate_id AND t.del_flag = '0'
LEFT JOIN drug dr ON dr.id = d.drug_stuff_id AND dr.company_id = d.company_id AND dr.del_flag = '0'
WHERE t.company_id = 2097952229740306433
  AND d.stuff_type IN ('0','1','2') AND dr.id IS NULL;

SELECT 'orphan_cost_detail' AS check_name,
       IF(COUNT(*) = 0, 'OK', 'FAIL') AS ok,
       CONCAT('orphan=', COUNT(*)) AS detail
FROM recipetemplate_detail d
JOIN recipetemplate_info i ON i.id = d.recipetemplate_info_id
JOIN recipetemplate t ON t.id = i.recipetemplate_id AND t.del_flag = '0'
LEFT JOIN cost_item c ON c.id = d.drug_stuff_id AND c.company_id = d.company_id AND c.del_flag = '0'
WHERE t.company_id = 2097952229740306433
  AND d.stuff_type = '3' AND c.id IS NULL;

SELECT 'recipe_fee_mismatch' AS check_name,
       IF(COUNT(*) = 0, 'OK', 'FAIL') AS ok,
       CONCAT('mismatch=', COUNT(*)) AS detail
FROM recipetemplate_detail d
JOIN recipetemplate_info i ON i.id = d.recipetemplate_info_id
JOIN recipetemplate t ON t.id = i.recipetemplate_id AND t.del_flag = '0'
LEFT JOIN drug dr ON dr.id = d.drug_stuff_id AND dr.company_id = d.company_id
WHERE t.company_id = 2097952229740306433
  AND d.stuff_type IN ('0','1','2')
  AND ABS(d.all_fee - IF(d.is_unpack_sell = 1,
                         d.unit_price * d.total,
                         d.unit_price * d.total / NULLIF(dr.preparation, 0))) > 0.02;

SELECT 'info_fee_mismatch' AS check_name,
       IF(COUNT(*) = 0, 'OK', 'FAIL') AS ok,
       CONCAT('mismatch=', COUNT(*)) AS detail
FROM recipetemplate_info i
JOIN recipetemplate t ON t.id = i.recipetemplate_id AND t.del_flag = '0'
JOIN (SELECT recipetemplate_info_id, SUM(all_fee) s
      FROM recipetemplate_detail GROUP BY recipetemplate_info_id) x
  ON x.recipetemplate_info_id = i.id
WHERE t.company_id = 2097952229740306433 AND ABS(i.fee - x.s) > 0.02;

SELECT 'queue_table' AS check_name,
       IF(COUNT(*) = 1, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name = 'queue_ticket';

SELECT 'queue_menu' AS check_name,
       IF(COUNT(*) = 1, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM sys_router
WHERE id = 2026120300000000001 AND code = 'queue/desk' AND del_flag = '0';

SELECT 'worker_node' AS check_name,
       IF(COUNT(*) = 1, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name = 'WORKER_NODE';

SELECT 'patient_id_column' AS check_name,
       IF(COUNT(*) = 1, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'recipetemplate' AND column_name = 'patient_id';

SELECT 'params' AS check_name,
       IF(COUNT(*) >= 10, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM sys_param_config
WHERE company_id = 2097952229740306433 AND del_flag = '0';

SELECT 'schedules' AS check_name,
       IF(COUNT(*) = 120, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM scheduling_data
WHERE company_id = 2097952229740306433 AND del_flag = '0';

SELECT 'super_password' AS check_name,
       IF(COUNT(*) = 1, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM sys_user
WHERE id = 1000 AND login_name = 'super'
  AND login_password = 'd8e9188a1a8888a54de9f7d6e62cdf5a';

SELECT 'system_password' AS check_name,
       IF(COUNT(*) = 1, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM sys_user
WHERE id = 1001 AND login_name = 'system'
  AND login_password = 'bb2e9bde1d8639384a237f08dba64c9d';

SELECT 'doctor_key_permissions' AS check_name,
       IF(COUNT(*) >= 4, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM sys_resource x
JOIN sys_resource_permission p ON p.resource_id = x.id
WHERE p.role_id = 2026120400000000002
  AND x.permission IN ('medicalOutpatientRecord:list','blmb:list','recipeTemplate:list','registration:create');

SELECT 'nurse_key_permissions' AS check_name,
       IF(COUNT(*) >= 3, 'OK', 'FAIL') AS ok,
       CONCAT('count=', COUNT(*)) AS detail
FROM sys_resource x
JOIN sys_resource_permission p ON p.resource_id = x.id
WHERE p.role_id = 2026120400000000003
  AND x.permission IN ('registration:list','infusion:update','inspectionCheck:list');

SELECT 'nurse_no_prescribe' AS check_name,
       IF(COUNT(*) = 0, 'OK', 'FAIL') AS ok,
       CONCAT('forbidden=', COUNT(*)) AS detail
FROM sys_resource x
JOIN sys_resource_permission p ON p.resource_id = x.id
WHERE p.role_id = 2026120400000000003
  AND (x.permission LIKE 'recipeTemplate:%'
       OR x.permission LIKE 'blmb:%'
       OR x.permission LIKE 'dispensing:%'
       OR x.permission LIKE 'admin/%');

SELECT IF(SUM(ok = 'FAIL') = 0, 'ALL CHECKS OK', CONCAT('FAILURES: ', SUM(ok = 'FAIL'))) AS summary
FROM (
  SELECT 'clinic_exists' check_name, IF(COUNT(*) = 1, 'OK', 'FAIL') ok FROM org_company WHERE id = 2097952229740306433 AND name = '南美社区卫生服务中心'
  UNION ALL SELECT 'drugs', IF(COUNT(*) = 34, 'OK', 'FAIL') FROM drug WHERE company_id = 2097952229740306433 AND del_flag = '0'
  UNION ALL SELECT 'case_templates', IF(COUNT(*) = 12, 'OK', 'FAIL') FROM casehistorymbgl WHERE company_id = '2097952229740306433' AND del_flag = '0'
  UNION ALL SELECT 'recipe_templates', IF(COUNT(*) = 16, 'OK', 'FAIL') FROM recipetemplate WHERE company_id = 2097952229740306433 AND del_flag = '0'
  UNION ALL SELECT 'stock_mismatch', IF(COUNT(*) = 0, 'OK', 'FAIL') FROM drug d JOIN medicinal_stock_control m ON m.drug_stuff_id = d.id AND m.company_id = d.company_id WHERE d.company_id = 2097952229740306433 AND d.del_flag = '0' AND m.surplus_stock <> d.inventory
  UNION ALL SELECT 'queue_ticket', IF(COUNT(*) = 1, 'OK', 'FAIL') FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'queue_ticket'
  UNION ALL SELECT 'super_password', IF(COUNT(*) = 1, 'OK', 'FAIL') FROM sys_user WHERE id = 1000 AND login_name = 'super' AND login_password = 'd8e9188a1a8888a54de9f7d6e62cdf5a'
  UNION ALL SELECT 'system_password', IF(COUNT(*) = 1, 'OK', 'FAIL') FROM sys_user WHERE id = 1001 AND login_name = 'system' AND login_password = 'bb2e9bde1d8639384a237f08dba64c9d'
) t;
