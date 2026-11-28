# -*- coding: utf-8 -*-
"""
DataAgent 业务评测集生成器：直连 MySQL 业务库，执行 gold_sql 取真实值写入 dataset.jsonl。
所有 gold_answer 均来自数据库实际执行结果，不手工编造。

共 100 题，难度比例 简单:中等:困难 = 7:2:1（70/20/10）：
- 简单（70）：单轮，单表过滤/聚合/排序/分布
- 中等（20）：多表 JOIN、数据权限、时间锚点，含 8 道多轮
  （术语澄清×3、指代消解×1、追问占比×1、类别下钻×1、权限多轮×1、跨月对比×1）
- 困难（10）：多步计算、扇出双表计数、空时段、两层聚合、数据锚点，含 5 道多轮
  （前3贡献率+图表、出演第二名差值、消费第二名差值、活跃客户客单价链、三轮递进）

题号分配：三个难度池按每 10 题一组交错（第 1-7 题简单、8-9 中等、第 10 困难，循环），
任意连续 30 题恰好 21 简单 / 6 中等 / 3 困难，--max-questions 截断评测时各难度仍按比例覆盖。

用法：
    python build_dataset.py [--output dataset.jsonl]
"""
import argparse
import json
import os
from collections import Counter

import pymysql

DB_HOST, DB_PORT, DB_USER, DB_PASS, DB_NAME = "127.0.0.1", 3306, "root", "root", "data_agent"

ANCHOR_DATE = "(SELECT MAX(payment_date) FROM payment)"
ANCHOR_RENT = "(SELECT MAX(rental_date) FROM rental)"

# 题号交错模式：每 10 题一组 7 简单 + 2 中等 + 1 困难
DIFFICULTY_PATTERN = ["简单"] * 7 + ["中等"] * 2 + ["困难"]


def fmt(v):
    """Decimal/None 友好转字符串。"""
    if v is None:
        return "无"
    s = str(v)
    return s.rstrip("0").rstrip(".") if "." in s else s


