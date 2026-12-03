-- ============================================================================
-- 大屏叫号：排队号表 + 「门诊/叫号台」菜单
--
-- 说明：
--   1. 只新增一张表 queue_ticket，不改动 registration 等核心表结构；
--   2. 菜单权限复制自「登记信息」菜单，保证现有管理员/医生角色登录后可见；
--   3. 全部语句幂等，可重复执行（deploy/reset-db.sh 会依次执行 migrations 目录）。
-- ============================================================================

SET NAMES utf8;

-- ----------------------------------------------------------------------------
-- 1. 排队号表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `queue_ticket` (
  `id` bigint(21) NOT NULL COMMENT '主键',
  `company_id` bigint(21) NOT NULL COMMENT '诊所id',
  `department_id` bigint(21) DEFAULT NULL COMMENT '科室id',
  `doctor_id` bigint(21) NOT NULL COMMENT '医生id',
  `registration_id` bigint(21) NOT NULL COMMENT '挂号id',
  `ticket_date` date NOT NULL COMMENT '排队日期',
  `ticket_no` int(11) NOT NULL COMMENT '当日该医生的排队号',
  `status` varchar(1) NOT NULL DEFAULT '0' COMMENT '状态（0待叫 1已叫 2过号 3已就诊 4作废）',
  `call_time` datetime DEFAULT NULL COMMENT '最近一次叫号时间',
  `call_count` int(11) NOT NULL DEFAULT '0' COMMENT '叫号次数（含重呼）',
  `create_by` varchar(64) NOT NULL COMMENT '创建者',
  `create_date` datetime NOT NULL COMMENT '创建时间',
  `update_by` varchar(64) NOT NULL COMMENT '更新者',
  `update_date` datetime NOT NULL COMMENT '更新时间',
  `del_flag` varchar(1) NOT NULL DEFAULT '0' COMMENT '删除标记（0：正常；1：删除）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_registration` (`registration_id`),
  UNIQUE KEY `uk_no` (`company_id`,`doctor_id`,`ticket_date`,`ticket_no`),
  KEY `idx_board` (`company_id`,`ticket_date`,`doctor_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 ROW_FORMAT=DYNAMIC COMMENT='叫号队列';

-- ----------------------------------------------------------------------------
-- 2. 菜单：门诊 / 叫号台
-- ----------------------------------------------------------------------------
SET @parent_id := (
  SELECT parent_id FROM sys_router
  WHERE code = 'outpatient/registration' AND del_flag = '0'
  ORDER BY id LIMIT 1
);
SET @perm_source_router := (
  SELECT id FROM sys_router
  WHERE code = 'outpatient/registration' AND del_flag = '0'
  ORDER BY id LIMIT 1
);
SET @queue_router_id := 2026120300000000001;
SET @router_exists := (SELECT COUNT(*) FROM sys_router WHERE id = @queue_router_id);

INSERT INTO sys_router (
  id, code, url, parent_id, ids, name, sort, can_permission, is_locked,
  properties, remarks, create_by, create_date, update_by, update_date, del_flag
)
SELECT
  @queue_router_id,
  'queue/desk',
  'queue/desk',
  @parent_id,
  CONCAT('0.', @parent_id, '.', @queue_router_id, '.'),
  '叫号大屏',
  120000,
  '1',
  '0',
  '{"meta":{"requiresAuth":true},"cssClass":"people","component":"RouterView","nameFullPath":"门诊/叫号大屏"}',
  NULL,
  'system', NOW(), 'system', NOW(), '0'
FROM DUAL
WHERE @parent_id IS NOT NULL
  AND @router_exists = 0;

-- 已存在旧菜单（上一版为“叫号台”）时更新为最终名称，保证可重复执行
UPDATE sys_router
SET name = '叫号大屏',
    properties = '{"meta":{"requiresAuth":true},"cssClass":"people","component":"RouterView","nameFullPath":"门诊/叫号大屏"}'
WHERE id = @queue_router_id;

-- ----------------------------------------------------------------------------
-- 3. 菜单授权：把「登记信息」菜单已有的角色复制给「叫号台」
-- ----------------------------------------------------------------------------
SET @perm_base := (SELECT IFNULL(MAX(id), 0) FROM sys_router_permission);
SET @rn := 0;

DROP TEMPORARY TABLE IF EXISTS tmp_queue_desk_roles;
CREATE TEMPORARY TABLE tmp_queue_desk_roles (
  role_id bigint(20) unsigned NOT NULL,
  PRIMARY KEY (role_id)
) ENGINE=InnoDB;

INSERT INTO tmp_queue_desk_roles (role_id)
SELECT DISTINCT p.role_id
FROM sys_router_permission p
WHERE p.router_id = @perm_source_router
  AND p.role_id NOT IN (
    SELECT q.role_id FROM sys_router_permission q WHERE q.router_id = @queue_router_id
  );

INSERT INTO sys_router_permission (id, role_id, router_id)
SELECT @perm_base + (@rn := @rn + 1), t.role_id, @queue_router_id
FROM tmp_queue_desk_roles t;

DROP TEMPORARY TABLE IF EXISTS tmp_queue_desk_roles;

-- ----------------------------------------------------------------------------
-- 4. 修正 sys_param_config 的唯一索引
--
--    原索引把 config_name 建成全局唯一，导致第二个诊所无法保存同名配置
--    （慢性病天数/挂号费/大屏令牌等都存在这个问题）。这里改为
--    (company_id, config_name) 唯一；先加新索引再删旧索引，失败也不会丢唯一约束。
-- ----------------------------------------------------------------------------
SET @uk_exists := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'sys_param_config'
    AND index_name = 'uk_company_config'
);
SET @ddl := IF(@uk_exists = 0,
  'ALTER TABLE sys_param_config ADD UNIQUE KEY uk_company_config (company_id, config_name)',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @old_uniq_exists := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'sys_param_config'
    AND index_name = 'sys_param_config_config_name_uindex'
);
SET @ddl := IF(@old_uniq_exists > 0,
  'ALTER TABLE sys_param_config DROP INDEX sys_param_config_config_name_uindex',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
