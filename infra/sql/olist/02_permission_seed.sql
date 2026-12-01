-- =============================================================================
-- Olist 权限种子：大区维度 + 大区部门 + 演示账号
--
-- 依赖：01_schema.sql 已执行；sys_dept / sys_user / sys_role 已由 init.sql 初始化。
-- 可重复执行（ON DUPLICATE KEY UPDATE）。
--
-- 账号（密码统一 123456）：
--   olist_admin  ALL           看全国
--   olist_mgr    DEPT_AND_SUB  看 400 及下属 401~405
--   olist_se     DEPT          只看 404 东南部
--   olist_sul    DEPT          只看 405 南部
--
-- 原 Sakila 演示账号（mgr_test / analyst_test / sh_sales 等）由
-- 03_switch_to_olist.sql 重挂到 Olist 大区，销售账号接管 SELF 范围。
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 1. 巴西 5 大区
-- -----------------------------------------------------------------------------
INSERT INTO `olist_region` (`region_id`, `region_code`, `region_name`, `region_name_en`, `sort`)
VALUES (401, 'N',  '北部大区',   'Norte',        1),
       (402, 'NE', '东北部大区', 'Nordeste',     2),
       (403, 'CO', '中西部大区', 'Centro-Oeste', 3),
       (404, 'SE', '东南部大区', 'Sudeste',      4),
       (405, 'S',  '南部大区',   'Sul',          5)
ON DUPLICATE KEY UPDATE
    `region_code` = VALUES(`region_code`),
    `region_name` = VALUES(`region_name`),
    `region_name_en` = VALUES(`region_name_en`),
    `sort` = VALUES(`sort`);

-- -----------------------------------------------------------------------------
-- 2. 27 个州 → 大区
-- -----------------------------------------------------------------------------
INSERT INTO `olist_state_region` (`state`, `state_name`, `region_id`, `region_code`)
VALUES
-- 北部
('AC', 'Acre',                 401, 'N'),
('AP', 'Amapá',                401, 'N'),
('AM', 'Amazonas',             401, 'N'),
('PA', 'Pará',                 401, 'N'),
('RO', 'Rondônia',             401, 'N'),
('RR', 'Roraima',              401, 'N'),
('TO', 'Tocantins',            401, 'N'),
-- 东北部
('AL', 'Alagoas',              402, 'NE'),
('BA', 'Bahia',                402, 'NE'),
('CE', 'Ceará',                402, 'NE'),
('MA', 'Maranhão',             402, 'NE'),
('PB', 'Paraíba',              402, 'NE'),
('PE', 'Pernambuco',           402, 'NE'),
('PI', 'Piauí',                402, 'NE'),
('RN', 'Rio Grande do Norte',  402, 'NE'),
('SE', 'Sergipe',              402, 'NE'),
-- 中西部
('DF', 'Distrito Federal',     403, 'CO'),
('GO', 'Goiás',                403, 'CO'),
('MT', 'Mato Grosso',          403, 'CO'),
('MS', 'Mato Grosso do Sul',   403, 'CO'),
-- 东南部
('ES', 'Espírito Santo',       404, 'SE'),
('MG', 'Minas Gerais',         404, 'SE'),
('RJ', 'Rio de Janeiro',       404, 'SE'),
('SP', 'São Paulo',            404, 'SE'),
-- 南部
('PR', 'Paraná',               405, 'S'),
('RS', 'Rio Grande do Sul',    405, 'S'),
('SC', 'Santa Catarina',       405, 'S')
ON DUPLICATE KEY UPDATE
    `state_name` = VALUES(`state_name`),
    `region_id` = VALUES(`region_id`),
    `region_code` = VALUES(`region_code`);

-- -----------------------------------------------------------------------------
-- 3. 部门：400 Olist 事业部，401~405 五个大区
-- -----------------------------------------------------------------------------
INSERT INTO `sys_dept` (`id`, `name`, `parent_id`, `ancestors`, `sort`, `status`)
VALUES (400, 'Olist 电商事业部', 100, '0,100',       10, 'ACTIVE'),
       (401, 'Olist 北部大区',   400, '0,100,400',  1, 'ACTIVE'),
       (402, 'Olist 东北部大区', 400, '0,100,400',  2, 'ACTIVE'),
       (403, 'Olist 中西部大区', 400, '0,100,400',  3, 'ACTIVE'),
       (404, 'Olist 东南部大区', 400, '0,100,400',  4, 'ACTIVE'),
       (405, 'Olist 南部大区',   400, '0,100,400',  5, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    `name` = VALUES(`name`),
    `parent_id` = VALUES(`parent_id`),
    `ancestors` = VALUES(`ancestors`),
    `sort` = VALUES(`sort`),
    `status` = VALUES(`status`);

-- -----------------------------------------------------------------------------
-- 4. 演示账号（密码明文 123456，与现有演示账号一致）
-- -----------------------------------------------------------------------------
INSERT INTO `sys_user` (`id`, `username`, `password`, `nickname`, `status`)
VALUES (30, 'olist_admin', '123456', 'Olist 管理员',   'ACTIVE'),
       (31, 'olist_mgr',   '123456', 'Olist 全国主管', 'ACTIVE'),
       (32, 'olist_se',    '123456', 'Olist 东南分析', 'ACTIVE'),
       (33, 'olist_sul',   '123456', 'Olist 南部分析', 'ACTIVE')
ON DUPLICATE KEY UPDATE
    `password` = VALUES(`password`),
    `nickname` = VALUES(`nickname`),
    `status` = VALUES(`status`);

INSERT INTO `sys_user_role` (`user_id`, `role_id`)
VALUES (30, 1),  -- ALL
       (31, 2),  -- DEPT_AND_SUB
       (32, 3),  -- DEPT
       (33, 3)   -- DEPT
ON DUPLICATE KEY UPDATE `role_id` = VALUES(`role_id`);

INSERT INTO `sys_user_dept` (`user_id`, `dept_id`)
VALUES (30, 400),
       (31, 400),
       (32, 404),
       (33, 405)
ON DUPLICATE KEY UPDATE `dept_id` = VALUES(`dept_id`);