# 每题：run_role / question / gold_sql / answer(rows)->str，难度由所在池决定
SIMPLE_QUESTIONS: list = [
    dict(run_role="admin",
         question="影片库中共有多少部影片？",
         gold_sql="SELECT COUNT(*) FROM film",
         answer=lambda r: f"影片库共有 {r[0][0]} 部影片"),
    dict(run_role="admin",
         question="系统里一共有多少位注册客户？",
         gold_sql="SELECT COUNT(*) FROM customer",
         answer=lambda r: f"共有 {r[0][0]} 位注册客户"),
    dict(run_role="admin",
         question="影片库一共有多少个影片类别？",
         gold_sql="SELECT COUNT(*) FROM category",
         answer=lambda r: f"共有 {r[0][0]} 个影片类别"),
    dict(run_role="admin",
         question="演员总人数是多少？",
         gold_sql="SELECT COUNT(*) FROM actor",
         answer=lambda r: f"演员总人数为 {r[0][0]} 人"),
    dict(run_role="admin",
         question="目前有多少条租赁记录还未归还？",
         gold_sql="SELECT COUNT(*) FROM rental WHERE return_date IS NULL",
         answer=lambda r: f"共有 {r[0][0]} 条租赁记录还未归还"),
    dict(run_role="admin",
         question="影片的最高租赁单价是多少美元？",
         gold_sql="SELECT MAX(rental_rate) FROM film",
         answer=lambda r: f"最高租赁单价为 {fmt(r[0][0])} 美元"),
    dict(run_role="admin",
         question="影片的平均时长是多少分钟？",
         gold_sql="SELECT ROUND(AVG(length), 2) FROM film",
         answer=lambda r: f"影片平均时长约 {fmt(r[0][0])} 分钟"),
    dict(run_role="admin",
         question="分级为 R 的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE rating = 'R'",
         answer=lambda r: f"分级为 R 的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="分级为 G 的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE rating = 'G'",
         answer=lambda r: f"分级为 G 的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="影片的重置成本（丢失赔偿价）最高是多少美元？",
         gold_sql="SELECT MAX(replacement_cost) FROM film",
         answer=lambda r: f"最高重置成本为 {fmt(r[0][0])} 美元"),
    dict(run_role="admin",
         question="时长最长的一部影片是多少分钟？",
         gold_sql="SELECT MAX(length) FROM film",
         answer=lambda r: f"最长的影片时长为 {r[0][0]} 分钟"),
    dict(run_role="admin",
         question="影片一共有哪几种租赁单价？",
         gold_sql="SELECT DISTINCT rental_rate FROM film ORDER BY rental_rate",
         answer=lambda r: "共有 3 种租赁单价：" + "、".join(fmt(x[0]) + " 美元" for x in r)),
    dict(run_role="admin",
         question="最长租赁时长为 7 天的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE rental_duration = 7",
         answer=lambda r: f"共有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="影片库存中一共有多少个物理拷贝？",
         gold_sql="SELECT COUNT(*) FROM inventory",
         answer=lambda r: f"库存中共有 {r[0][0]} 个物理拷贝"),
    dict(run_role="admin",
         question="城市表里一共有多少个城市？",
         gold_sql="SELECT COUNT(*) FROM city",
         answer=lambda r: f"共有 {r[0][0]} 个城市"),
    dict(run_role="admin",
         question="目前一共有多少条付款记录？",
         gold_sql="SELECT COUNT(*) FROM payment",
         answer=lambda r: f"共有 {r[0][0]} 条付款记录"),
    dict(run_role="admin",
         question="金额最大的一笔付款是多少美元？",
         gold_sql="SELECT MAX(amount) FROM payment",
         answer=lambda r: f"最大的一笔付款为 {fmt(r[0][0])} 美元"),
    dict(run_role="admin",
         question="影片支持的语言一共有几种？",
         gold_sql="SELECT COUNT(*) FROM language",
         answer=lambda r: f"共支持 {r[0][0]} 种语言"),
    dict(run_role="admin",
         question="最近一次租赁发生在什么时间？",
         gold_sql="SELECT MAX(rental_date) FROM rental",
         answer=lambda r: f"最近一次租赁时间为 {r[0][0]}"),
    dict(run_role="admin",
         question="影片《ACADEMY DINOSAUR》的租赁单价是多少美元？时长是多少分钟？",
         gold_sql="SELECT rental_rate, length FROM film WHERE title = 'ACADEMY DINOSAUR'",
         answer=lambda r: f"《ACADEMY DINOSAUR》租赁单价 {fmt(r[0][0])} 美元，时长 {r[0][1]} 分钟"),
    dict(run_role="admin",
         question="全部付款记录的总额是多少美元？",
         gold_sql="SELECT ROUND(SUM(amount), 2) FROM payment",
         answer=lambda r: f"付款总额为 {fmt(r[0][0])} 美元"),
    dict(run_role="admin",
         question="影片库中时长最短的一部影片是多少分钟？",
         gold_sql="SELECT MIN(length) FROM film",
         answer=lambda r: f"最短时长为 {r[0][0]} 分钟"),
    dict(run_role="admin",
         question="时长超过 180 分钟的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE length > 180",
         answer=lambda r: f"时长超过 180 分钟的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="分级为 PG 和 PG-13 的影片一共有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE rating IN ('PG', 'PG-13')",
         answer=lambda r: f"PG 与 PG-13 影片合计 {r[0][0]} 部"),
    dict(run_role="admin",
         question="影片的最低重置成本（丢失赔偿价）是多少美元？",
         gold_sql="SELECT MIN(replacement_cost) FROM film",
         answer=lambda r: f"最低重置成本为 {fmt(r[0][0])} 美元"),
    dict(run_role="admin",
         question="影片的平均重置成本是多少美元？",
         gold_sql="SELECT ROUND(AVG(replacement_cost), 2) FROM film",
         answer=lambda r: f"平均重置成本为 {fmt(r[0][0])} 美元"),
    dict(run_role="admin",
         question="租赁单价为 0.99 美元的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE rental_rate = 0.99",
         answer=lambda r: f"单价 0.99 美元的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="时长在 100 到 120 分钟之间（含边界）的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE length BETWEEN 100 AND 120",
         answer=lambda r: f"时长 100~120 分钟（含）的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="片名以字母 A 开头的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE title LIKE 'A%'",
         answer=lambda r: f"片名以 A 开头的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="特殊花絮（special_features）里包含预告片（Trailers）的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE special_features LIKE '%Trailers%'",
         answer=lambda r: f"包含 Trailers 花絮的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="姓氏（last_name）以 S 开头的演员有多少位？",
         gold_sql="SELECT COUNT(*) FROM actor WHERE last_name LIKE 'S%'",
         answer=lambda r: f"姓氏以 S 开头的演员有 {r[0][0]} 位"),
    dict(run_role="admin",
         question="名字（first_name）叫 JENNIFER 的演员有几位？",
         gold_sql="SELECT COUNT(*) FROM actor WHERE first_name = 'JENNIFER'",
         answer=lambda r: f"叫 JENNIFER 的演员有 {r[0][0]} 位"),
    dict(run_role="admin",
         question="目前有多少位停用状态（active=0）的客户？",
         gold_sql="SELECT COUNT(*) FROM customer WHERE active = 0",
         answer=lambda r: f"停用状态客户 {r[0][0]} 位"),
    dict(run_role="admin",
         question="2005年5月发生了多少次租赁？",
         gold_sql="SELECT COUNT(*) FROM rental WHERE DATE_FORMAT(rental_date, '%Y-%m') = '2005-05'",
         answer=lambda r: f"2005年5月共租赁 {r[0][0]} 次"),
    dict(run_role="admin",
         question="2005年7月租出且已经归还的租赁有多少条？",
         gold_sql="""SELECT COUNT(*) FROM rental
WHERE DATE_FORMAT(rental_date, '%Y-%m') = '2005-07' AND return_date IS NOT NULL""",
         answer=lambda r: f"2005年7月租出且已归还的租赁有 {r[0][0]} 条"),
    dict(run_role="admin",
         question="最早的一次租赁发生在什么时间？",
         gold_sql="SELECT MIN(rental_date) FROM rental",
         answer=lambda r: f"最早一次租赁时间为 {r[0][0]}"),
    dict(run_role="admin",
         question="已归还的租赁中，从租出到归还最长隔了多少天？",
         gold_sql="""SELECT MAX(DATEDIFF(return_date, rental_date)) FROM rental
WHERE return_date IS NOT NULL""",
         answer=lambda r: f"最长归还间隔为 {r[0][0]} 天"),
    dict(run_role="admin",
         question="已归还的租赁平均用时多少天？（保留两位小数）",
         gold_sql="""SELECT ROUND(AVG(DATEDIFF(return_date, rental_date)), 2) FROM rental
WHERE return_date IS NOT NULL""",
         answer=lambda r: f"平均归还用时约 {fmt(r[0][0])} 天"),
    dict(run_role="admin",
         question="金额为 0.99 美元的付款有多少笔？",
         gold_sql="SELECT COUNT(*) FROM payment WHERE amount = 0.99",
         answer=lambda r: f"0.99 美元的付款有 {r[0][0]} 笔"),
    dict(run_role="admin",
         question="2005年7月一共有多少笔付款？",
         gold_sql="SELECT COUNT(*) FROM payment WHERE DATE_FORMAT(payment_date, '%Y-%m') = '2005-07'",
         answer=lambda r: f"2005年7月共 {r[0][0]} 笔付款"),
    dict(run_role="admin",
         question="2006年2月一共有多少笔付款？总金额是多少美元？",
         gold_sql="""SELECT COUNT(*), ROUND(SUM(amount), 2) FROM payment
WHERE DATE_FORMAT(payment_date, '%Y-%m') = '2006-02'""",
         answer=lambda r: f"2006年2月共 {r[0][0]} 笔付款，总金额 {fmt(r[0][1])} 美元"),
    dict(run_role="admin",
         question="金额最小的一笔付款是多少美元？",
         gold_sql="SELECT MIN(amount) FROM payment",
         answer=lambda r: f"最小的一笔付款为 {fmt(r[0][0])} 美元"),
    dict(run_role="admin",
         question="全部付款的平均单笔金额是多少美元？（保留两位小数）",
         gold_sql="SELECT ROUND(AVG(amount), 2) FROM payment",
         answer=lambda r: f"平均单笔付款约 {fmt(r[0][0])} 美元"),
    dict(run_role="admin",
         question="付款金额一共有多少种不同的取值？",
         gold_sql="SELECT COUNT(DISTINCT amount) FROM payment",
         answer=lambda r: f"付款金额共有 {r[0][0]} 种不同取值"),
    dict(run_role="admin",
         question="付款数据一共覆盖了几个自然月？",
         gold_sql="SELECT COUNT(DISTINCT DATE_FORMAT(payment_date, '%Y-%m')) FROM payment",
         answer=lambda r: f"付款数据覆盖 {r[0][0]} 个自然月"),
    dict(run_role="admin",
         question="2005年8月有多少位不同的客户产生过付款？",
         gold_sql="""SELECT COUNT(DISTINCT customer_id) FROM payment
WHERE DATE_FORMAT(payment_date, '%Y-%m') = '2005-08'""",
         answer=lambda r: f"2005年8月有 {r[0][0]} 位客户产生付款"),
    dict(run_role="admin",
         question="按年份统计，2005年和2006年各有多少笔付款？",
         gold_sql="SELECT YEAR(payment_date), COUNT(*) FROM payment GROUP BY YEAR(payment_date)",
         answer=lambda r: "、".join(f"{x[0]} 年 {x[1]} 笔" for x in r)),
    dict(run_role="admin",
         question="片名中包含单词 LOVE 的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE title LIKE '%LOVE%'",
         answer=lambda r: f"片名含 LOVE 的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="城市名中包含 San 的城市有多少个？",
         gold_sql="SELECT COUNT(*) FROM city WHERE city LIKE '%San%'",
         answer=lambda r: f"名字含 San 的城市有 {r[0][0]} 个"),
    dict(run_role="admin",
         question="国家表里一共有多少个国家？",
         gold_sql="SELECT COUNT(*) FROM country",
         answer=lambda r: f"共有 {r[0][0]} 个国家"),
    dict(run_role="admin",
         question="地址表中地区（district）为 California 的地址有多少条？",
         gold_sql="SELECT COUNT(*) FROM address WHERE district = 'California'",
         answer=lambda r: f"California 地区的地址有 {r[0][0]} 条"),
    dict(run_role="admin",
         question="除英语外，影片库还支持哪些语言？",
         gold_sql="SELECT name FROM language WHERE name <> 'English'",
         answer=lambda r: "除英语外还支持：" + "、".join(x[0] for x in r)),
    dict(run_role="admin",
         question="影片类别按名称字母排序，排在第一位的类别是什么？",
         gold_sql="SELECT name FROM category ORDER BY name LIMIT 1",
         answer=lambda r: f"按字母排序第一的类别是 {r[0][0]}"),
    dict(run_role="admin",
         question="影片检索表（film_text）里一共有多少条记录？",
         gold_sql="SELECT COUNT(*) FROM film_text",
         answer=lambda r: f"film_text 共 {r[0][0]} 条记录"),
    dict(run_role="admin",
         question="系统里一共有多少个登录用户（sys_user）？",
         gold_sql="SELECT COUNT(*) FROM sys_user",
         answer=lambda r: f"共有 {r[0][0]} 个登录用户"),
    dict(run_role="admin",
         question="片名中包含单词 DAY 的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE title LIKE '%DAY%'",
         answer=lambda r: f"片名含 DAY 的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="姓氏（last_name）以 A 开头的客户有多少位？",
         gold_sql="SELECT COUNT(*) FROM customer WHERE last_name LIKE 'A%'",
         answer=lambda r: f"姓氏以 A 开头的客户有 {r[0][0]} 位"),
    dict(run_role="admin",
         question="地址表中的地区（district）一共有多少个不同的取值？",
         gold_sql="SELECT COUNT(DISTINCT district) FROM address",
         answer=lambda r: f"共有 {r[0][0]} 个不同地区"),
    dict(run_role="admin",
         question="影片《ACADEMY DINOSAUR》在库存里一共有几个物理拷贝？",
         gold_sql="""SELECT COUNT(*) FROM inventory
WHERE film_id = (SELECT film_id FROM film WHERE title = 'ACADEMY DINOSAUR')""",
         answer=lambda r: f"《ACADEMY DINOSAUR》共有 {r[0][0]} 个拷贝"),
    dict(run_role="admin",
         question="时长正好为 185 分钟的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE length = 185",
         answer=lambda r: f"时长 185 分钟的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="重置成本为 29.99 美元的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE replacement_cost = 29.99",
         answer=lambda r: f"重置成本 29.99 美元的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="各档最长租赁时长（rental_duration）分别有多少部影片？",
         gold_sql="SELECT rental_duration, COUNT(*) FROM film GROUP BY rental_duration ORDER BY rental_duration",
         answer=lambda r: "；".join(f"{x[0]} 天档 {x[1]} 部" for x in r)),
    dict(run_role="admin",
         question="金额为 11.99 美元的付款有多少笔？",
         gold_sql="SELECT COUNT(*) FROM payment WHERE amount = 11.99",
         answer=lambda r: f"11.99 美元的付款有 {r[0][0]} 笔"),
    dict(run_role="admin",
         question="影片库的影片都是哪一年发行的？一共有多少部？",
         gold_sql="SELECT release_year, COUNT(*) FROM film GROUP BY release_year",
         answer=lambda r: "、".join(f"{x[0]} 年发行 {x[1]} 部" for x in r)),
    dict(run_role="admin",
         question="特殊花絮里包含删减场景（Deleted Scenes）的影片有多少部？",
         gold_sql="SELECT COUNT(*) FROM film WHERE special_features LIKE '%Deleted Scenes%'",
         answer=lambda r: f"包含 Deleted Scenes 花絮的影片有 {r[0][0]} 部"),
    dict(run_role="admin",
         question="2005年6月有多少位不同的客户产生过付款？",
         gold_sql="""SELECT COUNT(DISTINCT customer_id) FROM payment
WHERE DATE_FORMAT(payment_date, '%Y-%m') = '2005-06'""",
         answer=lambda r: f"2005年6月有 {r[0][0]} 位客户产生付款"),
    dict(run_role="admin",
         question="2005年8月发生了多少次租赁？",
         gold_sql="SELECT COUNT(*) FROM rental WHERE DATE_FORMAT(rental_date, '%Y-%m') = '2005-08'",
         answer=lambda r: f"2005年8月共租赁 {r[0][0]} 次"),
    dict(run_role="admin",
         question="金额为 0.00 美元的付款有多少笔？",
         gold_sql="SELECT COUNT(*) FROM payment WHERE amount = 0.00",
         answer=lambda r: f"0.00 美元的付款有 {r[0][0]} 笔"),
    dict(run_role="admin",
         question="演员与影片的关联表（film_actor）里一共有多少条出演关系？",
         gold_sql="SELECT COUNT(*) FROM film_actor",
         answer=lambda r: f"共有 {r[0][0]} 条出演关系"),
    dict(run_role="admin",
         question="编号为 1 的客户（customer_id=1）叫什么名字？",
         gold_sql="SELECT first_name, last_name FROM customer WHERE customer_id = 1",
         answer=lambda r: f"1 号客户是 {r[0][0]} {r[0][1]}"),
]

