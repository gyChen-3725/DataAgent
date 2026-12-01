---
title: "从 Sakila 到 Olist：给 Data Agent 换一套真实电商业务场景"
date: 2026-11-30
tags: [DataAgent, Olist, Text2SQL, 数据权限, 数据分析, 工程实践]
summary: "把教学库 Sakila 换成 Olist 巴西电商数据集：9 张表、10 万订单、100 万地理行，以及数据权限、脱敏、口径治理和评测设计的完整落地记录。"
---

# 从 Sakila 到 Olist：给 Data Agent 换一套真实电商业务场景

做 Data Agent 到一定阶段，会有一种很具体的“玩具感”：

SQL 能生成、图能画、报告也能写，但业务问题一开口就是“影片租赁”“某部电影被租了多少次”。数据是 Sakila——MySQL 官方教学库，2005 年的 DVD 租赁样本，1,000 部电影、599 位客户、1.6 万条租赁记录。它很适合学 SQL，但不适合证明一个数据分析 Agent 能在真实业务里干活。

所以我决定把主场景换成 **Olist 巴西电商数据集**：9 张表、约 10 万订单、100 万行地理数据，2016-09 到 2018-10 的真实（匿名化）电商交易快照。

这篇文章记录这次迁移的完整过程：为什么选 Olist、数据模型和粒度、七个必须先处理的数据陷阱、权限与脱敏怎么落到真实表上、Agent 的 schema 字典和业务口径怎么重建，以及最后怎么用一套评测证明它真的变好了。

---

## 一、为什么换掉 Sakila

Sakila 的问题不是“数据少”，而是**业务语义太弱**：

| 维度 | Sakila | Olist |
|---|---|---|
| 业务 | DVD 租赁教学库 | 真实电商平台交易快照 |
| 表关系 | 16 张表，围绕影片/租赁 | 9 张表，订单/商品/支付/评价/客户/卖家/地理 |
| 数据量 | 1.6 万条租赁 | 9.9 万订单、11.3 万订单项、100 万地理行 |
| 数据质量 | 官方清洗过的样本 | 真实脏数据：空值、重复、粒度陷阱 |
| 能问的问题 | “哪部电影租得多” | “哪个州延迟率最高、为什么、差评和延迟有没有关系” |
| 作为 NL2SQL benchmark | 太简单 | **不适合**，没有 gold SQL 和公开题集 |

最后一点很重要：**Olist 不是 benchmark，它是业务场景。**

Text2SQL 的准确率继续用 BIRD 的独立 SQLite 数据评；Olist 用来做端到端的业务分析、权限/脱敏验证和 Agent eval。两件事不能混。

---

## 二、Olist 是什么，适合什么

Olist 是巴西的一个电商 marketplace，公开数据集是 2016-09 到 2018-10 的匿名订单记录。主数据集有 9 张表：

| 表 | 行数 | 粒度 |
|---|---:|---|
| `olist_orders` | 99,441 | 一单一行 |
| `olist_order_items` | 112,650 | 一单商品行 |
| `olist_order_payments` | 103,886 | 一单可多支付行 |
| `olist_order_reviews` | 99,224 | 一单可多评价 |
| `olist_customers` | 99,441 | 订单级客户 |
| `olist_sellers` | 3,095 | 卖家 |
| `olist_products` | 32,951 | 商品 |
| `olist_geolocation` | 1,000,163 | 邮编地理明细 |
| `olist_category_translation` | 71 | 品类葡英翻译 |

它适合的任务非常明确：

- **经营分析**：GMV、订单数、客单价、月度趋势、环比。
- **品类/商品**：品类贡献度、价格带、Top 商品。
- **履约分析**：平均配送时长、延迟率、各州时效。
- **体验分析**：评分分布、差评率、延迟与差评的关系。
- **卖家运营**：卖家分层、卖家 GMV、发货时效。
- **用户分析**：复购率、RFM、Cohort 留存。
- **归因与钻取**：某州为什么慢？是卖家、品类还是距离？
- **多轮分析**：先看总览，再按维度下钻。

