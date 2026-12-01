-- 处方模板：补齐 patient_id 列（代码/映射已引用，deploy.sql 基线缺失）
-- 幂等：不存在时才添加
SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'recipetemplate' AND column_name = 'patient_id'
);
SET @ddl = IF(@col_exists = 0,
  'ALTER TABLE recipetemplate ADD COLUMN patient_id bigint DEFAULT NULL COMMENT ''患者id''',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
