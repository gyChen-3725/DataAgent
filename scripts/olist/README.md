# Olist 数据导入与校验

Olist 巴西电商公开数据集（2016-09 ~ 2018-10）的落库脚本。原始 CSV 放在 `data/olist/`，已加入 `.gitignore`。

## 文件

| 文件 | 作用 |
|---|---|
| `infra/sql/olist/01_schema.sql` | 9 张业务表 + 大区维度 + 地理去重视图；含 `dept_id` / `user_id` 权限列 |
| `infra/sql/olist/02_permission_seed.sql` | 5 大区、27 州映射、`sys_dept` 400~405、Olist 专用账号 30~33 |
| `infra/sql/olist/03_switch_to_olist.sql` | 重挂原演示账号到 Olist 大区、删除 Sakila 业务表；执行前先备份 |
| `scripts/olist/load_olist.py` | CSV → MySQL，补齐权限列，导入后校验行数与孤儿记录 |
| `scripts/olist/check_catalog.py` | 对比 `data_agent-olist.yml` 与真实表结构（字段名是否一致） |
| `scripts/olist/smoke_queries.py` | 业务口径冒烟查询（GMV、妥投率、延迟率、复购率等） |
| `scripts/olist/profile_olist.py` | 只读数据质量探测（行数、空值、重复主键、日期范围） |

## 导入顺序

```bash
# 0. 依赖
pip install pandas pymysql pyyaml

# 1. 建表
mysql -u root -p data_agent < infra/sql/olist/01_schema.sql
mysql -u root -p data_agent < infra/sql/olist/02_permission_seed.sql

# 2. 导入（默认清空 olist_* 表后重灌，可重复执行）
python scripts/olist/load_olist.py --data-dir data/olist

# 3. 校验
python scripts/olist/check_catalog.py
python scripts/olist/smoke_queries.py

# 4. 切换到 Olist 主场景（重挂账号 + 删除 Sakila 表；执行前备份）
mysqldump -u root -p data_agent > data_agent_before_cleanup.sql
mysql -u root -p data_agent < infra/sql/olist/03_switch_to_olist.sql
```

只验证流程、暂时不导 100 万行地理表：

```bash
python scripts/olist/load_olist.py --skip-geo
```

## 权限映射

| 维度 | 落法 |
|---|---|
| 行级 DEPT | 客户州 → 巴西 5 大区：401 北部 / 402 东北部 / 403 中西部 / 404 东南部 / 405 南部；`orders` 等事实表冗余 `dept_id` |
| 行级 SELF | `user_id = 20 + crc32(customer_unique_id) % 4`，对应原销售账号 `sh_sales` / `hz_sales` / `nj_sales` / `gz_sales` |
| 演示账号 | `olist_admin`(ALL) / `olist_mgr`(DEPT_AND_SUB) / `olist_se`(DEPT 404) / `olist_sul`(DEPT 405)；原 `mgr_test` / `analyst_test` / 销售账号由 `03_switch_to_olist.sql` 重挂，密码都是 `123456` |
| 脱敏 | `olist_customers.customer_unique_id`、`customer_zip_code_prefix`、评价标题/正文；配置在 `application.yml` 的 `data-agent.sensitive-filter.mask-fields` |

`order_items` / `order_payments` / `order_reviews` 从订单继承 `dept_id` / `user_id`，因此单独查这三张表也会被 `DataScopeRewriter` 注入条件。

## 预期行数

| 表 | 行数 |
|---|---:|
| olist_customers | 99,441 |
| olist_orders | 99,441 |
| olist_order_items | 112,650 |
| olist_order_payments | 103,886 |
| olist_order_reviews | 99,224 |
| olist_sellers | 3,095 |
| olist_products | 32,951 |
| olist_category_translation | 71 |
| olist_geolocation | 1,000,163 |

## 已知数据坑（SQL 前必看）

1. `customer_id` 是订单级，`customer_unique_id` 才是人；复购必须用后者。
2. `order_items` 与 `order_payments` 都是一单多行，直接 JOIN 再 SUM 会成倍放大。
3. `review_id` 有 814 条重复，`olist_order_reviews` 用自增 `id` 做主键；按订单取最新一条。
4. `order_delivered_customer_date` 有 2965 个空值，延迟率分母只能取已妥投订单。
5. `olist_geolocation` 一个 zip 最多 1146 行，分析用 `olist_geolocation_zip` 视图。
6. 2016 年只有零星订单，2018-09/10 数据不完整。
7. 610 个商品无品类，翻译表只有 71 条。