它**不适合**：

- 当 NL2SQL benchmark：没有 gold SQL、没有公开题集，准确率无从谈起。
- 算利润/毛利/广告 ROI/库存/退货：主数据集没有成本、花费、库存、退货字段。
- 实时/增量分析：数据冻结在 2018-10。
- 性能压测：10 万订单量级，压不出东西。
- 直接商用：Kaggle 上的许可是 **CC BY-NC-SA 4.0**，非商用 + 署名。

还有一个容易被忽略的限制：**2016 年只有零星订单，2018-09/10 数据不完整**。做趋势图必须裁掉或标注，否则会把“数据没采全”解读成“业务下滑”。

---

## 三、先看清粒度，再写 SQL

Olist 的关系不复杂，但粒度非常容易错：

```text
customers 1 ──< N orders 1 ──< N order_items N ──> 1 products
                              ├──< N order_payments
                              ├──< N order_reviews
                              └──< N sellers（通过 order_items）

customers.customer_zip_code_prefix ──> geolocation（一个 zip 多行，需去重）
products.product_category_name ──> category_translation
```

记住三句话：

1. **订单是一单一行，订单项是一单多行。**
2. **支付是一单多行，评价是一单多行。**
3. **客户表是一单一行，`customer_unique_id` 才是同一个人。**

所有金额类指标统一走 `olist_order_items` 的 `price + freight_value`；不要用 `payment_value` 代替 GMV，也不要和支付表直接 JOIN。

---

## 四、七个必须先处理的数据陷阱

### 1. `customer_id` 是订单级，不是人

`olist_customers` 有 99,441 行，但 `customer_unique_id` 只有 96,096 个。用 `customer_id` 算复购，会把“同一个人下了两单”算成“两个不同的人各下一单”。

```sql
-- 错：这是订单数，不是人数
SELECT COUNT(DISTINCT customer_id) FROM olist_orders;

-- 对：复购/留存/LTV 必须用自然人 ID
SELECT COUNT(DISTINCT c.customer_unique_id)
FROM olist_orders o
JOIN olist_customers c ON o.customer_id = c.customer_id;
```

### 2. 订单项和支付直接 JOIN，金额会成倍放大

一个订单最多有 21 个订单项、29 行支付。两边直接 JOIN 再 SUM，金额会被放大到不可用。

```sql
-- 错：行数相乘，GMV 直接翻倍
SELECT SUM(oi.price), SUM(p.payment_value)
FROM olist_order_items oi
JOIN olist_order_payments p ON oi.order_id = p.order_id;

-- 对：金额指标只走订单项；支付分析先按订单聚合
SELECT SUM(oi.price + oi.freight_value) AS gmv
FROM olist_order_items oi
JOIN olist_orders o ON oi.order_id = o.order_id
WHERE o.order_status NOT IN ('canceled', 'unavailable');
```

### 3. 评价一单可能多条，`review_id` 还有重复

99,224 行评价里，`review_id` 有 814 行重复（789 组）。差评率要按订单取最新一条，不能直接 `AVG(review_score)`。

```sql
WITH latest_review AS (
  SELECT r.*, ROW_NUMBER() OVER (
    PARTITION BY r.order_id
    ORDER BY r.review_creation_date DESC, r.id DESC
  ) AS rn
  FROM olist_order_reviews r
)
SELECT SUM(review_score <= 2) / COUNT(*) * 100 AS bad_review_rate
FROM latest_review
WHERE rn = 1;
```

### 4. 延迟率的分母只能是已妥投订单

`order_delivered_customer_date` 有 2,965 个空值。把未妥投订单放进分母，延迟率会被系统性低估。

```sql
SELECT SUM(order_delivered_customer_date > order_estimated_delivery_date)
       / COUNT(*) * 100 AS late_rate
FROM olist_orders
WHERE order_status = 'delivered'
  AND order_delivered_customer_date IS NOT NULL;
```

### 5. 地理表 100 万行，一个 zip 最多 1,146 行

