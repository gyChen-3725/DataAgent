-- =============================================================================
-- Olist 巴西电商数据集：业务表 + 数据权限列
--
-- 目标库：data_agent（与 sys_* 权限表同库）
-- 表名前缀 olist_，避免与现有 Sakila 表冲突，也便于整体下线。
--
-- 数据权限设计：
--   dept_id  客户所在大区（401~405，挂在 sys_dept 的 400 Olist 事业部下）
--   user_id  业绩归属销售（20~23，sys_user 中的原销售账号）
--   customers / orders / order_items / order_payments / order_reviews 五张表
--   都冗余这两列，保证任意一张表单独被查询时也能被 DataScopeRewriter 注入条件。
--   sellers / products / geolocation 属于公共维度，不做行级过滤。
--
-- 刻意不建外键：避免 100 万行大表导入时的逐行约束校验和表顺序依赖，
-- 一致性由 ETL 校验脚本保证。
-- =============================================================================

SET NAMES utf8mb4;

DROP VIEW IF EXISTS `olist_geolocation_zip`;

DROP TABLE IF EXISTS `olist_order_reviews`;
DROP TABLE IF EXISTS `olist_order_payments`;
DROP TABLE IF EXISTS `olist_order_items`;
DROP TABLE IF EXISTS `olist_orders`;
DROP TABLE IF EXISTS `olist_customers`;
DROP TABLE IF EXISTS `olist_sellers`;
DROP TABLE IF EXISTS `olist_products`;
DROP TABLE IF EXISTS `olist_category_translation`;
DROP TABLE IF EXISTS `olist_geolocation`;
DROP TABLE IF EXISTS `olist_state_region`;
DROP TABLE IF EXISTS `olist_region`;

