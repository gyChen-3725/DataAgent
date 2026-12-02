#!/usr/bin/env python3
"""BIRD Dev and Mini-Dev SQLite evaluation runner for DataAgent."""

from __future__ import annotations

import argparse
import hashlib
import json
import socket
import subprocess
import sqlite3
import sys
import threading
import time
import urllib.error
import urllib.request
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Any

for stream in (sys.stdout, sys.stderr):
    reconfigure = getattr(stream, "reconfigure", None)
    if callable(reconfigure):
        try:
            reconfigure(encoding="utf-8")
        except Exception:
            pass


SCRIPT_DIR = Path(__file__).resolve().parent
PROJECT_ROOT = SCRIPT_DIR.parent
MINI_DEV_DATASET = PROJECT_ROOT / "data/bird/mini-dev/data/mini_dev_sqlite.jsonl"
SIBLING_BIRD_DB_ROOT = PROJECT_ROOT.parent / "BIRD/dev_20240627/dev_databases"
WRITE_LOCK = threading.Lock()
OFFICIAL_SEPARATOR = "\t----- bird -----\t"
MANIFEST_VERSION = 2


@dataclass(frozen=True)
class SqlResult:
    ok: bool
    rows: set[tuple]
    row_count: int
    error: str


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="BIRD-SQL Dev / Mini-Dev SQLite local evaluation runner")
    parser.add_argument("--base-url", default="http://127.0.0.1:8889",
                        help="DataAgent service address")
    parser.add_argument("--endpoint", default="/bird/eval/question",
                        help="evaluation API path")
    parser.add_argument("--suite", choices=("dev", "mini-dev"), default="dev",
                        help="mini-dev 使用官方 500 题 SQLite 文件；dev 使用完整 Dev")
    parser.add_argument("--data-root",
                        help="BIRD 数据根目录；兼容旧 dev.json 与 2026 Mini-Dev JSONL 布局")
    parser.add_argument("--dataset-file",
                        help="显式指定数据 JSON/JSONL；优先于 --data-root 自动探测")
    parser.add_argument("--db-root",
                        help="显式指定 SQLite dev_databases 目录")
    parser.add_argument("--output",
                        help="prediction JSONL；默认在 scripts/report/runs/<timestamp>/ 下新建")
    parser.add_argument("--resume", action="store_true",
                        help="显式续跑已有 output；会校验 manifest，默认禁止复用旧结果")
    parser.add_argument("--run-label", default="",
                        help="写入 manifest/report 的运行标签")
    parser.add_argument("--model-label", default="",
                        help="精确模型名称或版本；正式评测必须填写")
    parser.add_argument("--db-filter", default="",
                        help="只测一个 db_id，便于烟雾测试")
    parser.add_argument("--question-ids-file",
                        help="UTF-8 题号文件，每行一个题号；用于固定子集")
    parser.add_argument("--no-evidence", action="store_true",
                        help="不向 Agent 提供官方 evidence；默认提供")
    parser.add_argument("--check-data", action="store_true",
                        help="只检查题目和数据库匹配情况，不调用服务")
    parser.add_argument("--evaluate-only", action="store_true",
                        help="只对已有 --output 预测重新评分，不调用服务")
    parser.add_argument("--max-questions", type=int, default=0,
                        help="evaluate the first N questions; 0 means all")
    parser.add_argument("--concurrency", type=int, default=5,
                        help="number of questions requested concurrently")
    parser.add_argument("--timeout", type=float, default=480.0,
                        help="HTTP timeout in seconds")
    parser.add_argument("--retry", type=int, default=0,
                        help="连接失败的 HTTP retry 次数；超时和服务端错误不重试")
    parser.add_argument("--generation-retries", type=int, default=0,
                        help="旧接口返回 blank SQL 后完整重跑次数；共享工作流沿用服务端预算，默认 0")
    parser.add_argument("--sql-timeout", type=float, default=30.0,
                        help="SQL execution timeout；默认与官方 EX evaluator 一致为 30 秒")
    parser.add_argument("--rerun-failed", action="store_true",
                        help="rerun failed questions from the prediction file")
    return parser.parse_args()