直接 `JOIN olist_geolocation` 会把客户/订单行数放大几十倍。正确做法是先聚合出一个 zip 一行的视图：

```sql
CREATE OR REPLACE VIEW olist_geolocation_zip AS
SELECT geolocation_zip_code_prefix AS zip_code_prefix,
       ROUND(AVG(geolocation_lat), 6) AS lat,
       ROUND(AVG(geolocation_lng), 6) AS lng,
       COUNT(*) AS point_count
FROM olist_geolocation
GROUP BY geolocation_zip_code_prefix;
```

分析时只 JOIN 这个视图。

### 6. 品类是葡萄牙语，还有 610 个商品没有品类

翻译表只有 71 条，覆盖不了全部品类。翻不到时保留葡语原名或标 `unknown`，不要直接丢掉。

```sql
SELECT COALESCE(t.product_category_name_english,
                p.product_category_name,
                'unknown') AS category,
       SUM(oi.price + oi.freight_value) AS gmv
FROM olist_order_items oi
JOIN olist_orders o ON oi.order_id = o.order_id
LEFT JOIN olist_products p ON oi.product_id = p.product_id
LEFT JOIN olist_category_translation t
       ON p.product_category_name = t.product_category_name
WHERE o.order_status NOT IN ('canceled', 'unavailable')
GROUP BY 1
ORDER BY gmv DESC;
```

### 7. 相对时间不能用 `NOW()`

Olist 是冻结的历史库，所有“最近 N 个月/本月/上月/今年”都要锚定到数据里的最大下单时间：

```sql
WHERE order_purchase_timestamp >= DATE_SUB(
  (SELECT MAX(order_purchase_timestamp) FROM olist_orders),
  INTERVAL 3 MONTH
)
```

用 `NOW()` 查 2026 年，结果永远是 0 行。

---

## 五、落库：为什么把权限列冗余到五张表

表名统一加 `olist_` 前缀，放在原来的 `data_agent` 库里。这样不用换数据源，也不影响现有 `sys_*` 权限表；同时 YAML 字典只暴露 Olist，Sakila 可以整体下线。

核心 DDL 不复杂，关键在设计选择：

- ID 用 `varchar(32)`，邮编用 `char(5)`，金额用 `decimal(10,2)`，时间用 `datetime`。
- **不建外键**：避免 100 万行大表导入时的逐行约束校验和表顺序依赖，一致性交给 ETL 校验。
- 订单、订单项、支付、评价、客户五张表都冗余 `dept_id` 和 `user_id`。
- 地理明细单独一张 100 万行的表，再加一个按 zip 聚合的视图。

为什么权限列要冗余到五张表？因为 SQL 改写器是**按表注入条件**的：

```sql
-- 用户只写了两张表
SELECT o.order_id, SUM(oi.price)
FROM olist_orders o
JOIN olist_order_items oi ON o.order_id = oi.order_id
WHERE o.order_status = 'delivered';

-- 改写后，两张表都被注入大区条件
... WHERE o.order_status = 'delivered'
      AND o.dept_id IN (404)
      AND oi.dept_id IN (404);
```

如果只有 `orders` 有 `dept_id`，用户单独查 `olist_order_payments` 就会漏掉权限过滤。冗余列换来的是“任意一张事实表单独查询都安全”。

代价是 ETL 要多做一步：订单项/支付/评价的 `dept_id`、`user_id` 从订单继承。这个成本远低于“漏权限”的风险。

---

## 六、权限与脱敏：把“大区”做成部门

Olist 没有 `dept_id`，但巴西有 27 个州、5 个大区。这正好可以映射成一套真实的组织维度：

| 大区 | `dept_id` | 州 |
|---|---:|---|
| 北部 | 401 | AC/AP/AM/PA/RO/RR/TO |
| 东北部 | 402 | AL/BA/CE/MA/PB/PE/PI/RN/SE |
| 中西部 | 403 | DF/GO/MT/MS |
| 东南部 | 404 | ES/MG/RJ/SP |
| 南部 | 405 | PR/RS/SC |