-- -----------------------------------------------------------------------------
-- 大区维度：巴西 5 大区，region_id 同时作为 sys_dept.dept_id 使用
-- -----------------------------------------------------------------------------
CREATE TABLE `olist_region` (
  `region_id`   bigint      NOT NULL COMMENT '大区ID（与 sys_dept.id 一致：401~405）',
  `region_code` varchar(8)  NOT NULL COMMENT '大区代码：N/NE/CO/SE/S',
  `region_name` varchar(32) NOT NULL COMMENT '大区中文名',
  `region_name_en` varchar(32) NOT NULL COMMENT '大区英文名',
  `sort`        int         NOT NULL DEFAULT 0 COMMENT '显示顺序',
  PRIMARY KEY (`region_id`),
  UNIQUE KEY `uk_olist_region_code` (`region_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Olist 业务大区维度';

CREATE TABLE `olist_state_region` (
  `state`       char(2)     NOT NULL COMMENT '巴西州缩写（27 个：26 州 + DF）',
  `state_name`  varchar(64) NOT NULL COMMENT '州全名（葡萄牙语）',
  `region_id`   bigint      NOT NULL COMMENT '所属大区ID（olist_region.region_id）',
  `region_code` varchar(8)  NOT NULL COMMENT '大区代码冗余，便于直接分组',
  PRIMARY KEY (`state`),
  KEY `idx_olist_state_region_region` (`region_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='巴西州 → 大区映射';

-- -----------------------------------------------------------------------------
-- 客户：customer_id 是订单级主键，customer_unique_id 才是自然人
-- -----------------------------------------------------------------------------
CREATE TABLE `olist_customers` (
  `customer_id`             varchar(32) NOT NULL COMMENT '订单级客户ID（每单一个）',
  `customer_unique_id`      varchar(32) NOT NULL COMMENT '自然人唯一ID（复购分析必须用这一列）',
  `customer_zip_code_prefix` char(5)    NOT NULL COMMENT '邮编前缀（5 位）',
  `customer_city`           varchar(64) NOT NULL COMMENT '客户城市',
  `customer_state`          char(2)     NOT NULL COMMENT '客户州缩写',
  `dept_id`                 bigint      NOT NULL COMMENT '数据权限：客户所在大区（sys_dept.id）',
  `user_id`                 bigint      NOT NULL COMMENT '数据权限：业绩归属销售（sys_user.id）',
  PRIMARY KEY (`customer_id`),
  KEY `idx_olist_customers_unique` (`customer_unique_id`),
  KEY `idx_olist_customers_state` (`customer_state`),
  KEY `idx_olist_customers_dept` (`dept_id`),
  KEY `idx_olist_customers_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Olist 客户（订单级）';

-- -----------------------------------------------------------------------------
-- 订单：一单一行；5 个时间戳，其中 3 个可空
-- -----------------------------------------------------------------------------
CREATE TABLE `olist_orders` (
  `order_id`                   varchar(32) NOT NULL COMMENT '订单ID',
  `customer_id`                varchar(32) NOT NULL COMMENT '订单级客户ID',
  `order_status`               varchar(16) NOT NULL COMMENT '状态：delivered/shipped/canceled/unavailable/invoiced/processing/created/approved',
  `order_purchase_timestamp`   datetime    NOT NULL COMMENT '下单时间',
  `order_approved_at`          datetime    NULL COMMENT '支付审批时间（可空）',
  `order_delivered_carrier_date` datetime  NULL COMMENT '交给承运商时间（可空）',
  `order_delivered_customer_date` datetime NULL COMMENT '客户签收时间（可空；未妥投为 NULL）',
  `order_estimated_delivery_date` datetime NOT NULL COMMENT '承诺送达时间',
  `dept_id`                    bigint      NOT NULL COMMENT '数据权限：客户所在大区',
  `user_id`                    bigint      NOT NULL COMMENT '数据权限：业绩归属销售',
  PRIMARY KEY (`order_id`),
  KEY `idx_olist_orders_customer` (`customer_id`),
  KEY `idx_olist_orders_purchase` (`order_purchase_timestamp`),
  KEY `idx_olist_orders_status` (`order_status`),
  KEY `idx_olist_orders_dept` (`dept_id`),
  KEY `idx_olist_orders_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Olist 订单主表';

-- -----------------------------------------------------------------------------
-- 订单项：一单多行；金额类指标的唯一正确来源（price + freight_value）
-- -----------------------------------------------------------------------------
CREATE TABLE `olist_order_items` (
  `order_id`           varchar(32)  NOT NULL COMMENT '订单ID',
  `order_item_id`      int          NOT NULL COMMENT '订单内商品序号（从 1 开始）',
  `product_id`         varchar(32)  NOT NULL COMMENT '商品ID',
  `seller_id`          varchar(32)  NOT NULL COMMENT '卖家ID',
  `shipping_limit_date` datetime    NOT NULL COMMENT '卖家发货截止时间',
  `price`              decimal(10,2) NOT NULL COMMENT '商品金额（不含运费）',
  `freight_value`      decimal(10,2) NOT NULL COMMENT '运费',
  `dept_id`            bigint       NOT NULL COMMENT '数据权限：继承订单所属大区',
  `user_id`            bigint       NOT NULL COMMENT '数据权限：继承订单归属销售',
  PRIMARY KEY (`order_id`, `order_item_id`),
  KEY `idx_olist_items_product` (`product_id`),
  KEY `idx_olist_items_seller` (`seller_id`),
  KEY `idx_olist_items_dept` (`dept_id`),
  KEY `idx_olist_items_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Olist 订单商品明细（订单项粒度）';

-- -----------------------------------------------------------------------------
-- 支付：一单可多行（分期/券）；按订单汇总前必须先 GROUP BY order_id
-- -----------------------------------------------------------------------------
CREATE TABLE `olist_order_payments` (
  `order_id`             varchar(32)  NOT NULL COMMENT '订单ID',
  `payment_sequential`   int          NOT NULL COMMENT '支付序号（一单多行）',
  `payment_type`         varchar(20)  NOT NULL COMMENT '支付方式：credit_card/boleto/voucher/debit_card/not_defined',
  `payment_installments` int          NOT NULL COMMENT '分期数',
  `payment_value`        decimal(10,2) NOT NULL COMMENT '本笔支付金额',
  `dept_id`              bigint       NOT NULL COMMENT '数据权限：继承订单所属大区',
  `user_id`              bigint       NOT NULL COMMENT '数据权限：继承订单归属销售',
  PRIMARY KEY (`order_id`, `payment_sequential`),
  KEY `idx_olist_payments_type` (`payment_type`),
  KEY `idx_olist_payments_dept` (`dept_id`),
  KEY `idx_olist_payments_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Olist 支付记录';

-- -----------------------------------------------------------------------------
-- 评价：review_id 有重复（814 行），用自增主键；按订单取最新一条
-- -----------------------------------------------------------------------------
CREATE TABLE `olist_order_reviews` (
  `id`                     bigint       NOT NULL AUTO_INCREMENT COMMENT '自增主键（review_id 在公开数据中有重复）',
  `review_id`              varchar(64)  NOT NULL COMMENT '评价ID',
  `order_id`               varchar(32)  NOT NULL COMMENT '订单ID',
  `review_score`           tinyint      NOT NULL COMMENT '评分 1~5',
  `review_comment_title`   varchar(255) NULL COMMENT '评价标题（可空；默认脱敏）',
  `review_comment_message` text         NULL COMMENT '评价正文（可空；默认脱敏）',
  `review_creation_date`   datetime     NOT NULL COMMENT '评价创建时间',
  `review_answer_timestamp` datetime    NOT NULL COMMENT '评价回复时间',
  `dept_id`                bigint       NOT NULL COMMENT '数据权限：继承订单所属大区',
  `user_id`                bigint       NOT NULL COMMENT '数据权限：继承订单归属销售',
  PRIMARY KEY (`id`),
  KEY `idx_olist_reviews_review` (`review_id`),
  KEY `idx_olist_reviews_order` (`order_id`),
  KEY `idx_olist_reviews_score` (`review_score`),
  KEY `idx_olist_reviews_dept` (`dept_id`),
  KEY `idx_olist_reviews_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Olist 订单评价';

-- -----------------------------------------------------------------------------
-- 卖家：公共维度，但保留 dept_id 便于按大区分析卖家分布
-- -----------------------------------------------------------------------------
CREATE TABLE `olist_sellers` (
  `seller_id`              varchar(32) NOT NULL COMMENT '卖家ID',
  `seller_zip_code_prefix` char(5)     NOT NULL COMMENT '邮编前缀',
  `seller_city`            varchar(64) NOT NULL COMMENT '卖家城市',
  `seller_state`           char(2)     NOT NULL COMMENT '卖家州缩写',
  `dept_id`                bigint      NOT NULL COMMENT '卖家所在大区（仅分析用，不做行级权限）',
  PRIMARY KEY (`seller_id`),
  KEY `idx_olist_sellers_state` (`seller_state`),
  KEY `idx_olist_sellers_dept` (`dept_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Olist 卖家';

-- -----------------------------------------------------------------------------
-- 商品：610 个商品无品类；原始 CSV 字段名拼写为 lenght，这里改为正确拼写
-- -----------------------------------------------------------------------------
CREATE TABLE `olist_products` (
  `product_id`                 varchar(32) NOT NULL COMMENT '商品ID',
  `product_category_name`      varchar(64) NULL COMMENT '品类（葡萄牙语，可空；需关联翻译表）',
  `product_name_length`        int         NULL COMMENT '商品名长度（原始字段名 product_name_lenght）',
  `product_description_length` int         NULL COMMENT '描述长度（原始字段名 product_description_lenght）',
  `product_photos_qty`         int         NULL COMMENT '图片数量',
  `product_weight_g`           int         NULL COMMENT '重量（克）',
  `product_length_cm`          int         NULL COMMENT '长度（厘米）',
  `product_height_cm`          int         NULL COMMENT '高度（厘米）',
  `product_width_cm`           int         NULL COMMENT '宽度（厘米）',
  PRIMARY KEY (`product_id`),
  KEY `idx_olist_products_category` (`product_category_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Olist 商品';

-- -----------------------------------------------------------------------------
-- 地理：100 万行、一个 zip 最多 1146 行；明细表只做参考，分析请用去重视图
-- -----------------------------------------------------------------------------
CREATE TABLE `olist_geolocation` (
  `id`                        bigint       NOT NULL AUTO_INCREMENT COMMENT '自增主键（原始数据一个 zip 多行）',
  `geolocation_zip_code_prefix` char(5)    NOT NULL COMMENT '邮编前缀',
  `geolocation_lat`           decimal(10,6) NOT NULL COMMENT '纬度',
  `geolocation_lng`           decimal(10,6) NOT NULL COMMENT '经度',
  `geolocation_city`          varchar(64)  NOT NULL COMMENT '城市',
  `geolocation_state`         char(2)      NOT NULL COMMENT '州缩写',
  PRIMARY KEY (`id`),
  KEY `idx_olist_geo_zip` (`geolocation_zip_code_prefix`),
  KEY `idx_olist_geo_state` (`geolocation_state`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Olist 邮编地理明细（原始 100 万行，JOIN 前必须去重）';

CREATE OR REPLACE VIEW `olist_geolocation_zip` AS
SELECT `geolocation_zip_code_prefix` AS `zip_code_prefix`,
       ROUND(AVG(`geolocation_lat`), 6) AS `lat`,
       ROUND(AVG(`geolocation_lng`), 6) AS `lng`,
       COUNT(*) AS `point_count`
FROM `olist_geolocation`
GROUP BY `geolocation_zip_code_prefix`;

-- -----------------------------------------------------------------------------
-- 品类翻译：71 条，覆盖不了全部品类（少数品类翻不到）
-- -----------------------------------------------------------------------------
CREATE TABLE `olist_category_translation` (
  `product_category_name`         varchar(64) NOT NULL COMMENT '品类（葡萄牙语）',
  `product_category_name_english` varchar(64) NOT NULL COMMENT '品类英文名',
  PRIMARY KEY (`product_category_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Olist 品类葡英翻译';
