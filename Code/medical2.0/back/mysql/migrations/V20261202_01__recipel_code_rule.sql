-- 处方编号规则：yyyyMMdd + 6 位日序号
-- 背景：原先由 Redis INCR 维护当日计数，现改由 sys_squence 表计数
-- 幂等：重复执行只更新规则定义

INSERT INTO sys_code_rule
  (id, code, name, rule_def, remarks, create_by, create_date, update_by, update_date, del_flag)
VALUES
  (2026120200001, 'recipel_code', '处方编号',
   '${biz.createDate?string(''yyyyMMdd'')}${seq?left_pad(6, "0")}',
   '年月日+6位日序号，由 sys_squence 计数',
   'system', NOW(), 'system', NOW(), '0')
ON DUPLICATE KEY UPDATE
  name = '处方编号',
  rule_def = '${biz.createDate?string(''yyyyMMdd'')}${seq?left_pad(6, "0")}',
  update_by = 'system',
  update_date = NOW();