在 `sys_dept` 里新建 400（Olist 事业部）和 401~405（五个大区），挂在现有部门树下面。这样 `ALL / DEPT_AND_SUB / DEPT / SELF` 四种数据范围的语义可以直接复用，只需要把 Olist 的五张事实表注册进权限规则。

演示账号：

| 账号 | 数据范围 | 说明 |
|---|---|---|
| `olist_admin` | ALL | 看全国 |
| `olist_mgr` | DEPT_AND_SUB | 400 及 401~405 |
| `olist_se` | DEPT | 只看 404 东南部 |
| `olist_sul` | DEPT | 只看 405 南部 |
| `mgr_test` / `analyst_test` | 重挂后 DEPT_AND_SUB / DEPT | 原 Sakila 账号，迁到 400 / 404 |
| `sh_sales`~`gz_sales` | SELF | 原销售账号，按 20~23 接管订单归属 |

SELF 的 `user_id` 用 `crc32(customer_unique_id) % 4 + 20` 分配，四个原销售账号各分到约 25% 的订单。这不是真实归属，但足以演示“销售只能看自己的单”。

### 一个真实的 JSqlParser 坑

权限改写器用 JSqlParser 5.1。给 `LEFT JOIN` 注入条件时，原来的写法是：

```java
// 错：setOnExpression 会往 onExpressions 列表里追加
j.setOnExpression(new AndExpression(j.getOnExpression(), cond));
```

结果序列化出两个 `ON`：

```sql
LEFT JOIN olist_orders o
  ON c.customer_id = o.customer_id AND o.dept_id IN (404)
  ON c.customer_id = o.customer_id   -- 语法错误
```

改成整体替换列表：

```java
List<Expression> ons = new ArrayList<>(j.getOnExpressions());
if (ons.isEmpty()) {
    ons.add(j.getOnExpression());
}
ons.replaceAll(on -> new AndExpression(on, cond));
j.setOnExpressions(ons);
```

并补了一个回归测试，断言改写后的 SQL 里只有一个 `ON`。这种问题不会在单表查询里暴露，只有真实的 `orders LEFT JOIN reviews` 才会踩到。

### 脱敏：结果集脱敏不是终点

配置里加了四个 Olist 敏感列：

```yaml
data-agent:
  sensitive-filter:
    enabled: true
    mask-fields: >-
      sys_user.password,
      user_profile.id_card,
      user_profile.home_address,
      olist_customers.customer_unique_id,
      olist_customers.customer_zip_code_prefix,
      olist_order_reviews.review_comment_title,
      olist_order_reviews.review_comment_message
```

查询结果里命中的列会替换成 `********`，`describeTables` 也会标注敏感字段。

但要清楚它的边界：**这是结果集脱敏，不是 SQL 级列权限。** `SELECT COUNT(DISTINCT customer_unique_id)` 不会被遮蔽，仍然能推断基数；`WHERE customer_unique_id LIKE 'a%'` 也能做二分探测。演示够用，产品级还需要一层“敏感列禁止出现在 SELECT/WHERE（聚合除外）”的策略。

---

## 七、让 Agent 理解业务：YAML 字典与 21 条口径

把 `data-agent.schema.provider` 设为 `yml`、`data-agent.schema.file` 指向 Olist 字典后，Agent 看 schema 不再查 `information_schema`，而是读这份 YAML。这样做的好处是：表注释、字段口径、外键关系、业务术语都在一起，改数据源只需要换 YAML。

```yaml
tables:
  olist_order_items:
    description: 订单商品明细（一单多行）。金额类指标的唯一正确来源
    columns:
      order_id: {type: varchar(32), comment: 订单ID, nullable: false}
      price:    {type: "decimal(10,2)", comment: 商品金额（不含运费）, nullable: false}
      freight_value: {type: "decimal(10,2)", comment: 运费, nullable: false}
    foreignKeys:
      - {column: order_id, refTable: olist_orders, refColumn: order_id}
```

注意 `decimal(10,2)` 必须加引号：YAML 的 flow mapping 用逗号分隔字段，不引号会被解析成两个键，Jackson 直接报 `Unrecognized field "2)"`。这是一个很小但很致命的格式坑。

