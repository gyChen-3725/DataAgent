-- =============================================================================
-- 从 Sakila 演示库切换到 Olist 主场景（一次性迁移，可重复执行）
--
-- 前置：
--   1. 已执行 infra/sql/olist/01_schema.sql
--   2. 已执行 infra/sql/olist/02_permission_seed.sql
--   3. 已完成 Olist 数据导入（scripts/olist/load_olist.py）
--
-- 做的事：
--   1. Olist 事实表的 user_id 34~37 → 20~23（复用原销售账号 sh_sales 等）
--   2. 删除 olist_rep1~4 账号
--   3. 把原 Sakila 演示账号重挂到 Olist 大区
--   4. 删除 Sakila 部门分支
--   5. 删除 Sakila 业务表（保留 sys_* / data_agent_* / olist_*）
--
-- 注意：执行前先备份；执行后需要重启 Java 应用，让 DeptTreeCache 重新加载。
-- =============================================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- -----------------------------------------------------------------------------
-- 1. Olist 事实表：销售归属 34~37 → 20~23
-- -----------------------------------------------------------------------------
UPDATE `olist_customers`
SET `user_id` = CASE `user_id` WHEN 34 THEN 20 WHEN 35 THEN 21 WHEN 36 THEN 22 WHEN 37 THEN 23 ELSE `user_id` END
WHERE `user_id` IN (34, 35, 36, 37);

UPDATE `olist_orders`
SET `user_id` = CASE `user_id` WHEN 34 THEN 20 WHEN 35 THEN 21 WHEN 36 THEN 22 WHEN 37 THEN 23 ELSE `user_id` END
WHERE `user_id` IN (34, 35, 36, 37);

UPDATE `olist_order_items`
SET `user_id` = CASE `user_id` WHEN 34 THEN 20 WHEN 35 THEN 21 WHEN 36 THEN 22 WHEN 37 THEN 23 ELSE `user_id` END
WHERE `user_id` IN (34, 35, 36, 37);

UPDATE `olist_order_payments`
SET `user_id` = CASE `user_id` WHEN 34 THEN 20 WHEN 35 THEN 21 WHEN 36 THEN 22 WHEN 37 THEN 23 ELSE `user_id` END
WHERE `user_id` IN (34, 35, 36, 37);

UPDATE `olist_order_reviews`
SET `user_id` = CASE `user_id` WHEN 34 THEN 20 WHEN 35 THEN 21 WHEN 36 THEN 22 WHEN 37 THEN 23 ELSE `user_id` END
WHERE `user_id` IN (34, 35, 36, 37);

-- -----------------------------------------------------------------------------
-- 2. 删除 Olist 专用销售账号（34~37），由原销售账号接管 SELF 范围
-- -----------------------------------------------------------------------------
DELETE FROM `user_profile` WHERE `user_id` IN (34, 35, 36, 37);
DELETE FROM `sys_user_role` WHERE `user_id` IN (34, 35, 36, 37);
DELETE FROM `sys_user_dept` WHERE `user_id` IN (34, 35, 36, 37);
DELETE FROM `sys_user` WHERE `id` IN (34, 35, 36, 37);

-- -----------------------------------------------------------------------------
-- 3. 原 Sakila 演示账号重挂到 Olist 大区
--    10 mgr_test       → 400 Olist 事业部（DEPT_AND_SUB 看 400~405）
--    11 analyst_test   → 404 东南部
--    20 sh_sales       → 404 东南部（SELF，user_id=20）
--    21 hz_sales       → 405 南部  （SELF，user_id=21）
--    22 nj_sales       → 401 北部  （SELF，user_id=22）
--    23 gz_sales       → 402 东北部（SELF，user_id=23）
--    24 hz_analyst     → 405 南部
--    25 nj_analyst     → 403 中西部
--    26 gz_analyst     → 402 东北部
--    27 cross_analyst  → 404 + 405（跨区）
-- -----------------------------------------------------------------------------
DELETE FROM `sys_user_dept`
WHERE `user_id` IN (10, 11, 20, 21, 22, 23, 24, 25, 26, 27);

INSERT INTO `sys_user_dept` (`user_id`, `dept_id`)
VALUES (10, 400),
       (11, 404),
       (20, 404),
       (21, 405),
       (22, 401),
       (23, 402),
       (24, 405),
       (25, 403),
       (26, 402),
       (27, 404),
       (27, 405)
ON DUPLICATE KEY UPDATE `dept_id` = VALUES(`dept_id`);

-- -----------------------------------------------------------------------------
-- 4. 昵称改成 Olist 语义，避免“上海分析员”看巴西数据
-- -----------------------------------------------------------------------------
UPDATE `sys_user` SET `nickname` = 'Olist 全国主管' WHERE `id` = 10;
UPDATE `sys_user` SET `nickname` = 'Olist 东南分析' WHERE `id` = 11;
UPDATE `sys_user` SET `nickname` = 'Olist 东南销售' WHERE `id` = 20;
UPDATE `sys_user` SET `nickname` = 'Olist 南部销售' WHERE `id` = 21;
UPDATE `sys_user` SET `nickname` = 'Olist 北部销售' WHERE `id` = 22;
UPDATE `sys_user` SET `nickname` = 'Olist 东北销售' WHERE `id` = 23;
UPDATE `sys_user` SET `nickname` = 'Olist 南部分析' WHERE `id` = 24;
UPDATE `sys_user` SET `nickname` = 'Olist 中西部分析' WHERE `id` = 25;
UPDATE `sys_user` SET `nickname` = 'Olist 东北部分析' WHERE `id` = 26;
UPDATE `sys_user` SET `nickname` = 'Olist 跨区分析' WHERE `id` = 27;

-- -----------------------------------------------------------------------------
-- 5. 清理 Sakila 部门分支，只保留 100（集团根）+ 400~405（Olist）
-- -----------------------------------------------------------------------------
UPDATE `sys_dept` SET `name` = 'Olist 集团' WHERE `id` = 100;

DELETE FROM `sys_dept`
WHERE `id` IN (
    101,
    110, 111, 112, 113,
    120, 121, 122, 123,
    201,
    210, 211, 212,
    220, 221, 222,
    230, 231, 232,
    301,
    310, 311, 312, 313,
    320, 321, 322
);

-- -----------------------------------------------------------------------------
-- 6. 删除 Sakila 业务表（保留 sys_*、data_agent_*、olist_*）
-- -----------------------------------------------------------------------------
DROP VIEW IF EXISTS
    `actor_info`,
    `customer_list`,
    `film_list`,
    `nicer_but_slower_film_list`,
    `sales_by_film_category`,
    `sales_by_store`,
    `staff_list`;

DROP TABLE IF EXISTS
    `film_text`,
    `film_actor`,
    `film_category`,
    `inventory`,
    `rental`,
    `payment`,
    `customer`,
    `address`,
    `city`,
    `country`,
    `category`,
    `language`,
    `film`,
    `actor`,
    `staff`,
    `store`;

SET FOREIGN_KEY_CHECKS = 1;