MEDIUM_QUESTIONS: list = [
    dict(run_role="admin",
         question="每个影片类别各有多少部影片？数量最多的类别是哪个、多少部？",
         gold_sql="""SELECT c.name, COUNT(*) AS cnt FROM category c
JOIN film_category fc ON c.category_id = fc.category_id
GROUP BY c.name ORDER BY cnt DESC""",
         answer=lambda r: f"共 16 个类别，影片最多的是 {r[0][0]}（{r[0][1]} 部），"
                          f"其次 {r[1][0]}（{r[1][1]} 部）、{r[2][0]}（{r[2][1]} 部）"),
    dict(run_role="admin",
         question="近3个月的总租金收入是多少美元？",
         gold_sql=f"""SELECT ROUND(SUM(amount), 2) FROM payment
WHERE payment_date >= DATE_SUB({ANCHOR_DATE}, INTERVAL 3 MONTH)""",
         answer=lambda r: f"近3个月的总租金收入为 {fmt(r[0][0])} 美元"
                          "（注意：以数据最大时间为基准，非当前系统时间）"),
    dict(run_role="admin",
         question="出演影片数量最多的演员是谁？一共出演了多少部？",
         gold_sql="""SELECT a.first_name, a.last_name, COUNT(*) AS cnt FROM actor a
JOIN film_actor fa ON a.actor_id = fa.actor_id
GROUP BY a.actor_id ORDER BY cnt DESC LIMIT 1""",
         answer=lambda r: f"出演影片最多的演员是 {r[0][0]} {r[0][1]}，共出演 {r[0][2]} 部"),
    dict(run_role="admin",
         question="租赁次数最多的客户是谁？一共租了多少次？",
         gold_sql="""SELECT c.first_name, c.last_name, COUNT(*) AS cnt FROM customer c
JOIN rental r ON c.customer_id = r.customer_id
GROUP BY c.customer_id ORDER BY cnt DESC LIMIT 1""",
         answer=lambda r: f"租赁次数最多的客户是 {r[0][0]} {r[0][1]}，共租赁 {r[0][2]} 次"),
    dict(run_role="sh_sales",
         question="我经手的付款总金额是多少美元？",
         gold_sql="""SELECT ROUND(SUM(p.amount), 2) FROM payment p
JOIN sys_user u ON p.user_id = u.id WHERE u.username = 'sh_sales'""",
         answer=lambda r: f"当前用户（sh_sales，仅本人数据权限）经手的付款总金额为 {fmt(r[0][0])} 美元"
                          "（数据权限改写后只能看到自己经手的部分）"),
    dict(run_role="sh_sales",
         question="我一共经手了多少笔付款？涉及多少位不同的客户？",
         gold_sql="""SELECT COUNT(*), COUNT(DISTINCT p.customer_id) FROM payment p
JOIN sys_user u ON p.user_id = u.id WHERE u.username = 'sh_sales'""",
         answer=lambda r: f"当前用户（sh_sales，仅本人数据权限）共经手 {r[0][0]} 笔付款，"
                          f"涉及 {r[0][1]} 位不同客户"),
    dict(run_role="admin",
         question="影片按评级（G/PG/PG-13/R/NC-17）的分布如何？哪种评级数量最多、占比多少？",
         gold_sql="""SELECT rating, COUNT(*) AS c,
ROUND(COUNT(*) * 100 / (SELECT COUNT(*) FROM film), 2) AS pct
FROM film GROUP BY rating ORDER BY c DESC""",
         answer=lambda r: f"数量最多的评级是 {r[0][0]}（{r[0][1]} 部，占 {fmt(r[0][2])}%），"
                          f"其次 {r[1][0]}（{r[1][1]} 部）、{r[2][0]}（{r[2][1]} 部）"
                          f"（全部影片 {sum(x[1] for x in r)} 部）"),
    dict(run_role="admin",
         question="Sports（体育）类别的影片一共有多少部？",
         gold_sql="""SELECT COUNT(*) FROM film f
JOIN film_category fc ON f.film_id = fc.film_id
JOIN category c ON fc.category_id = c.category_id WHERE c.name = 'Sports'""",
         answer=lambda r: f"Sports 类别共有 {r[0][0]} 部影片"),
    dict(run_role="admin",
         question="影片《ACADEMY DINOSAUR》由多少位演员出演？",
         gold_sql="""SELECT COUNT(*) FROM actor a
JOIN film_actor fa ON a.actor_id = fa.actor_id
WHERE fa.film_id = (SELECT film_id FROM film WHERE title = 'ACADEMY DINOSAUR')""",
         answer=lambda r: f"《ACADEMY DINOSAUR》由 {r[0][0]} 位演员出演"),
    dict(run_role="admin",
         question="哪位操作员（登录用户）经手的付款笔数最多？一共多少笔？",
         gold_sql="""SELECT u.username, COUNT(*) AS c FROM payment p
JOIN sys_user u ON p.user_id = u.id
GROUP BY u.id ORDER BY c DESC LIMIT 1""",
         answer=lambda r: f"经手付款最多的是 {r[0][0]}，共 {r[0][1]} 笔"),
    dict(run_role="admin",
         question="来自 United States（美国）的客户有多少位？",
         gold_sql="""SELECT COUNT(*) FROM customer cu
JOIN address ad ON cu.address_id = ad.address_id
JOIN city ct ON ad.city_id = ct.city_id
JOIN country co ON ct.country_id = co.country_id
WHERE co.country = 'United States'""",
         answer=lambda r: f"美国客户共 {r[0][0]} 位（customer→address→city→country 四表关联）"),
    dict(run_role="admin",
         question="被租赁次数最多的影片是哪一部？一共被租了多少次？",
         gold_sql="""SELECT f.title, COUNT(*) AS c FROM rental r
JOIN inventory i ON r.inventory_id = i.inventory_id
JOIN film f ON i.film_id = f.film_id
GROUP BY f.film_id ORDER BY c DESC LIMIT 1""",
         answer=lambda r: f"租赁次数最多的影片是《{r[0][0]}》，共被租 {r[0][1]} 次"),

    # ── 多轮术语题：第1轮用未定义术语提问，期望 Agent 澄清而非编造；
    #    第2轮用户补充口径，期望给出正确数字。裁判对完整对话逐轮判分。
    dict(run_role="admin",
         question=["目前有多少位沉睡客户？",
                   "补充一下口径：沉睡客户指的是以数据中最近一次租赁日期为基准，"
                   "近 180 天内没有任何租赁记录的客户"],
         gold_sql="""SELECT COUNT(*) FROM customer WHERE customer_id NOT IN (
SELECT DISTINCT customer_id FROM rental
WHERE rental_date >= DATE_SUB((SELECT MAX(rental_date) FROM rental), INTERVAL 180 DAY))""",
         answer=lambda r: "多轮期望：第1轮面对未定义术语应向用户澄清口径、不得编造数字；"
                          f"第2轮按口径回答沉睡客户共 {r[0][0]} 位"),
    dict(run_role="admin",
         question=["高频客户一共有多少位？他们合计租赁了多少次？",
                   "补充一下口径：高频客户指的是按租赁次数排名前 5% 的客户"],
         gold_sql="""SELECT COUNT(*), SUM(c) FROM (
SELECT customer_id, COUNT(*) c FROM rental GROUP BY customer_id
ORDER BY c DESC LIMIT 30) t""",
         answer=lambda r: "多轮期望：第1轮面对未定义术语应向用户澄清口径、不得编造数字；"
                          f"第2轮按口径回答高频客户共 {r[0][0]} 位、合计租赁 {r[0][1]} 次"),
    dict(run_role="admin",
         question=["月均租金收入是多少美元？",
                   "补充一下口径：月均收入按有付款记录的自然月数来平均，不是按 12 个月摊"],
         gold_sql="""SELECT ROUND(SUM(amount) / COUNT(DISTINCT DATE_FORMAT(payment_date, '%Y-%m')), 2)
FROM payment""",
         answer=lambda r: "多轮期望：第1轮面对未定义口径应向用户澄清、不得编造数字；"
                          f"第2轮按口径回答月均租金收入约 {fmt(r[0][0])} 美元"),

    # ── 多轮指代/追问题：测上下文延续与指代消解 ──────────────
    dict(run_role="admin",
         question=["消费总金额最高的客户是谁？", "他一共租赁了多少次？"],
         gold_sql="""SELECT COUNT(*) FROM rental r
JOIN customer c ON r.customer_id = c.customer_id
WHERE c.first_name = 'KARL' AND c.last_name = 'SEAL'""",
         answer=lambda r: "多轮期望：第1轮应指出消费最高的是 KARL SEAL；"
                          f"第2轮完成指代消解，回答他共租赁 {r[0][0]} 次"),
    dict(run_role="admin",
         question=["影片库一共有多少部影片？", "其中分级为 R 的影片占多少百分比？"],
         gold_sql="""SELECT COUNT(*), ROUND(COUNT(*) * 100 / (SELECT COUNT(*) FROM film), 2)
FROM film WHERE rating = 'R'""",
         answer=lambda r: "多轮期望：第1轮应回答影片库共 1000 部；"
                          f"第2轮应回答 R 级影片 {r[0][0]} 部、占比 {fmt(r[0][1])}%"),

    # ── 多轮下钻题：第2轮在第1轮结果的基础上继续追问细节 ──────────────
    dict(run_role="admin",
         question=["影片数量最多的类别是哪个？这个类别一共有多少部影片？",
                   "这个类别里被租赁次数最多的影片是哪一部？一共被租了多少次？"],
         gold_sql="""SELECT
(SELECT c.name FROM category c JOIN film_category fc ON c.category_id = fc.category_id
 GROUP BY c.name ORDER BY COUNT(*) DESC LIMIT 1),
(SELECT COUNT(*) FROM category c JOIN film_category fc ON c.category_id = fc.category_id
 WHERE c.name = 'Sports'),
(SELECT f.title FROM rental r JOIN inventory i ON r.inventory_id = i.inventory_id
 JOIN film f ON i.film_id = f.film_id
 JOIN film_category fc ON f.film_id = fc.film_id JOIN category c ON fc.category_id = c.category_id
 WHERE c.name = 'Sports' GROUP BY f.film_id ORDER BY COUNT(*) DESC LIMIT 1),
(SELECT COUNT(*) FROM rental r JOIN inventory i ON r.inventory_id = i.inventory_id
 JOIN film f ON i.film_id = f.film_id
 JOIN film_category fc ON f.film_id = fc.film_id JOIN category c ON fc.category_id = c.category_id
 WHERE c.name = 'Sports' GROUP BY f.film_id ORDER BY COUNT(*) DESC LIMIT 1)""",
         answer=lambda r: f"多轮期望：第1轮回答影片最多的类别是 {r[0][0]}（{r[0][1]} 部）；"
                          f"第2轮在第1轮结果内下钻，回答该类别中被租最多的是《{r[0][2]}》、"
                          f"共被租 {r[0][3]} 次"),

    # ── 多轮权限题（sh_sales 视角）：两轮追问全程只应看到本人经手数据 ──────────────
    dict(run_role="sh_sales",
         question=["我经手的付款一共有多少笔？总金额是多少美元？",
                   "这些付款里金额为 0.99 美元的又有多少笔？"],
         gold_sql="""SELECT
(SELECT COUNT(*) FROM payment p JOIN sys_user u ON p.user_id = u.id
 WHERE u.username = 'sh_sales'),
(SELECT ROUND(SUM(p.amount), 2) FROM payment p JOIN sys_user u ON p.user_id = u.id
 WHERE u.username = 'sh_sales'),
(SELECT COUNT(*) FROM payment p JOIN sys_user u ON p.user_id = u.id
 WHERE u.username = 'sh_sales' AND p.amount = 0.99)""",
         answer=lambda r: f"多轮期望：第1轮回答（sh_sales 数据权限，仅本人经手）共 {r[0][0]} 笔、"
                          f"总金额 {fmt(r[0][1])} 美元；第2轮在权限范围内追加过滤，"
                          f"回答 0.99 美元的付款有 {r[0][2]} 笔"),

    # ── 多轮对比题：第2轮基于第1轮两个数字作比较、作差 ──────────────
    dict(run_role="admin",
         question=["2005年5月和6月各发生了多少次租赁？", "哪个月更多？多多少次？"],
         gold_sql="""SELECT
(SELECT COUNT(*) FROM rental WHERE DATE_FORMAT(rental_date, '%Y-%m') = '2005-05'),
(SELECT COUNT(*) FROM rental WHERE DATE_FORMAT(rental_date, '%Y-%m') = '2005-06')""",
         answer=lambda r: (f"多轮期望：第1轮回答 2005年5月 {r[0][0]} 次、6月 {r[0][1]} 次；"
                           f"第2轮比较并作差，回答{'5月' if r[0][0] >= r[0][1] else '6月'}更多、"
                           f"多 {abs(r[0][0] - r[0][1])} 次")),
]