业务口径单独放在 `glossary` 里，每条包含术语、定义、可执行 SQL 片段和同义词。比如延迟率：

```yaml
- term: 延迟率
  description: >-
    已妥投订单中，实际签收时间晚于承诺送达时间的比例。
    分母只能取 delivered 且 order_delivered_customer_date 非空的订单。
  sqlFragment: |-
    SELECT SUM(o.order_delivered_customer_date > o.order_estimated_delivery_date)
           * 100.0 / COUNT(*) AS late_rate
    FROM olist_orders o
    WHERE o.order_status = 'delivered'
      AND o.order_delivered_customer_date IS NOT NULL
      AND o.order_purchase_timestamp >= <时间范围>
  synonyms: [超时率, 逾期率, 配送延迟率, late rate]
```

现在字典里有 21 条口径：时间锚点、近 1/3/6 个月/1 年、本月/上月/今年、GMV、订单数、客单价、妥投率、延迟率、平均配送时长、差评率、复购率、运费占比、卖家 GMV、品类 GMV、环比增长率、贡献率。

这还不够。**口径写在文档里，模型仍然可能自由发挥。** 下一步要把 `sqlFragment` 升级成可执行的指标契约：模型输出 `{指标, 维度, 过滤, 时间}`，服务端编译 SQL；自由 SQL 只做兜底。这样同一个问题两次问，才会得到同一个数。

---

## 八、导入与验证：数字对不上就不算完成

导入脚本用 pandas 读 CSV、pymysql 写 MySQL。9 张表里 8 张走批量 `INSERT`，100 万行地理表走 `LOAD DATA LOCAL INFILE`，几秒完成。

```bash
mysql -u root -p data_agent < infra/sql/olist/01_schema.sql
mysql -u root -p data_agent < infra/sql/olist/02_permission_seed.sql
python scripts/olist/load_olist.py --data-dir data/olist
python scripts/olist/check_catalog.py
python scripts/olist/smoke_queries.py
```

导入脚本会校验三件事：

1. 9 张表的行数是否与预期一致。
2. 订单→客户、订单项/支付/评价→订单是否有孤儿记录。
3. 明细表的 `dept_id`/`user_id` 是否与订单一致。

迁完后执行 `03_switch_to_olist.sql`：把原 Sakila 演示账号重挂到 Olist 大区，删除 `actor` / `film` / `rental` 等业务表，只保留 `sys_*`、`data_agent_*`、`olist_*`。执行前先 `mysqldump` 备份。

实际结果：

| 检查项 | 结果 |
|---|---|
| 9 张表行数 | 全部一致 |
| 孤儿记录 | 0 |
| 明细与订单权限列不一致 | 0 |
| YAML 字段与真实表结构 | 14 表 + 1 视图逐字段一致（含大区/州与权限演示表） |
| Java 单元测试 | 31 个全过（含 5 个 Olist 权限回归） |

业务侧的冒烟数字（可当作后续评测的量级锚点）：

- 全量 GMV：**15,735,527.03**（`price + freight_value`，排除 canceled/unavailable）
- 妥投率：**97.02%**（delivered / 全部订单）
- 延迟率：**8.11%**（已妥投且签收时间非空的订单）
- 复购率：**3.00%**（delivered 订单，按 `customer_unique_id` 去重）
- 东南部订单：**68,266 / 99,441 ≈ 68.6%**（全部状态）

这里还踩了一个 Windows 特有的坑：pandas `to_csv` 默认写 `\r\n`，而 `LOAD DATA ... LINES TERMINATED BY '\n'` 会把 `\r` 留在最后一个字段里，导致州缩写变成 `SP\r`。加 `lineterminator="\n"` 解决。数据导入这种活，行数对不代表内容对，必须抽查字段值。

---

## 九、Olist 不做 Text2SQL Benchmark，那评测怎么做

一开始我也想过“用 Olist 评 text2sql 准确率”，后来放弃了：它没有 gold SQL，也没有公开题集。自己编 60 道题去和公开榜单比，没有意义。

