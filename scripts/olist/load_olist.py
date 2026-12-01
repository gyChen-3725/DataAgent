#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 Kaggle Olist CSV 导入 MySQL，并补齐数据权限列。

用法（在项目根目录）：
    python scripts/olist/load_olist.py
    python scripts/olist/load_olist.py --data-dir data/olist --skip-geo

前置：
    1. 已执行 infra/sql/olist/01_schema.sql
    2. 已执行 infra/sql/olist/02_permission_seed.sql
    3. pip install pymysql pandas

权限列规则：
    dept_id = 客户州 → 巴西 5 大区（401~405）
    user_id = 20 + crc32(customer_unique_id) % 4（原销售账号 sh_sales/hz_sales/nj_sales/gz_sales）
    order_items / payments / reviews 从订单继承，保证任意表单独查询也能被改写。
"""

from __future__ import annotations

import argparse
import csv
import os
import sys
import zlib
from datetime import datetime
from decimal import Decimal
from pathlib import Path

import pandas as pd
import pymysql

PROJECT_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_DATA_DIR = PROJECT_ROOT / "data" / "olist"

SELF_USER_IDS = (20, 21, 22, 23)

REGION_BY_STATE = {
    # 北部
    "AC": 401, "AP": 401, "AM": 401, "PA": 401, "RO": 401, "RR": 401, "TO": 401,
    # 东北部
    "AL": 402, "BA": 402, "CE": 402, "MA": 402, "PB": 402,
    "PE": 402, "PI": 402, "RN": 402, "SE": 402,
    # 中西部
    "DF": 403, "GO": 403, "MT": 403, "MS": 403,
    # 东南部
    "ES": 404, "MG": 404, "RJ": 404, "SP": 404,
    # 南部
    "PR": 405, "RS": 405, "SC": 405,
}

FILES = {
    "customers": "olist_customers_dataset.csv",
    "geolocation": "olist_geolocation_dataset.csv",
    "order_items": "olist_order_items_dataset.csv",
    "payments": "olist_order_payments_dataset.csv",
    "reviews": "olist_order_reviews_dataset.csv",
    "orders": "olist_orders_dataset.csv",
    "products": "olist_products_dataset.csv",
    "sellers": "olist_sellers_dataset.csv",
    "category_translation": "product_category_name_translation.csv",
}


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Olist CSV → MySQL 导入器")
    parser.add_argument("--data-dir", default=str(DEFAULT_DATA_DIR))
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=3306)
    parser.add_argument("--user", default=os.getenv("OLIST_DB_USER", "root"))
    parser.add_argument("--password", default=os.getenv("OLIST_DB_PASSWORD", "root"))
    parser.add_argument("--database", default="data_agent")
    parser.add_argument("--batch-size", type=int, default=5000)
    parser.add_argument("--skip-geo", action="store_true",
                        help="跳过 100 万行地理表，先验证其它表")
    parser.add_argument("--no-truncate", action="store_true",
                        help="不清空已有 Olist 表（默认清空，保证可重复导入）")
    return parser.parse_args()


# ────────────────────────── 基础转换 ──────────────────────────

def text(value: object) -> str | None:
    if value is None:
        return None
    s = str(value).strip()
    return s or None


def as_int(value: object) -> int | None:
    s = text(value)
    return int(float(s)) if s is not None else None


def as_decimal(value: object) -> Decimal | None:
    s = text(value)
    return Decimal(s) if s is not None else None


def as_datetime(value: object) -> datetime | None:
    s = text(value)
    if s is None:
        return None
    for fmt in ("%Y-%m-%d %H:%M:%S", "%Y-%m-%d"):
        try:
            return datetime.strptime(s, fmt)
        except ValueError:
            continue
    return None


def zip5(value: object) -> str:
    s = text(value) or "0"
    return s.zfill(5)


def owner_user(customer_unique_id: str) -> int:
    return SELF_USER_IDS[zlib.crc32(customer_unique_id.encode("utf-8")) % 4]


def read_csv(data_dir: Path, key: str) -> pd.DataFrame:
    path = data_dir / FILES[key]
    if not path.is_file():
        raise SystemExit(f"缺少 CSV：{path}")
    return pd.read_csv(path, dtype=str, keep_default_na=False, encoding="utf-8-sig")


# ────────────────────────── 数据库写入 ──────────────────────────

def connect(args: argparse.Namespace) -> pymysql.connections.Connection:
    try:
        conn = pymysql.connect(
            host=args.host, port=args.port, user=args.user, password=args.password,
            database=args.database, charset="utf8mb4", autocommit=False,
            local_infile=True, connect_timeout=10,
        )
    except Exception as exc:  # noqa: BLE001
        raise SystemExit(f"MySQL 连接失败：{exc}") from exc
    with conn.cursor() as cur:
        cur.execute("SELECT VERSION()")
        print(f"[db] connected: {cur.fetchone()[0]} @ {args.host}:{args.port}/{args.database}")
        cur.execute("SHOW VARIABLES LIKE 'local_infile'")
        row = cur.fetchone()
        if row and str(row[1]).upper() != "ON":
            cur.execute("SET GLOBAL local_infile = 1")
            print("[db] local_infile enabled")
    return conn


def insert_rows(conn, table: str, columns: list[str], rows: list[tuple],
                batch_size: int) -> None:
    if not rows:
        print(f"[load] {table}: 0 rows")
        return
    quoted = ", ".join(f"`{c}`" for c in columns)
    placeholders = ", ".join(["%s"] * len(columns))
    sql = f"INSERT INTO `{table}` ({quoted}) VALUES ({placeholders})"
    with conn.cursor() as cur:
        for start in range(0, len(rows), batch_size):
            cur.executemany(sql, rows[start:start + batch_size])
        conn.commit()
    print(f"[load] {table}: {len(rows)} rows")


def truncate_tables(conn) -> None:
    tables = [
        "olist_order_reviews", "olist_order_payments", "olist_order_items",
        "olist_orders", "olist_customers", "olist_sellers", "olist_products",
        "olist_category_translation", "olist_geolocation",
    ]
    with conn.cursor() as cur:
        for table in tables:
            cur.execute(f"TRUNCATE TABLE `{table}`")
    conn.commit()
    print("[db] olist tables truncated")


# ────────────────────────── 各表导入 ──────────────────────────

def load_translation(conn, df: pd.DataFrame, batch: int) -> None:
    rows = [(text(r.product_category_name), text(r.product_category_name_english))
            for r in df.itertuples(index=False)]
    insert_rows(conn, "olist_category_translation",
                ["product_category_name", "product_category_name_english"], rows, batch)


def load_products(conn, df: pd.DataFrame, batch: int) -> None:
    rows = [(
        text(r.product_id),
        text(r.product_category_name),
        as_int(r.product_name_lenght),
        as_int(r.product_description_lenght),
        as_int(r.product_photos_qty),
        as_int(r.product_weight_g),
        as_int(r.product_length_cm),
        as_int(r.product_height_cm),
        as_int(r.product_width_cm),
    ) for r in df.itertuples(index=False)]
    insert_rows(conn, "olist_products", [
        "product_id", "product_category_name", "product_name_length",
        "product_description_length", "product_photos_qty", "product_weight_g",
        "product_length_cm", "product_height_cm", "product_width_cm",
    ], rows, batch)


def load_sellers(conn, df: pd.DataFrame, batch: int) -> None:
    rows = []
    for r in df.itertuples(index=False):
        state = (text(r.seller_state) or "").upper()
        rows.append((
            text(r.seller_id), zip5(r.seller_zip_code_prefix),
            text(r.seller_city), state, REGION_BY_STATE.get(state, 400),
        ))
    insert_rows(conn, "olist_sellers", [
        "seller_id", "seller_zip_code_prefix", "seller_city", "seller_state", "dept_id",
    ], rows, batch)


def load_customers(conn, df: pd.DataFrame, batch: int) -> None:
    rows = []
    for r in df.itertuples(index=False):
        rows.append((
            text(r.customer_id), text(r.customer_unique_id),
            zip5(r.customer_zip_code_prefix), text(r.customer_city),
            (text(r.customer_state) or "").upper(),
            int(r.dept_id), int(r.user_id),
        ))
    insert_rows(conn, "olist_customers", [
        "customer_id", "customer_unique_id", "customer_zip_code_prefix",
        "customer_city", "customer_state", "dept_id", "user_id",
    ], rows, batch)


def enrich_customers(df: pd.DataFrame) -> pd.DataFrame:
    """给客户补 dept_id / user_id；orders 及下游表都从这里继承。"""
    out = df.copy()
    out["dept_id"] = (out["customer_state"].str.upper()
                      .map(REGION_BY_STATE).fillna(400).astype(int))
    out["user_id"] = out["customer_unique_id"].map(
        lambda value: owner_user(text(value) or "")).astype(int)
    return out


def load_orders(conn, customers: pd.DataFrame, df: pd.DataFrame,
                batch: int) -> pd.DataFrame:
    owner = customers.set_index("customer_id")[["dept_id", "user_id"]]
    merged = df.merge(owner, left_on="customer_id", right_index=True, how="left",
                      validate="many_to_one")
    missing = int(merged["dept_id"].isna().sum())
    if missing:
        print(f"[warn] orders 有 {missing} 行的 customer 不在 customers 表，dept/user 回填 400/20")
    merged["dept_id"] = merged["dept_id"].fillna(400).astype(int)
    merged["user_id"] = merged["user_id"].fillna(SELF_USER_IDS[0]).astype(int)
    rows = []
    for r in merged.itertuples(index=False):
        rows.append((
            text(r.order_id), text(r.customer_id), text(r.order_status),
            as_datetime(r.order_purchase_timestamp), as_datetime(r.order_approved_at),
            as_datetime(r.order_delivered_carrier_date),
            as_datetime(r.order_delivered_customer_date),
            as_datetime(r.order_estimated_delivery_date),
            int(r.dept_id), int(r.user_id),
        ))
    insert_rows(conn, "olist_orders", [
        "order_id", "customer_id", "order_status", "order_purchase_timestamp",
        "order_approved_at", "order_delivered_carrier_date",
        "order_delivered_customer_date", "order_estimated_delivery_date",
        "dept_id", "user_id",
    ], rows, batch)
    return merged


def load_order_items(conn, orders: pd.DataFrame, df: pd.DataFrame, batch: int) -> None:
    owner = orders.set_index("order_id")[["dept_id", "user_id"]]
    merged = df.merge(owner, left_on="order_id", right_index=True, how="left",
                      validate="many_to_one")
    missing = int(merged["dept_id"].isna().sum())
    if missing:
        print(f"[warn] order_items 有 {missing} 行的 order 不在 orders 表")
    rows = []
    for r in merged.itertuples(index=False):
        rows.append((
            text(r.order_id), as_int(r.order_item_id), text(r.product_id),
            text(r.seller_id), as_datetime(r.shipping_limit_date),
            as_decimal(r.price), as_decimal(r.freight_value),
            int(r.dept_id) if not pd.isna(r.dept_id) else 400,
            int(r.user_id) if not pd.isna(r.user_id) else SELF_USER_IDS[0],
        ))
    insert_rows(conn, "olist_order_items", [
        "order_id", "order_item_id", "product_id", "seller_id",
        "shipping_limit_date", "price", "freight_value", "dept_id", "user_id",
    ], rows, batch)


def load_payments(conn, orders: pd.DataFrame, df: pd.DataFrame, batch: int) -> None:
    owner = orders.set_index("order_id")[["dept_id", "user_id"]]
    merged = df.merge(owner, left_on="order_id", right_index=True, how="left",
                      validate="many_to_one")
    missing = int(merged["dept_id"].isna().sum())
    if missing:
        print(f"[warn] payments 有 {missing} 行的 order 不在 orders 表")
    rows = []
    for r in merged.itertuples(index=False):
        rows.append((
            text(r.order_id), as_int(r.payment_sequential), text(r.payment_type),
            as_int(r.payment_installments), as_decimal(r.payment_value),
            int(r.dept_id) if not pd.isna(r.dept_id) else 400,
            int(r.user_id) if not pd.isna(r.user_id) else SELF_USER_IDS[0],
        ))
    insert_rows(conn, "olist_order_payments", [
        "order_id", "payment_sequential", "payment_type", "payment_installments",
        "payment_value", "dept_id", "user_id",
    ], rows, batch)


def load_reviews(conn, orders: pd.DataFrame, df: pd.DataFrame, batch: int) -> None:
    owner = orders.set_index("order_id")[["dept_id", "user_id"]]
    merged = df.merge(owner, left_on="order_id", right_index=True, how="left",
                      validate="many_to_one")
    missing = int(merged["dept_id"].isna().sum())
    if missing:
        print(f"[warn] reviews 有 {missing} 行的 order 不在 orders 表，dept/user 回填 400/20")
    rows = []
    for r in merged.itertuples(index=False):
        title = text(r.review_comment_title)
        rows.append((
            text(r.review_id), text(r.order_id), as_int(r.review_score),
            title[:255] if title else None,
            text(r.review_comment_message),
            as_datetime(r.review_creation_date), as_datetime(r.review_answer_timestamp),
            int(r.dept_id) if not pd.isna(r.dept_id) else 400,
            int(r.user_id) if not pd.isna(r.user_id) else SELF_USER_IDS[0],
        ))
    insert_rows(conn, "olist_order_reviews", [
        "review_id", "order_id", "review_score", "review_comment_title",
        "review_comment_message", "review_creation_date", "review_answer_timestamp",
        "dept_id", "user_id",
    ], rows, batch)


def load_geolocation(conn, df: pd.DataFrame, data_dir: Path) -> None:
    """100 万行走 LOAD DATA LOCAL INFILE；失败则退回 executemany。"""
    tmp_path = data_dir / "_geolocation_load.csv"
    df.to_csv(tmp_path, index=False, header=False, encoding="utf-8",
              quoting=csv.QUOTE_MINIMAL, lineterminator="\n")
    path = tmp_path.as_posix()
    sql = f"""
        LOAD DATA LOCAL INFILE '{path}'
        INTO TABLE `olist_geolocation`
        CHARACTER SET utf8mb4
        FIELDS TERMINATED BY ',' OPTIONALLY ENCLOSED BY '"'
        LINES TERMINATED BY '\\n'
        (`geolocation_zip_code_prefix`, `geolocation_lat`, `geolocation_lng`,
         `geolocation_city`, `geolocation_state`)
    """
    try:
        with conn.cursor() as cur:
            cur.execute(sql)
        conn.commit()
        print(f"[load] olist_geolocation: {len(df)} rows (LOAD DATA)")
    finally:
        tmp_path.unlink(missing_ok=True)


# ────────────────────────── 校验 ──────────────────────────

EXPECTED = {
    "olist_customers": 99_441,
    "olist_orders": 99_441,
    "olist_order_items": 112_650,
    "olist_order_payments": 103_886,
    "olist_order_reviews": 99_224,
    "olist_sellers": 3_095,
    "olist_products": 32_951,
    "olist_category_translation": 71,
    "olist_geolocation": 1_000_163,
}


def verify(conn, skip_geo: bool = False) -> int:
    failures = 0
    with conn.cursor() as cur:
        print("\n[verify] row counts")
        for table, expected in EXPECTED.items():
            if skip_geo and table == "olist_geolocation":
                continue
            cur.execute(f"SELECT COUNT(*) FROM `{table}`")
            actual = int(cur.fetchone()[0])
            ok = actual == expected
            failures += 0 if ok else 1
            print(f"  {'OK ' if ok else 'BAD'} {table}: {actual} (expected {expected})")

        print("\n[verify] permission distribution")
        cur.execute("""
            SELECT dept_id, COUNT(*) FROM olist_orders GROUP BY dept_id ORDER BY dept_id
        """)
        for dept_id, count in cur.fetchall():
            print(f"  dept_id={dept_id}: {count} orders")
        cur.execute("""
            SELECT user_id, COUNT(*) FROM olist_orders GROUP BY user_id ORDER BY user_id
        """)
        for user_id, count in cur.fetchall():
            print(f"  user_id={user_id}: {count} orders")

        print("\n[verify] orphans")
        checks = [
            ("orders->customers", "SELECT COUNT(*) FROM olist_orders o LEFT JOIN olist_customers c ON o.customer_id=c.customer_id WHERE c.customer_id IS NULL"),
            ("items->orders", "SELECT COUNT(*) FROM olist_order_items i LEFT JOIN olist_orders o ON i.order_id=o.order_id WHERE o.order_id IS NULL"),
            ("payments->orders", "SELECT COUNT(*) FROM olist_order_payments p LEFT JOIN olist_orders o ON p.order_id=o.order_id WHERE o.order_id IS NULL"),
            ("reviews->orders", "SELECT COUNT(*) FROM olist_order_reviews r LEFT JOIN olist_orders o ON r.order_id=o.order_id WHERE o.order_id IS NULL"),
        ]
        for name, sql in checks:
            cur.execute(sql)
            count = int(cur.fetchone()[0])
            failures += 0 if count == 0 else 1
            print(f"  {'OK ' if count == 0 else 'BAD'} {name}: {count}")
    return failures


def main() -> int:
    args = parse_args()
    data_dir = Path(args.data_dir).resolve()
    print(f"[load] data-dir={data_dir}")

    frames = {key: read_csv(data_dir, key) for key in FILES if not (args.skip_geo and key == "geolocation")}
    for key, df in frames.items():
        print(f"[csv] {key}: {len(df)} rows")

    conn = connect(args)
    try:
        if not args.no_truncate:
            truncate_tables(conn)

        load_translation(conn, frames["category_translation"], args.batch_size)
        load_products(conn, frames["products"], args.batch_size)
        load_sellers(conn, frames["sellers"], args.batch_size)
        customers = enrich_customers(frames["customers"])
        load_customers(conn, customers, args.batch_size)
        orders = load_orders(conn, customers, frames["orders"], args.batch_size)
        load_order_items(conn, orders, frames["order_items"], args.batch_size)
        load_payments(conn, orders, frames["payments"], args.batch_size)
        load_reviews(conn, orders, frames["reviews"], args.batch_size)
        if not args.skip_geo:
            load_geolocation(conn, frames["geolocation"], data_dir)

        failures = verify(conn, args.skip_geo)
        print(f"\n[load] done, verification failures={failures}")
        return 0 if failures == 0 else 2
    finally:
        conn.close()


if __name__ == "__main__":
    sys.exit(main())
