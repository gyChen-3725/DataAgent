# -*- coding: utf-8 -*-
"""Olist 导库后的业务口径冒烟查询。

只读，用来确认数据、权限列和 glossary 里的 SQL 口径都能跑通。
"""

from __future__ import annotations

import os
import pymysql

CONN = dict(host=os.getenv("OLIST_DB_HOST", "127.0.0.1"),
            port=int(os.getenv("OLIST_DB_PORT", "3306")),
            user=os.getenv("OLIST_DB_USER", "root"),
            password=os.getenv("OLIST_DB_PASSWORD", "root"),
            database="data_agent", charset="utf8mb4")

QUERIES: list[tuple[str, str]] = [
    ("总订单数", "SELECT COUNT(*) FROM olist_orders"),
    ("总 GMV（排除取消/不可用）", """
        SELECT ROUND(SUM(oi.price + oi.freight_value), 2)
        FROM olist_order_items oi
        JOIN olist_orders o ON oi.order_id = o.order_id
        WHERE o.order_status NOT IN ('canceled', 'unavailable')
    """),
    ("各大区订单 / GMV", """
        SELECT o.dept_id, COUNT(DISTINCT o.order_id) AS orders,
               ROUND(SUM(oi.price + oi.freight_value), 2) AS gmv
        FROM olist_orders o
        JOIN olist_order_items oi ON oi.order_id = o.order_id
        WHERE o.order_status NOT IN ('canceled', 'unavailable')
        GROUP BY o.dept_id ORDER BY o.dept_id
    """),
    ("2017 年月度 GMV", """
        SELECT DATE_FORMAT(o.order_purchase_timestamp, '%Y-%m') AS month,
               ROUND(SUM(oi.price + oi.freight_value), 2) AS gmv
        FROM olist_order_items oi
        JOIN olist_orders o ON oi.order_id = o.order_id
        WHERE o.order_status NOT IN ('canceled', 'unavailable')
          AND YEAR(o.order_purchase_timestamp) = 2017
        GROUP BY month ORDER BY month
    """),
    ("妥投率", """
        SELECT ROUND(SUM(order_status = 'delivered') / COUNT(*) * 100, 2) AS delivered_rate
        FROM olist_orders
    """),
    ("延迟率", """
        SELECT ROUND(SUM(order_delivered_customer_date > order_estimated_delivery_date)
                     / COUNT(*) * 100, 2) AS late_rate
        FROM olist_orders
        WHERE order_status = 'delivered' AND order_delivered_customer_date IS NOT NULL
    """),
    ("复购率", """
        WITH per_customer AS (
          SELECT c.customer_unique_id, COUNT(DISTINCT o.order_id) AS order_cnt
          FROM olist_orders o
          JOIN olist_customers c ON o.customer_id = c.customer_id
          WHERE o.order_status = 'delivered'
          GROUP BY c.customer_unique_id
        )
        SELECT ROUND(SUM(order_cnt >= 2) / COUNT(*) * 100, 2) AS repeat_rate FROM per_customer
    """),
    ("东南部（dept 404）订单数", "SELECT COUNT(*) FROM olist_orders WHERE dept_id = 404"),
    ("销售一（user 20）订单数", "SELECT COUNT(*) FROM olist_orders WHERE user_id = 20"),
    ("zip 去重视图行数", "SELECT COUNT(*) FROM olist_geolocation_zip"),
    ("订单 dept 与客户 dept 不一致", """
        SELECT COUNT(*) FROM olist_orders o
        JOIN olist_customers c ON o.customer_id = c.customer_id
        WHERE o.dept_id <> c.dept_id OR o.user_id <> c.user_id
    """),
    ("明细 dept/user 与订单不一致", """
        SELECT
          (SELECT COUNT(*) FROM olist_order_items i JOIN olist_orders o ON i.order_id = o.order_id
            WHERE i.dept_id <> o.dept_id OR i.user_id <> o.user_id) AS items_bad,
          (SELECT COUNT(*) FROM olist_order_payments p JOIN olist_orders o ON p.order_id = o.order_id
            WHERE p.dept_id <> o.dept_id OR p.user_id <> o.user_id) AS payments_bad,
          (SELECT COUNT(*) FROM olist_order_reviews r JOIN olist_orders o ON r.order_id = o.order_id
            WHERE r.dept_id <> o.dept_id OR r.user_id <> o.user_id) AS reviews_bad
    """),
    ("评论重复 review_id", """
        SELECT COUNT(*) FROM (
          SELECT review_id FROM olist_order_reviews GROUP BY review_id HAVING COUNT(*) > 1
        ) t
    """),
]


def main() -> None:
    conn = pymysql.connect(**CONN)
    try:
        with conn.cursor() as cur:
            for title, sql in QUERIES:
                print(f"\n== {title}")
                cur.execute(sql)
                columns = [d[0] for d in cur.description]
                print(" | ".join(columns))
                for row in cur.fetchall():
                    print(" | ".join("NULL" if v is None else str(v) for v in row))
    finally:
        conn.close()


if __name__ == "__main__":
    main()
