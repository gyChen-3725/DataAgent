# -*- coding: utf-8 -*-
"""Olist CSV 结构与数据质量探测。

只读，不写库。输出每张表的行数、空值、键唯一性、日期范围和关键分布，
用于确定 DDL 类型、主键和权限列映射。
"""

from __future__ import annotations

from pathlib import Path

import pandas as pd

DATA_DIR = Path(__file__).resolve().parents[2] / "data" / "olist"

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


def load(filename: str) -> pd.DataFrame:
    return pd.read_csv(DATA_DIR / filename, dtype=str, keep_default_na=False,
                       encoding="utf-8-sig")


def blanks(df: pd.DataFrame) -> dict[str, int]:
    return {c: int((df[c].str.strip() == "").sum()) for c in df.columns}


def main() -> None:
    frames: dict[str, pd.DataFrame] = {}
    for name, filename in FILES.items():
        df = load(filename)
        frames[name] = df
        print(f"\n== {name} ({filename}) shape={df.shape}")
        print("columns:", ", ".join(df.columns))
        nulls = {k: v for k, v in blanks(df).items() if v}
        print("blank:", nulls or "none")

    customers = frames["customers"]
    print("\n== customers")
    print("unique customer_id:", customers["customer_id"].nunique())
    print("unique customer_unique_id:", customers["customer_unique_id"].nunique())
    print("states:", customers["customer_state"].nunique(),
          sorted(customers["customer_state"].unique()))
    print("zip length distribution:",
          customers["customer_zip_code_prefix"].str.len().value_counts().to_dict())

    orders = frames["orders"]
    print("\n== orders")
    print("unique order_id:", orders["order_id"].nunique())
    print("status:", orders["order_status"].value_counts().to_dict())
    for col in ("order_purchase_timestamp", "order_approved_at",
                "order_delivered_carrier_date", "order_delivered_customer_date",
                "order_estimated_delivery_date"):
        s = pd.to_datetime(orders[col].replace("", None), errors="coerce")
        print(f"{col}: {s.min()} ~ {s.max()}, null={int(s.isna().sum())}")

    items = frames["order_items"]
    print("\n== order_items")
    print("unique order_id:", items["order_id"].nunique())
    print("PK duplicate rows:", int(items.duplicated(["order_id", "order_item_id"]).sum()))
    print("sellers per order max:", items.groupby("order_id")["seller_id"].nunique().max())
    print("items per order max:", items.groupby("order_id").size().max())

    payments = frames["payments"]
    print("\n== payments")
    print("unique order_id:", payments["order_id"].nunique())
    print("PK duplicate rows:", int(payments.duplicated(["order_id", "payment_sequential"]).sum()))
    print("payment_type:", payments["payment_type"].value_counts().to_dict())
    print("rows per order max:", payments.groupby("order_id").size().max())
    print("installments max:", pd.to_numeric(payments["payment_installments"]).max())

    reviews = frames["reviews"]
    print("\n== reviews")
    print("unique review_id:", reviews["review_id"].nunique())
    print("unique order_id:", reviews["order_id"].nunique())
    print("duplicate review_id rows:", int(reviews.duplicated(["review_id"]).sum()))
    print("score:", reviews["review_score"].value_counts().sort_index().to_dict())

    products = frames["products"]
    print("\n== products")
    print("unique product_id:", products["product_id"].nunique())
    print("null category:", int((products["product_category_name"].str.strip() == "").sum()))

    sellers = frames["sellers"]
    print("\n== sellers")
    print("unique seller_id:", sellers["seller_id"].nunique())
    print("states:", sorted(sellers["seller_state"].unique()))

    geo = frames["geolocation"]
    print("\n== geolocation")
    print("unique zip:", geo["geolocation_zip_code_prefix"].nunique())
    print("rows per zip max:",
          int(geo.groupby("geolocation_zip_code_prefix").size().max()))

    translation = frames["category_translation"]
    print("\n== category_translation")
    print("rows:", len(translation))
    print("unique category:", translation["product_category_name"].nunique())


if __name__ == "__main__":
    main()