正确的分工是：

- **BIRD**：评 SQL 生成能力，独立 SQLite 数据，继续跑（[BIRD](https://bird-bench.github.io/)）。
- **Olist**：评端到端业务分析能力，包括口径、权限、脱敏、报告质量。

Olist 的 eval 设计：

| 层 | 内容 |
|---|---|
| L1 结果正确 | 60 道题，每题预执行 gold SQL，比对结果集（容差/有序） |
| L2 答案质量 | LLM Judge，正确性、完整性、解读质量，通过线 ≥ 4/5 |
| L3 权限/脱敏 | 同题双角色（admin vs olist_se）、越权断言、脱敏列断言 |
| L4 稳定性 | 每题 3 遍，看 pass@1、pass^3、数值方差 |
| L5 成本 | P50/P95、工具调用数、token |

60 题的分布：单表/分布 10、多表 JOIN 15、口径/比率 12、时间/趋势 8、归因/多轮 8、权限 4、脱敏 3。

前后对比的协议必须固定：

1. 冻结题集、DB 快照、模型参数、judge prompt。
2. 旧架构跑 3 遍，打 tag。
3. 重构。
4. 新架构跑 3 遍。
5. 配对比较（McNemar + bootstrap），再做一次盲 A/B 判分。
6. 报告里同时看总分、分类别、失败类型迁移和成本。

一个必须提前防的坑：**评测题不能进入 golden SQL 检索库**。否则“优化后”只是把答案喂给了模型，提升是假的。

---

## 十、复盘：五条经验

1. **真实数据 ≠ benchmark。** 真实数据解决“像不像业务”，benchmark 解决“准不准”。两件事要分开设计。
2. **粒度就是正确性。** 大部分错答不是 SQL 语法错，而是选错了表、放错了分母、把一对多 JOIN 成了笛卡尔积。
3. **权限要跟着数据粒度设计。** 权限列必须冗余到每一张可能被单独查询的事实表；只在一张主表上加 `dept_id`，一定漏。
4. **脏数据是评测资产。** 重复评价、空签收时间、一个 zip 多行地理点——这些不是要清理掉的噪音，而是能区分“真会分析”和“会写 SQL”的题眼。
5. **口径要可执行，不是文档。** glossary 是给模型看的，指标契约才是给系统执行的。下一步要把“参考口径”变成“必须走口径”。

如果再让我做一次，我会把顺序改成：**先冻结 eval 契约，再换数据、做权限、重构**。没有基线，重构完只剩一个绝对分数，无法归因是语义层、检索还是自检带来的提升。

---

## 附录

**仓库文件**

- `infra/sql/olist/01_schema.sql`：9 张业务表 + 大区/州维度 + 权限列 + 地理视图
- `infra/sql/olist/02_permission_seed.sql`：大区、州映射、部门、Olist 专用账号
- `infra/sql/olist/03_switch_to_olist.sql`：重挂原账号 + 删除 Sakila 业务表
- `scripts/olist/load_olist.py`：CSV 导入 + 权限列派生 + 校验
- `scripts/olist/check_catalog.py`：YAML 与真实表结构比对
- `scripts/olist/smoke_queries.py`：业务口径冒烟查询
- `app/src/main/resources/schema/data_agent-olist.yml`：schema + 21 条口径
- `skills/data-analysis/SKILL.md`：Agent 的 Olist 分析流程

**数据集**

- Kaggle: [Brazilian E-Commerce Public Dataset by Olist](https://www.kaggle.com/datasets/olistbr/brazilian-ecommerce)
- License: CC BY-NC-SA 4.0（非商用 + 署名）

**技术栈**

Java 21 / Spring Boot 3.5 / AgentScope Java / MySQL 8 / MyBatis-Plus / JSqlParser 5.1 / pandas + pymysql。

---

数据换完只是开始。真正让一个 Data Agent 从“能跑”变成“可信”的，是口径、权限、评测这三件不性感的事。Olist 只是把这些事逼到了台面上。
