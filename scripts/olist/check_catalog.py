# -*- coding: utf-8 -*-
"""校验 schema 字典与 MySQL 真实表结构是否一致。

用法：
    python scripts/olist/check_catalog.py
    python scripts/olist/check_catalog.py --file app/src/main/resources/schema/data_agent-olist.yml
"""

from __future__ import annotations

import argparse
import os
from pathlib import Path

import pymysql
import yaml

PROJECT_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_FILE = PROJECT_ROOT / "app" / "src" / "main" / "resources" / "schema" / "data_agent-olist.yml"


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--file", default=str(DEFAULT_FILE))
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=3306)
    parser.add_argument("--user", default=os.getenv("OLIST_DB_USER", "root"))
    parser.add_argument("--password", default=os.getenv("OLIST_DB_PASSWORD", "root"))
    parser.add_argument("--database", default="data_agent")
    return parser.parse_args()


def db_columns(cur, database: str, table: str) -> set[str]:
    cur.execute("""
        SELECT column_name FROM information_schema.columns
        WHERE table_schema = %s AND table_name = %s
    """, (database, table))
    return {row[0] for row in cur.fetchall()}


def main() -> int:
    args = parse_args()
    catalog = yaml.safe_load(Path(args.file).read_text(encoding="utf-8"))
    failures = 0

    conn = pymysql.connect(host=args.host, port=args.port, user=args.user,
                           password=args.password, database=args.database,
                           charset="utf8mb4")
    try:
        with conn.cursor() as cur:
            for section, key in (("tables", "BASE TABLE"), ("views", "VIEW")):
                print(f"\n== {section}")
                for name, desc in catalog.get(section, {}).items():
                    cur.execute("""
                        SELECT table_type FROM information_schema.tables
                        WHERE table_schema = %s AND table_name = %s
                    """, (args.database, name))
                    row = cur.fetchone()
                    if row is None:
                        print(f"  MISSING  {name}（数据库里没有）")
                        failures += 1
                        continue
                    if row[0] != key:
                        print(f"  TYPE     {name}: {row[0]} != {key}")
                        failures += 1
                    actual = db_columns(cur, args.database, name)
                    declared = set(desc.get("columns") or {})
                    unknown = declared - actual
                    omitted = actual - declared
                    if unknown:
                        print(f"  EXTRA    {name}: YAML 多出 {sorted(unknown)}")
                        failures += 1
                    if omitted:
                        print(f"  OMITTED  {name}: YAML 少了 {sorted(omitted)}")
                        failures += 1
                    if not unknown and not omitted:
                        print(f"  OK       {name} ({len(actual)} cols)")

            print("\n== 未纳入字典的 olist_* 表")
            cur.execute("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = %s AND table_name LIKE 'olist\\_%%'
            """, (args.database,))
            known = set(catalog.get("tables", {})) | set(catalog.get("views", {}))
            for (name,) in cur.fetchall():
                if name not in known:
                    print(f"  MISSING-IN-YAML  {name}")
                    failures += 1

            print("\n== glossary")
            terms = catalog.get("glossary") or []
            for item in terms:
                missing = {"term", "description", "sqlFragment"} - set(item)
                if missing:
                    print(f"  BAD  {item.get('term')}: 缺 {sorted(missing)}")
                    failures += 1
            print(f"  {len(terms)} terms")
    finally:
        conn.close()

    print(f"\nresult: {'OK' if failures == 0 else f'{failures} failures'}")
    return 0 if failures == 0 else 2


if __name__ == "__main__":
    raise SystemExit(main())