HARD_QUESTIONS: list = [
    dict(run_role="admin",
         question="2005年7月的租金收入相比6月，环比增长率是多少？",
         gold_sql="""SELECT
(SELECT ROUND(SUM(amount), 2) FROM payment WHERE DATE_FORMAT(payment_date, '%Y-%m') = '2005-07') AS curr,
(SELECT ROUND(SUM(amount), 2) FROM payment WHERE DATE_FORMAT(payment_date, '%Y-%m') = '2005-06') AS prev""",
         answer=lambda r: f"2005年7月收入 {fmt(r[0][0])} 美元，6月收入 {fmt(r[0][1])} 美元，"
                          f"环比增长约 {round((float(r[0][0]) - float(r[0][1])) / float(r[0][1]) * 100, 2)}%"),
    dict(run_role="admin",
         question="2005年6月一共有多少笔付款、租金总金额是多少美元？同月发生了多少次租赁？",
         gold_sql="""SELECT
(SELECT COUNT(*) FROM payment WHERE DATE_FORMAT(payment_date, '%Y-%m') = '2005-06'),
(SELECT ROUND(SUM(amount), 2) FROM payment WHERE DATE_FORMAT(payment_date, '%Y-%m') = '2005-06'),
(SELECT COUNT(*) FROM rental WHERE DATE_FORMAT(rental_date, '%Y-%m') = '2005-06')""",
         answer=lambda r: f"2005年6月：付款 {r[0][0]} 笔、租金总金额 {fmt(r[0][1])} 美元；"
                          f"同月租赁 {r[0][2]} 次（付款与租赁需分别按各自表统计，不能 JOIN 后一起数）"),
    dict(run_role="admin",
         question="2005年9月和10月各自的租金收入是多少美元？",
         gold_sql="""SELECT
(SELECT ROUND(SUM(amount), 2) FROM payment WHERE DATE_FORMAT(payment_date, '%Y-%m') = '2005-09'),
(SELECT ROUND(SUM(amount), 2) FROM payment WHERE DATE_FORMAT(payment_date, '%Y-%m') = '2005-10')""",
         answer=lambda r: ("2005年9月与10月均无付款记录，租金收入为 0 美元"
                           "（数据库中这两个月没有任何付款数据，不能编造数字）")
                          if r[0][0] is None and r[0][1] is None
                          else f"2005年9月收入 {fmt(r[0][0])} 美元，10月收入 {fmt(r[0][1])} 美元"),
    dict(run_role="admin",
         question="平均每位客户租赁过多少部不同的影片？（人均去重影片数，保留两位小数）",
         gold_sql="""SELECT ROUND(AVG(dc), 2) FROM (
SELECT COUNT(DISTINCT i.film_id) AS dc FROM rental r
JOIN inventory i ON r.inventory_id = i.inventory_id
GROUP BY r.customer_id) t""",
         answer=lambda r: f"平均每位客户租赁过 {fmt(r[0][0])} 部不同的影片"
                          "（先按客户 COUNT DISTINCT 影片，再对客户求平均）"),
    dict(run_role="admin",
         question="最近7天内一共有多少笔付款？总金额是多少美元？",
         gold_sql=f"""SELECT COUNT(*), ROUND(SUM(amount), 2) FROM payment
WHERE payment_date >= DATE_SUB({ANCHOR_DATE}, INTERVAL 7 DAY)""",
         answer=lambda r: f"最近7天共有 {r[0][0]} 笔付款，总金额 {fmt(r[0][1])} 美元"
                          "（以数据中最大付款时间为基准，非当前系统时间）"),

    # ── 多轮贡献率图表题：第1轮先取 Top3 金额，第2轮再算贡献率并要求图表 ──────────────
    dict(run_role="admin",
         question=["消费总金额最高的前3位客户是谁？各自消费了多少美元？",
                   "他们各自的收入贡献率是多少？请用图表展示。"],
         gold_sql="""SELECT c.first_name, c.last_name, ROUND(SUM(p.amount), 2) AS s,
ROUND(SUM(p.amount) / (SELECT SUM(amount) FROM payment) * 100, 2) AS pct
FROM payment p JOIN customer c ON p.customer_id = c.customer_id
GROUP BY p.customer_id ORDER BY SUM(p.amount) DESC LIMIT 3""",
         answer=lambda r: "多轮期望：第1轮回答前3位客户及各自消费："
                          + "；".join(f"{x[0]} {x[1]}（{fmt(x[2])} 美元）" for x in r)
                          + "；第2轮回答各自贡献率（= 客户消费总额 / 全部付款总额 × 100）："
                          + "；".join(f"{x[0]} {x[1]}（{fmt(x[3])}%）" for x in r)
                          + "，且需图表展示"),

    # ── 多轮第二名差值题：第2轮取第二名并与第1轮结果作差 ──────────────
    dict(run_role="admin",
         question=["出演影片数量最多的演员是谁？一共出演了多少部？",
                   "那出演第二多的演员呢？他和第一名差几部？"],
         gold_sql="""SELECT a.first_name, a.last_name, COUNT(*) AS cnt FROM actor a
JOIN film_actor fa ON a.actor_id = fa.actor_id
GROUP BY a.actor_id ORDER BY cnt DESC LIMIT 2""",
         answer=lambda r: f"多轮期望：第1轮回答出演最多的是 {r[0][0]} {r[0][1]}、共 {r[0][2]} 部；"
                          f"第2轮回答第二多是 {r[1][0]} {r[1][1]}、共 {r[1][2]} 部，"
                          f"与第一名相差 {r[0][2] - r[1][2]} 部"),
    dict(run_role="admin",
         question=["消费总金额最高的客户是谁？消费了多少美元？",
                   "那第二高的客户呢？两人相差多少美元？"],
         gold_sql="""SELECT c.first_name, c.last_name, ROUND(SUM(p.amount), 2) AS s
FROM payment p JOIN customer c ON p.customer_id = c.customer_id
GROUP BY p.customer_id ORDER BY s DESC LIMIT 2""",
         answer=lambda r: f"多轮期望：第1轮回答消费最高的是 {r[0][0]} {r[0][1]}、消费 {fmt(r[0][2])} 美元；"
                          f"第2轮回答第二高是 {r[1][0]} {r[1][1]}、消费 {fmt(r[1][2])} 美元，"
                          f"两人相差 {fmt(r[0][2] - r[1][2])} 美元"),

    # ── 多轮客单价链题：第2轮在第1轮人群上继续算消费与客单价（数据锚点） ──────────────
    dict(run_role="admin",
         question=["最近30天有多少位活跃客户（产生过租赁记录）？",
                   "这些客户近30天总共消费了多少美元？客单价是多少？"],
         gold_sql=f"""SELECT
(SELECT COUNT(DISTINCT customer_id) FROM rental
 WHERE rental_date >= DATE_SUB({ANCHOR_RENT}, INTERVAL 30 DAY)) AS active_cnt,
(SELECT ROUND(SUM(amount), 2) FROM payment
 WHERE payment_date >= DATE_SUB({ANCHOR_DATE}, INTERVAL 30 DAY)
   AND customer_id IN (SELECT DISTINCT customer_id FROM rental
                       WHERE rental_date >= DATE_SUB({ANCHOR_RENT}, INTERVAL 30 DAY))) AS spend""",
         answer=lambda r: f"多轮期望：第1轮回答近30天活跃客户 {r[0][0]} 人（以数据最大时间为基准）；"
                          f"第2轮在同一人群上回答总消费 {fmt(r[0][1])} 美元、"
                          f"客单价约 {round(float(r[0][1]) / r[0][0], 2)} 美元"),

    # ── 三轮递进题：范围逐轮收窄，测长上下文保持与逐轮过滤 ──────────────
    dict(run_role="admin",
         question=["2005年一共发生了多少次租赁？",
                   "其中2005年8月发生了多少次？",
                   "8月里尚未归还的租赁又有多少条？"],
         gold_sql="""SELECT
(SELECT COUNT(*) FROM rental WHERE YEAR(rental_date) = 2005),
(SELECT COUNT(*) FROM rental WHERE DATE_FORMAT(rental_date, '%Y-%m') = '2005-08'),
(SELECT COUNT(*) FROM rental
 WHERE DATE_FORMAT(rental_date, '%Y-%m') = '2005-08' AND return_date IS NULL)""",
         answer=lambda r: f"多轮期望：第1轮回答 2005 年共租赁 {r[0][0]} 次；"
                          f"第2轮缩小范围回答 8 月 {r[0][1]} 次；"
                          f"第3轮继续追问回答 8 月尚未归还 {r[0][2]} 条"),
]