def load_dataset(input_json: Path) -> list[dict[str, Any]]:
    if input_json.suffix.lower() == ".jsonl":
        rows = [json.loads(line) for line in input_json.read_text(encoding="utf-8").splitlines()
                if line.strip()]
    else:
        rows = json.loads(input_json.read_text(encoding="utf-8"))
    if not isinstance(rows, list):
        raise SystemExit(f"Invalid BIRD dataset, expected a JSON array: {input_json}")

    required = {"question_id", "db_id", "question", "evidence", "SQL", "difficulty"}
    dataset: list[dict[str, Any]] = []
    for index, row in enumerate(rows):
        if not isinstance(row, dict) or not required.issubset(row):
            missing = sorted(required - set(row if isinstance(row, dict) else {}))
            raise SystemExit(f"Invalid dataset row {index}, missing fields: {missing}")
        item = dict(row)
        item["question_id"] = str(item["question_id"])
        dataset.append(item)
    return dataset


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as file:
        for chunk in iter(lambda: file.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def sha256_sources(paths: list[Path]) -> str:
    digest = hashlib.sha256()
    for path in paths:
        digest.update(path.name.encode("utf-8"))
        if path.is_file():
            digest.update(path.read_bytes())
    return digest.hexdigest()


def git_value(*args: str) -> str:
    try:
        result = subprocess.run(
            ["git", *args], cwd=SCRIPT_DIR.parent, check=True,
            capture_output=True, text=True, encoding="utf-8"
        )
        return result.stdout.strip()
    except Exception:
        return ""


def resolve_inputs(args: argparse.Namespace) -> tuple[Path, Path]:
    if not args.dataset_file and not args.data_root and args.suite != "mini-dev":
        raise SystemExit("必须提供 --dataset-file 或 --data-root")

    data_root = Path(args.data_root).resolve() if args.data_root else None
    if args.dataset_file:
        dataset_file = Path(args.dataset_file).resolve()
    elif args.suite == "mini-dev" and data_root is None:
        dataset_file = MINI_DEV_DATASET.resolve()
    else:
        candidates = [
            data_root / "mini_dev_sqlite.jsonl",
            data_root / "mini_dev_sqlite.json",
            data_root / "data" / "mini_dev_sqlite.jsonl",
            data_root / "data" / "mini_dev_sqlite.json",
            data_root / "dev.json",
        ]
        if args.suite == "dev":
            candidates = [data_root / "dev.json", *candidates]
        dataset_file = next((path for path in candidates if path.is_file()), candidates[0])

    if not dataset_file.is_file():
        raise SystemExit(f"找不到 BIRD 数据文件：{dataset_file}")

    if args.db_root:
        db_root = Path(args.db_root).resolve()
    elif args.suite == "mini-dev" and SIBLING_BIRD_DB_ROOT.is_dir():
        db_root = SIBLING_BIRD_DB_ROOT.resolve()
    else:
        search_root = data_root or dataset_file.parent
        db_candidates = [
            search_root / "dev_databases",
            search_root / "dev_databases" / "dev_databases",
            search_root / "mini_dev_data" / "dev_databases",
            search_root / "sqlite" / "dev_databases",
            dataset_file.parent / "dev_databases",
            dataset_file.parent.parent / "dev_databases",
        ]
        db_root = next((path for path in db_candidates if path.is_dir()), db_candidates[0])
    if (db_root / "dev_databases").is_dir():
        db_root = db_root / "dev_databases"
    if not db_root.is_dir():
        raise SystemExit(f"找不到 SQLite dev_databases：{db_root}，请用 --db-root 显式指定")
    return dataset_file, db_root


def check_dataset(dataset: list[dict[str, Any]], db_root: Path, suite: str) -> None:
    ids = [row["question_id"] for row in dataset]
    if len(ids) != len(set(ids)):
        raise SystemExit("数据集中存在重复 question_id")
    if suite == "mini-dev" and (len(dataset) != 500 or set(ids) != {str(i) for i in range(500)}):
        raise SystemExit("Mini-Dev SQLite 必须包含 question_id=0..499 的 500 道题")
    for db_id in sorted({str(row["db_id"]) for row in dataset}):
        database_path = sqlite_path(db_root, db_id)
        if not database_path.is_file():
            raise SystemExit(f"缺少数据库：{database_path}")
        try:
            conn = sqlite3.connect(database_path.resolve().as_uri() + "?mode=ro&immutable=1", uri=True)
            try:
                conn.execute("SELECT name FROM sqlite_master LIMIT 1").fetchone()
            finally:
                conn.close()
        except sqlite3.DatabaseError as exc:
            raise SystemExit(f"SQLite 数据库不可读：{database_path}: {exc}") from exc


def default_output_path() -> Path:
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S-%f")
    return SCRIPT_DIR / "report" / "runs" / stamp / "predictions.jsonl"


def build_manifest(args: argparse.Namespace, dataset_file: Path, db_root: Path,
                   selected: list[dict[str, Any]], output_path: Path) -> dict[str, Any]:
    project_root = SCRIPT_DIR.parent
    java_root = project_root / "app/src/main/java/cn/cgy/data/agent"
    agent_sources = [
        java_root / "prompt/BirdEvalPrompts.java",
        java_root / "service/AgentScopeToolAdapter.java",
        java_root / "service/SqlWorkflow.java",
        java_root / "service/SqlChecks.java",
        java_root / "service/SqlGrainCheck.java",
        java_root / "service/SqlCatalog.java",
        java_root / "service/SchemaLinker.java",
        java_root / "service/SqlSchemaRenderer.java",
        java_root / "service/MschemaFormatter.java",
        java_root / "domain/entities/Mschema.java",
        java_root / "domain/dto/BirdEvalResponse.java",
        java_root / "domain/dto/SqlDiagnostic.java",
        java_root / "domain/dto/SqlWorkflowTrace.java",
        java_root / "tools/ListTablesTool.java",
        java_root / "tools/DescribeTablesTool.java",
        *sorted((java_root / "service/bird").rglob("*.java")),
    ]
    return {
        "manifest_version": MANIFEST_VERSION,
        "created_at": datetime.now().astimezone().isoformat(timespec="seconds"),
        "run_label": args.run_label,
        "model_label": args.model_label or "UNSPECIFIED",
        "suite": args.suite,
        "db_filter": args.db_filter,
        "dataset_file": str(dataset_file),
        "dataset_sha256": sha256_file(dataset_file),
        "dataset_count": len(selected),
        "question_ids": [row["question_id"] for row in selected] if args.question_ids_file else None,
        "db_root": str(db_root),
        "base_url": args.base_url,
        "endpoint": args.endpoint,
        "max_questions": args.max_questions,
        "concurrency": args.concurrency,
        "http_retries": args.retry,
        "generation_retries": args.generation_retries,
        "http_timeout_seconds": args.timeout,
        "sql_timeout_seconds": args.sql_timeout,
        "agent_source_sha256": sha256_sources(agent_sources),
        "git_commit": git_value("rev-parse", "HEAD"),
        "git_status_short": git_value("status", "--short"),
        "prediction_file": str(output_path),
        "official_metric": "strict EX: set(predicted_rows) == set(gold_rows)",
        "oracle_evidence": not args.no_evidence,
        "dialect": "SQLite",
    }


def prepare_manifest(args: argparse.Namespace, manifest: dict[str, Any],
                     output_path: Path) -> Path:
    manifest_path = output_path.parent / "manifest.json"
    comparable = (
        "manifest_version", "model_label", "suite", "db_filter", "oracle_evidence",
        "dataset_sha256", "dataset_count", "question_ids",
        "db_root", "base_url", "endpoint", "max_questions", "generation_retries",
        "concurrency", "http_retries", "http_timeout_seconds", "sql_timeout_seconds",
        "agent_source_sha256", "git_commit", "dialect",
    )
    if args.resume:
        if not output_path.exists() or not manifest_path.is_file():
            raise SystemExit("--resume 要求 prediction output 和 manifest.json 同时存在")
        previous = json.loads(manifest_path.read_text(encoding="utf-8"))
        mismatches = [key for key in comparable if previous.get(key) != manifest.get(key)]
        if mismatches:
            raise SystemExit("拒绝续跑：manifest 不一致：" + ", ".join(mismatches))
        return manifest_path

    if output_path.exists() or manifest_path.exists():
        raise SystemExit("输出已存在；为防止混入旧模型结果，请换 --output，或显式 --resume")
    output_path.parent.mkdir(parents=True, exist_ok=True)
    manifest_path.write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    output_path.touch()
    return manifest_path


def load_done(output_path: Path, only_success: bool) -> set[str]:
    done: set[str] = set()
    if not output_path.exists():
        return done

    with output_path.open("r", encoding="utf-8") as file:
        for line in file:
            try:
                record = json.loads(line)
            except json.JSONDecodeError:
                continue
            if not isinstance(record, dict) or record.get("question_id") is None:
                continue
            if only_success and record.get("error"):
                continue
            done.add(str(record["question_id"]))
    return done


def load_predictions(output_path: Path) -> dict[str, dict[str, Any]]:
    records: dict[str, dict[str, Any]] = {}
    if not output_path.exists():
        return records

    with output_path.open("r", encoding="utf-8") as file:
        for line in file:
            try:
                record = json.loads(line)
            except json.JSONDecodeError:
                continue
            if not isinstance(record, dict):
                continue
            question_id = str(record.get("question_id", ""))
            if question_id:
                records[question_id] = record
    return dict(sorted(records.items(), key=lambda item: question_sort_key(item[0])))


def question_sort_key(question_id: str) -> tuple[int, int] | tuple[int, str]:
    try:
        return (0, int(question_id))
    except (TypeError, ValueError):
        return (1, str(question_id))


def append_prediction(output_path: Path, question_id: str, db_id: str,
                      sql: str, error: str = "", duration_ms: int = 0,
                      generation_attempts: int = 1, workflow_trace: dict[str, Any] | None = None) -> None:
    record: dict[str, Any] = {
        "question_id": question_id,
        "db_id": db_id,
        "pred": sql,
        "duration_ms": duration_ms,
        "generation_attempts": generation_attempts,
    }
    if error:
        record["error"] = error
    if workflow_trace is not None:
        record["workflow_trace"] = workflow_trace

    with WRITE_LOCK:
        with output_path.open("a", encoding="utf-8") as file:
            file.write(json.dumps(record, ensure_ascii=False) + "\n")


def sqlite_path(db_root: Path, db_id: str) -> Path:
    return db_root / db_id / f"{db_id}.sqlite"


def post_json(url: str, payload: dict[str, Any], timeout: float) -> dict[str, Any]:
    request = urllib.request.Request(
        url,
        data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(request, timeout=timeout) as response:
        result = json.loads(response.read().decode("utf-8"))
    if not isinstance(result, dict):
        raise ValueError("evaluation API must return a JSON object")
    return result


def call_eval(args: argparse.Namespace, payload: dict[str, Any]) -> dict[str, Any]:
    url = args.base_url.rstrip("/") + args.endpoint
    last_error: Exception | None = None
    for attempt in range(args.retry + 1):
        try:
            return post_json(url, payload, args.timeout)
        except urllib.error.HTTPError as exc:
            raise RuntimeError(f"evaluation API returned HTTP {exc.code}") from exc
        except (TimeoutError, socket.timeout) as exc:
            raise RuntimeError(f"evaluation API timed out after {args.timeout}s; request not retried") from exc
        except urllib.error.URLError as exc:
            if isinstance(exc.reason, (TimeoutError, socket.timeout)):
                raise RuntimeError(
                    f"evaluation API timed out after {args.timeout}s; request not retried"
                ) from exc
            last_error = exc
            if attempt < args.retry:
                time.sleep(2**attempt)
    raise RuntimeError(f"evaluation API failed: {last_error}") from last_error


def process_question(row: dict[str, Any], args: argparse.Namespace,
                     output_path: Path) -> tuple[str, bool, int]:
    question_id = row["question_id"]
    db_id = str(row["db_id"])
    started = time.monotonic()
    database_path = sqlite_path(Path(args.db_root), db_id)
    if not database_path.is_file():
        error = f"SQLite database not found: {database_path}"
        duration_ms = int((time.monotonic() - started) * 1000)
        append_prediction(output_path, question_id, db_id, "", error, duration_ms, 0)
        return question_id, False, duration_ms

    payload = {
        "questionId": question_id,
        "dbId": db_id,
        "question": str(row["question"]),
        "evidence": "" if args.no_evidence else str(row["evidence"] or ""),
        "sqlitePath": str(database_path),
    }

    last_error = ""
    last_duration_ms = 0
    workflow_trace = None
    for attempt in range(args.generation_retries + 1):
        try:
            response = call_eval(args, payload)
        except Exception as exc:
            duration_ms = int((time.monotonic() - started) * 1000)
            append_prediction(output_path, question_id, db_id, "", str(exc), duration_ms, attempt + 1)
            return question_id, False, duration_ms

        sql = str(response.get("sql") or "").strip()
        trace = response.get("workflowTrace")
        workflow_trace = trace if isinstance(trace, dict) else None
        success = bool(response.get("success"))
        last_error = "" if success else str(response.get("error") or "")
        last_duration_ms = int(response.get("durationMs") or 0)
        if success and sql:
            append_prediction(output_path, question_id, db_id, sql, "", last_duration_ms, attempt + 1,
                              workflow_trace)
            return question_id, True, last_duration_ms
        if not sql and not last_error:
            last_error = "agent returned blank SQL"
        elif not success and not last_error:
            last_error = "agent reported failure"

        if workflow_trace is None and "blank SQL" in last_error and attempt < args.generation_retries:
            time.sleep(1)
            continue
        break

    duration_ms = int((time.monotonic() - started) * 1000)
    append_prediction(output_path, question_id, db_id, "", last_error, duration_ms,
                      attempt + 1, workflow_trace)
    return question_id, False, last_duration_ms or duration_ms


def execute_sql(database_path: Path, sql: str, timeout_seconds: float) -> SqlResult:
    if not sql.strip():
        return SqlResult(False, set(), 0, "EMPTY_SQL")
    if not database_path.is_file():
        return SqlResult(False, set(), 0, f"DATABASE_NOT_FOUND: {database_path}")

    connection = None
    timed_out = False
    try:
        database_uri = database_path.resolve().as_uri() + "?mode=ro&immutable=1"
        connection = sqlite3.connect(
            database_uri, uri=True, timeout=min(timeout_seconds, 30.0)
        )
        connection.execute("PRAGMA query_only=ON")
        deadline = time.monotonic() + timeout_seconds

        def interrupt_when_timeout() -> int:
            nonlocal timed_out
            if time.monotonic() > deadline:
                timed_out = True
                return 1
            return 0

        connection.set_progress_handler(interrupt_when_timeout, 1000)
        rows = connection.execute(sql).fetchall()
        return SqlResult(True, set(rows), len(rows), "")
    except Exception as exc:
        error = f"TIMEOUT after {timeout_seconds}s" if timed_out else f"{type(exc).__name__}: {exc}"
        return SqlResult(False, set(), 0, error)
    finally:
        if connection is not None:
            connection.close()


def evaluate_predictions(args: argparse.Namespace, dataset: list[dict[str, Any]],
                         output_path: Path) -> list[dict[str, Any]]:
    predictions = load_predictions(output_path)
    cases: list[dict[str, Any]] = []

    for row in dataset:
        question_id = row["question_id"]
        prediction = predictions.get(question_id)
        predicted_sql = str(prediction.get("pred") or "") if prediction else ""
        gold_sql = str(row.get("SQL") or "")
        db_id = str(row["db_id"])
        database_path = sqlite_path(Path(args.db_root), db_id)

        predicted = execute_sql(database_path, predicted_sql, args.sql_timeout)
        gold = execute_sql(database_path, gold_sql, args.sql_timeout)
        correct = predicted.ok and gold.ok and predicted.rows == gold.rows
        trace = prediction.get("workflow_trace") if prediction else None
        first_correct = None
        pool_correct = None
        if trace is not None and gold.ok:
            first_correct = False
            attempts = trace.get("attempts") or []
            if attempts and attempts[0].get("resultRows") is not None:
                first_sql = str(attempts[0].get("sql") or "").strip()
                first = predicted if first_sql == predicted_sql else execute_sql(
                    database_path, first_sql, args.sql_timeout)
                first_correct = first.ok and first.rows == gold.rows
            if trace.get("secondCandidateEnabled"):
                pool_correct = first_correct or correct
                if not pool_correct:
                    for attempt in attempts:
                        if attempt.get("phase") != "ALTERNATE" or attempt.get("resultRows") is None:
                            continue
                        alternative = execute_sql(database_path, str(attempt.get("sql") or ""), args.sql_timeout)
                        pool_correct = alternative.ok and alternative.rows == gold.rows
        cases.append({
            "question_id": question_id,
            "db_id": db_id,
            "difficulty": str(row.get("difficulty") or ""),
            "question": str(row.get("question") or ""),
            "evidence": str(row.get("evidence") or ""),
            "predicted_sql": predicted_sql,
            "gold_sql": gold_sql,
            "generation_error": str(prediction.get("error") or "") if prediction else "MISSING_PREDICTION",
            "predicted": predicted,
            "gold": gold,
            "correct": correct,
            "workflow_trace": trace,
            "first_correct": first_correct,
            "candidate_pool_correct": pool_correct,
        })
    return cases


def workflow_summary(cases: list[dict[str, Any]]) -> dict[str, Any] | None:
    traces = [case["workflow_trace"] for case in cases if case.get("workflow_trace") is not None]
    if not traces:
        return None
    comparable = [case for case in cases if case.get("first_correct") is not None]
    summary = {
        "traced_questions": len(traces),
        "scored_questions": len(comparable),
        "first_correct": sum(case["first_correct"] for case in comparable),
        "final_correct": sum(case["correct"] for case in comparable),
        "wrong_to_right": sum(not case["first_correct"] and case["correct"] for case in comparable),
        "right_to_wrong": sum(case["first_correct"] and not case["correct"] for case in comparable),
        "model_calls": sum(int(trace.get("modelCalls") or 0) for trace in traces),
        "repair_calls": sum(
            sum(attempt.get("phase") == "REPAIR" for attempt in trace.get("attempts", []))
            if any("phase" in attempt for attempt in trace.get("attempts", []))
            else max(0, int(trace.get("modelCalls") or 0) - 1) for trace in traces
        ),
        "input_tokens": sum(int(trace.get("inputTokens") or 0) for trace in traces),
        "output_tokens": sum(int(trace.get("outputTokens") or 0) for trace in traces),
        "stop_reasons": dict(Counter(trace.get("stopReason") or "UNKNOWN" for trace in traces)),
        "diagnostics": dict(Counter(diagnostic["rule"] for trace in traces
                                    for attempt in trace.get("attempts", [])
                                    for diagnostic in attempt.get("diagnostics", []))),
    }
    enabled = [case for case in comparable if case["workflow_trace"].get("secondCandidateEnabled")]
    if enabled:
        considered = [case for case in enabled if case["workflow_trace"].get("selection")]
        phases = Counter(attempt.get("phase") for case in enabled for attempt in case["workflow_trace"].get("attempts", []))
        gains = sum(not case["first_correct"] and case["correct"] for case in considered)
        losses = sum(case["first_correct"] and not case["correct"] for case in considered)
        net = gains - losses
        summary["candidate_selection"] = {
            "enabled_questions": len(enabled), "triggered_questions": len(considered),
            "first_correct": sum(case["first_correct"] for case in enabled),
            "pool_correct": sum(bool(case.get("candidate_pool_correct")) for case in enabled),
            "final_correct": sum(case["correct"] for case in enabled),
            "selected_alternate": sum(case["workflow_trace"]["selection"]["selectedAttempt"] == 2 for case in considered),
            "alternate_calls": phases["ALTERNATE"], "comparison_calls": phases["COMPARISON"],
            "wrong_to_right": gains, "right_to_wrong": losses,
            "extra_calls_per_net_correct": round((phases["ALTERNATE"] + phases["COMPARISON"]) / net, 2)
            if net > 0 else None,
        }
    return summary


def score_summary(cases: list[dict[str, Any]]) -> dict[str, dict[str, float | int]]:
    levels = ("simple", "moderate", "challenging")
    summary: dict[str, dict[str, float | int]] = {}
    for level in levels + ("total",):
        selected = cases if level == "total" else [case for case in cases if case["difficulty"] == level]
        correct_count = sum(bool(case["correct"]) for case in selected)
        summary[level] = {
            "count": len(selected),
            "correct": correct_count,
            "ex": correct_count * 100.0 / len(selected) if selected else 0.0,
        }
    return summary


def table_text(value: Any) -> str:
    return str(value or "-").replace("|", "\\|").replace("\n", " ")


def sql_block(sql: str) -> str:
    return f"```sql\n{sql or '-- EMPTY SQL --'}\n```"


def format_duration(milliseconds: int) -> str:
    total_seconds = milliseconds / 1000
    if total_seconds < 60:
        return f"{total_seconds:.1f}s"
    minutes, seconds = divmod(int(total_seconds), 60)
    return f"{minutes}m{seconds:02d}s"


def write_official_predictions(cases: list[dict[str, Any]], output_path: Path) -> Path:
    official_path = output_path.parent / "predictions.official.json"
    payload = {
        str(case["question_id"]): (case["predicted_sql"] or " ")
        + OFFICIAL_SEPARATOR + str(case["db_id"])
        for case in sorted(cases, key=lambda item: question_sort_key(item["question_id"]))
    }
    official_path.write_text(
        json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    return official_path


def write_official_gold(cases: list[dict[str, Any]], output_path: Path) -> Path:
    gold_path = output_path.parent / "gold.official.sql"
    lines = [
        str(case["gold_sql"]).replace("\r", " ").replace("\n", " ").strip()
        + "\t" + str(case["db_id"])
        for case in sorted(cases, key=lambda item: question_sort_key(item["question_id"]))
    ]
    gold_path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return gold_path


def write_report(args: argparse.Namespace, cases: list[dict[str, Any]],
                 output_path: Path) -> Path:
    summary = score_summary(cases)
    workflow = workflow_summary(cases)
    predictions = load_predictions(output_path)
    report_path = output_path.with_suffix(".report.md")
    failed = [case for case in cases if case["generation_error"]]
    wrong = [case for case in cases if not case["correct"]]
    duration_ms = sum(
        int(predictions.get(case["question_id"], {}).get("duration_ms") or 0)
        for case in cases
    )
    generation_attempts = sum(
        int(predictions.get(case["question_id"], {}).get("generation_attempts") or 0)
        for case in cases
    )
    official_path = write_official_predictions(cases, output_path)
    gold_path = write_official_gold(cases, output_path)

    lines = [
        "# BIRD 评测报告",
        "",
        f"- 生成时间：{datetime.now():%Y-%m-%d %H:%M:%S}",
        f"- 数据文件：`{args.dataset_file}`",
        f"- 数据库目录：`{args.db_root}`",
        f"- 评测接口：`{args.endpoint}`",
        f"- 模型标识：`{args.model_label or 'UNSPECIFIED'}`",
        f"- 运行标签：`{args.run_label or '-'}`",
        f"- 数据集：`{args.suite}`",
        f"- Oracle evidence：`{'disabled' if args.no_evidence else 'enabled'}`",
        f"- Agent blank-SQL 重跑预算：`{args.generation_retries}`",
        f"- 官方格式预测：`{official_path}`",
        f"- 官方格式金标：`{gold_path}`",
        "",
        "## 分数",
        "",
        "| 难度 | 题数 | 正确题数 | EX |",
        "| --- | ---: | ---: | ---: |",
    ]
    for level in ("simple", "moderate", "challenging", "total"):
        item = summary[level]
        lines.append(f"| {level} | {item['count']} | {item['correct']} | {item['ex']:.2f} |")

    lines.extend(["", "## 分数据库", "", "| 数据库 | 题数 | 正确 | EX |", "| --- | ---: | ---: | ---: |"])
    by_database = {}
    for db_id in sorted({case["db_id"] for case in cases}):
        subset = [case for case in cases if case["db_id"] == db_id]
        correct = sum(case["correct"] for case in subset)
        by_database[db_id] = {"count": len(subset), "correct": correct,
                              "ex": round(100 * correct / len(subset), 2)}
        lines.append(f"| {db_id} | {len(subset)} | {correct} | {by_database[db_id]['ex']:.2f} |")

    report_json = output_path.parent / "evaluation_report.json"
    report_json.write_text(json.dumps({
        "suite": args.suite,
        "dataset_sha256": sha256_file(Path(args.dataset_file)),
        "oracle_evidence": not args.no_evidence,
        "model_label": args.model_label or "UNSPECIFIED",
        "by_difficulty": summary,
        "by_database": by_database,
        "generation_failures": len(failed),
        **({"workflow": workflow} if workflow is not None else {}),
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    lines.extend([
        "",
        "## 运行摘要",
        "",
        f"- 评分题数：{len(cases)}",
        f"- 生成失败：{len(failed)}",
        f"- 错题数量：{len(wrong)}",
        f"- Agent 生成尝试总数：{generation_attempts}",
    ])
    if duration_ms:
        lines.append(f"- 生成 SQL 累计耗时：{format_duration(duration_ms)}（并发执行，非墙钟时间）")

    if workflow is not None:
        lines.extend([
            "", "## SQL 工作流", "",
            f"- 追踪记录：{workflow['traced_questions']} 题，明细见 `{output_path.name}`。",
            f"- 初稿与最终结果：{workflow['first_correct']} → {workflow['final_correct']} 题正确"
            f"（可比较 {workflow['scored_questions']} 题）。",
            f"- 错转对 {workflow['wrong_to_right']}，对转错 {workflow['right_to_wrong']}。",
            f"- 模型调用 {workflow['model_calls']} 次，修复调用 {workflow['repair_calls']} 次。",
            f"- 输入 {workflow['input_tokens']:,} tokens，输出 {workflow['output_tokens']:,} tokens。",
        ])
        selection = workflow.get("candidate_selection")
        if selection is not None:
            lines.extend([
                f"- 第二候选触发 {selection['triggered_questions']}/{selection['enabled_questions']} 题，"
                f"新增生成 {selection['alternate_calls']} 次，分歧比较 {selection['comparison_calls']} 次。",
                f"- 首稿 / 候选池 / 最终正确题数：{selection['first_correct']} / "
                f"{selection['pool_correct']} / {selection['final_correct']}。"
                f"触发题错转对 {selection['wrong_to_right']}，对转错 {selection['right_to_wrong']}。",
            ])
            if selection["extra_calls_per_net_correct"] is not None:
                lines.append(f"- 每净增一道正确题的额外调用：{selection['extra_calls_per_net_correct']} 次。")
        for label, key in (("停止原因", "stop_reasons"), ("诊断规则", "diagnostics")):
            counts = ", ".join(f"`{name}` × {count}" for name, count in sorted(workflow[key].items()))
            if counts:
                lines.append(f"- {label}：{counts}")

    lines.extend(["", "## 生成失败", ""])
    if failed:
        lines.extend(["| question_id | db_id | 失败原因 |", "| --- | --- | --- |"])
        for case in failed:
            lines.append(
                f"| {case['question_id']} | {case['db_id']} "
                f"| {table_text(case['generation_error'])} |"
            )
    else:
        lines.append("无。")

    lines.extend(["", "## 错题分析", ""])
    if not wrong:
        lines.append("无错题。")
    for case in wrong:
        predicted = case["predicted"]
        gold = case["gold"]
        lines.extend([
            f"### question_id={case['question_id']}",
            "",
            f"- 数据库：`{case['db_id']}`",
            f"- 难度：`{case['difficulty']}`",
            f"- 问题：{table_text(case['question'])}",
            f"- Evidence：{table_text(case['evidence'])}",
            "",
            "预测 SQL：",
            "",
            sql_block(case["predicted_sql"]),
            "",
            "标准 SQL：",
            "",
            sql_block(case["gold_sql"]),
            "",
        ])
        if predicted.error:
            lines.append(f"- 预测执行：`{table_text(predicted.error)}`")
        else:
            lines.append(f"- 预测执行：成功，{predicted.row_count} 行")
        if gold.error:
            lines.append(f"- 标准执行：`{table_text(gold.error)}`")
        else:
            lines.append(f"- 标准执行：成功，{gold.row_count} 行")
        trace = case.get("workflow_trace")
        if trace is not None:
            lines.append(f"- 工作流停止原因：`{table_text(trace.get('stopReason'))}`")
            for attempt in trace.get("attempts", []):
                for diagnostic in attempt.get("diagnostics", []):
                    lines.append(f"- 第 {attempt['number']} 次 · `{table_text(diagnostic['rule'])}` "
                                 f"{table_text(diagnostic.get('message'))}")
        lines.append("")

    report_path.write_text("\n".join(lines).rstrip() + "\n", encoding="utf-8")
    print(f"[eval] report: {report_path}")
    return report_path


def select_questions(dataset: list[dict[str, Any]], args: argparse.Namespace) -> list[dict[str, Any]]:
    if args.question_ids_file:
        if args.db_filter or args.max_questions:
            raise SystemExit("--question-ids-file 不能与 --db-filter 或 --max-questions 同用")
        path = Path(args.question_ids_file)
        try:
            lines = path.read_text(encoding="utf-8-sig").splitlines()
        except OSError as exc:
            raise SystemExit(f"无法读取题号文件：{path}") from exc
        ids = [line.strip() for line in lines if line.strip() and not line.lstrip().startswith("#")]
        wanted = set(ids)
        if not ids or len(wanted) != len(ids):
            raise SystemExit("题号文件为空或包含重复题号")
        unknown = sorted(wanted - {row["question_id"] for row in dataset})
        if unknown:
            raise SystemExit("题号文件包含未知题号：" + ", ".join(unknown))
        return [row for row in dataset if row["question_id"] in wanted]
    filtered = [row for row in dataset if not args.db_filter or row["db_id"] == args.db_filter]
    if not filtered:
        raise SystemExit(f"db-filter 没有匹配题目：{args.db_filter}")
    return filtered[: args.max_questions] if args.max_questions > 0 else filtered


def run(args: argparse.Namespace) -> int:
    if args.rerun_failed and not args.resume:
        raise SystemExit("--rerun-failed 只能与 --resume 一起使用")
    if args.evaluate_only and (args.resume or args.rerun_failed or args.check_data or not args.output):
        raise SystemExit("--evaluate-only 必须提供 --output，且不能与 --resume/--check-data 同用")
    input_json, db_root = resolve_inputs(args)
    output_path = Path(args.output).resolve() if args.output else default_output_path().resolve()
    args.dataset_file = str(input_json)
    args.db_root = str(db_root)

    dataset = load_dataset(input_json)
    check_dataset(dataset, db_root, args.suite)
    selected = select_questions(dataset, args)
    if args.check_data:
        print(f"[check] suite={args.suite} questions={len(dataset)} selected={len(selected)}")
        print(f"[check] dataset={input_json} sha256={sha256_file(input_json)}")
        print(f"[check] db-root={db_root} databases={len({row['db_id'] for row in dataset})}")
        print(f"[check] difficulty={dict(Counter(row['difficulty'] for row in dataset))}")
        return 0

    manifest = build_manifest(args, input_json, db_root, selected, output_path)
    if args.evaluate_only:
        manifest_path = output_path.parent / "manifest.json"
        if not output_path.is_file() or not manifest_path.is_file():
            raise SystemExit("--evaluate-only 需要已有 prediction JSONL 和 manifest.json")
        previous = json.loads(manifest_path.read_text(encoding="utf-8"))
        for field in ("dataset_sha256", "suite", "db_root", "db_filter", "max_questions", "question_ids"):
            if previous.get(field) != manifest[field]:
                raise SystemExit(f"--evaluate-only 与已有运行配置不符：{field}")
        args.model_label = previous.get("model_label", "UNSPECIFIED")
        args.no_evidence = not previous.get("oracle_evidence", True)
        args.generation_retries = previous.get("generation_retries", 0)
        cases = evaluate_predictions(args, selected, output_path)
        write_report(args, cases, output_path)
        return 0
    manifest_path = prepare_manifest(args, manifest, output_path)
    done = load_done(output_path, only_success=args.rerun_failed) if args.resume else set()
    todo = [row for row in selected if row["question_id"] not in done]

    print(f"[runner] dataset={input_json}")
    print(f"[runner] db-root={db_root}")
    print(f"[runner] output={output_path}")
    print(f"[runner] manifest={manifest_path}")
    print(f"[runner] selected={len(selected)} todo={len(todo)} skipped={len(selected) - len(todo)}")

    success = 0
    started = time.monotonic()
    if todo:
        with ThreadPoolExecutor(max_workers=args.concurrency) as executor:
            futures = [executor.submit(process_question, row, args, output_path) for row in todo]
            for index, future in enumerate(as_completed(futures), start=1):
                question_id, ok, duration_ms = future.result()
                success += int(ok)
                status = "成功" if ok else "失败"
                print(f"[runner] [{index}/{len(todo)}] qid={question_id} {status} 耗时={duration_ms / 1000:.1f}s")

    cases = evaluate_predictions(args, selected, output_path)
    write_report(args, cases, output_path)
    elapsed = time.monotonic() - started
    print(f"[runner] 完成 | 生成成功={success} 生成失败={len(todo) - success} 总耗时={elapsed:.1f}s")
    return 0 if success == len(todo) else 2


if __name__ == "__main__":
    sys.exit(run(parse_args()))