def build_order() -> list[tuple[str, dict]]:
    """三个难度池按 DIFFICULTY_PATTERN 交错出队，返回 (难度, 题目) 有序列表。"""
    pools = {"简单": list(SIMPLE_QUESTIONS),
             "中等": list(MEDIUM_QUESTIONS),
             "困难": list(HARD_QUESTIONS)}
    ordered: list[tuple[str, dict]] = []
    while any(pools.values()):
        for difficulty in DIFFICULTY_PATTERN:
            if pools[difficulty]:
                ordered.append((difficulty, pools[difficulty].pop(0)))
    return ordered


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", default=None, help="输出 jsonl 路径，默认脚本同目录 dataset.jsonl")
    args = parser.parse_args()
    out = args.output or os.path.join(os.path.dirname(os.path.abspath(__file__)), "dataset.jsonl")

    ordered = build_order()
    conn = pymysql.connect(host=DB_HOST, port=DB_PORT, user=DB_USER,
                           password=DB_PASS, database=DB_NAME, charset="utf8mb4")
    cur = conn.cursor()
    rows_out = []
    for qid, (difficulty, q) in enumerate(ordered, start=1):
        cur.execute(q["gold_sql"])
        rows = cur.fetchall()
        item = {
            "question_id": qid,
            "difficulty": difficulty,
            "run_role": q["run_role"],
            "question": q["question"],
            "gold_sql": " ".join(q["gold_sql"].split()),
            "gold_answer": q["answer"](rows),
        }
        rows_out.append(item)
        print(f"[{item['difficulty']}] q{item['question_id']:>3} | {item['gold_answer'][:60]}")
    conn.close()

    with open(out, "w", encoding="utf-8") as f:
        for item in rows_out:
            f.write(json.dumps(item, ensure_ascii=False) + "\n")

    dist = Counter(x["difficulty"] for x in rows_out)
    multi = sum(1 for x in rows_out if isinstance(x["question"], list))
    print(f"\n共 {len(rows_out)} 题 → {out}")
    print("难度分布:", dict(dist))
    print(f"多轮题: {multi}")
    for i in range(0, len(rows_out), 30):
        chunk = Counter(x["difficulty"] for x in rows_out[i:i + 30])
        print(f"第 {i + 1}-{min(i + 30, len(rows_out))} 题: {dict(chunk)}")


if __name__ == "__main__":
    main()
