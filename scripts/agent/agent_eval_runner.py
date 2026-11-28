#!/usr/bin/env python3
"""DataAgent 业务评测 runner（协议与 bird_eval_runner.py 保持统一）。

流程：按题推进，一题的 runs 并发走生产链路（/agent/stream 流式问答）→
每遍跑完立即调 /agent/eval/judge（LLM-as-Judge，四维度 rubric 档位分）判分 →
该题全部遍次完成后出小结，再进下一题 → 最终输出报告。
通过率/平均分同口径（先单题再跨题平均，平均分剔除运行失败题次）、全对率三个指标一起看。

--output 的 JSONL 是唯一状态文件：每行一次运行（pred 与判分结果同存，同 key 后行覆盖前行），
已成功的 (question_id, run) 跳过，--rerun-failed 只重跑失败的；删记录即可强制重跑。
多轮题的 question 是数组：按序逐轮发问（同一 conversationId），裁判收到完整对话记录。

用法：
    python agent_eval_runner.py                       # 全量跑 + 判分 + 报告
    python agent_eval_runner.py --runs 3              # 每题独立跑 3 次（稳定性）
    python agent_eval_runner.py --rerun-failed        # 重跑失败题
    python agent_eval_runner.py --ids 23,27           # 只跑指定题
    python agent_eval_runner.py --judge-only          # 只判分已有结果出报告
"""

from __future__ import annotations

import argparse
import json
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor, as_completed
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
WRITE_LOCK = threading.Lock()

# 测试账号（sys_user 明文口令）；--password 可整体覆盖
ACCOUNTS = {"admin": "123456", "sh_sales": "123456"}


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="DataAgent 业务评测 runner")
    parser.add_argument("--base-url", default="http://127.0.0.1:8889",
                        help="DataAgent service address")
    parser.add_argument("--endpoint", default="/agent/stream",
                        help="agent chat API path")
    parser.add_argument("--dataset", default=str(SCRIPT_DIR / "dataset.jsonl"),
                        help="评测集 JSONL（build_dataset.py 生成）")
    parser.add_argument("--output", default=str(SCRIPT_DIR / "report" / "agent_results.jsonl"),
                        help="结果 JSONL（运行 + 判分），也是断点续跑状态")
    parser.add_argument("--runs", type=int, default=1,
                        help="每题独立运行次数")
    parser.add_argument("--ids", default="",
                        help="只评测指定题号，逗号分隔，如 23,27；空为全部")
    parser.add_argument("--max-questions", type=int, default=0,
                        help="evaluate the first N questions; 0 means all")
    parser.add_argument("--concurrency", type=int, default=5,
                        help="收尾补判的并发数（运行阶段固定按题内并发）")
    parser.add_argument("--timeout", type=float, default=300.0,
                        help="HTTP timeout in seconds")
    parser.add_argument("--retry", type=int, default=2,
                        help="HTTP retry count with exponential backoff")
    parser.add_argument("--rerun-failed", action="store_true",
                        help="rerun failed questions from the prediction file")
    parser.add_argument("--password", default="",
                        help="覆盖所有测试账号的登录口令")
    parser.add_argument("--judge-only", action="store_true",
                        help="跳过运行阶段，只对已有结果判分出报告")
    return parser.parse_args()


# ────────────── HTTP 基础 ──────────────

def post_json(url: str, payload: dict[str, Any], token: str, timeout: float,
              headers: dict[str, str] | None = None) -> dict[str, Any]:
    all_headers = {"Content-Type": "application/json"}
    if token:
        all_headers["satoken"] = token
    if headers:
        all_headers.update(headers)
    request = urllib.request.Request(
        url, data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
        headers=all_headers, method="POST")
    with urllib.request.urlopen(request, timeout=timeout) as response:
        result = json.loads(response.read().decode("utf-8"))
    if not isinstance(result, dict):
        raise ValueError("API must return a JSON object")
    return result


def get_json(url: str, token: str, timeout: float) -> dict[str, Any]:
    request = urllib.request.Request(url, headers={"satoken": token} if token else {})
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return json.loads(response.read().decode("utf-8"))


def login(args: argparse.Namespace, username: str) -> str:
    body = post_json(f"{args.base_url.rstrip('/')}/auth/login",
                     {"username": username,
                      "password": args.password or ACCOUNTS.get(username, "")},
                     token="", timeout=30)
    if body.get("code") != 200:
        raise RuntimeError(f"登录失败 {username}: {body}")
    return body["data"]["token"]


# ────────────── 运行阶段：流式问答 + 取最终回答 ──────────────

def ask_agent(args: argparse.Namespace, token: str, queries: list[str]) -> tuple[str, str, int]:
    """新开会话 → 逐轮消费 SSE 流到结束（同一 conversationId 多轮续问）→
    会话详情取最后一轮 answer。返回 (answer, cid, duration_ms)。"""
    cid = f"eval_{uuid.uuid4().hex[:12]}"
    url = args.base_url.rstrip("/") + args.endpoint
    started = time.monotonic()

    for query in queries:
        payload = {"query": query, "conversationId": cid, "online": False}
        request = urllib.request.Request(
            url, data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
            headers={"Content-Type": "application/json", "satoken": token}, method="POST")
        with urllib.request.urlopen(request, timeout=args.timeout) as response:
            while response.read(64 * 1024):  # 消费到流结束即 Agent 执行完成
                pass
    duration_ms = int((time.monotonic() - started) * 1000)

    for i in range(5):  # 会话落库可能有短暂延迟
        try:
            body = get_json(f"{args.base_url.rstrip('/')}/session/{cid}", token, 30)
            messages = (body.get("data") or {}).get("messages") or []
            if len(messages) >= len(queries) and messages[len(queries) - 1].get("answer"):
                # 组装完整多轮对话记录：每一轮的用户问题与 Agent 回答都交给裁判
                transcript = "\n\n".join(
                    f"第{n}轮\n用户：{m.get('question')}\nAgent：{m.get('answer') or '(空)'}"
                    for n, m in enumerate(messages[:len(queries)], start=1))
                return transcript, cid, duration_ms
        except (urllib.error.URLError, ValueError):
            pass
        time.sleep(1 + i)
    raise RuntimeError(f"会话详情获取失败或 answer 为空: {cid}")


def append_prediction(output_path: Path, record: dict[str, Any]) -> None:
    with WRITE_LOCK:
        with output_path.open("a", encoding="utf-8") as file:
            file.write(json.dumps(record, ensure_ascii=False) + "\n")


def process_question(args: argparse.Namespace, tokens: dict[str, str],
                     row: dict[str, Any], run: int,
                     output_path: Path) -> tuple[str, int, bool, int, bool, float]:
    """跑一遍 → 落盘运行记录 → 立即 LLM 判分再落盘（随时中断都有已判好的成绩）。"""
    question_id = str(row["question_id"])
    role = str(row.get("run_role") or "admin")
    last_error = ""
    for attempt in range(args.retry + 1):
        try:
            queries = question_queries(row)
            answer, cid, duration_ms = ask_agent(args, tokens[role], queries)
            record = {"question_id": question_id, "run": run, "run_role": role,
                      "pred": answer, "conversation_id": cid, "duration_ms": duration_ms}
            append_prediction(output_path, record)
            judge_passed, total_score = judge_and_save(args, row, record, output_path)
            return question_id, run, True, duration_ms, judge_passed, total_score
        except Exception as exc:
            last_error = str(exc)
            if attempt < args.retry:
                time.sleep(2 ** attempt)
    duration_ms = 0
    record = {"question_id": question_id, "run": run, "run_role": role,
              "pred": "", "conversation_id": "", "duration_ms": duration_ms,
              "error": last_error}
    append_prediction(output_path, record)
    judge_and_save(args, row, record, output_path)
    return question_id, run, False, duration_ms, False, 0.0


# ────────────── 判分阶段：服务端 LLM-as-Judge（/agent/eval/judge） ──────────────

def judge_one(args: argparse.Namespace, question: str, gold: str, answer: str) -> dict[str, Any]:
    """调服务端判分接口：四维度 0-5 档位分 + 程序算的加权总分与通过判定。"""
    body = post_json(f"{args.base_url.rstrip('/')}/agent/eval/judge", {
        "question": question,
        "goldAnswer": gold,
        "agentAnswer": answer,
    }, token="", timeout=args.timeout)
    if not body.get("success"):
        raise RuntimeError(f"判分接口失败: {body.get('error')}")
    return {
        "pass": bool(body["pass"]),
        "scores": {"correctness": body["correctness"], "completeness": body["completeness"],
                   "relevance": body["relevance"], "logic": body["logic"]},
        "total_score": float(body["totalScore"]),
        "reason": str(body.get("reason") or ""),
    }


def judge_record(args: argparse.Namespace, row: dict[str, Any],
                 record: dict[str, Any]) -> dict[str, Any]:
    """对一条运行记录出判决：运行失败直接不通过，否则调服务端裁判。"""
    if record.get("error") or not record.get("pred"):
        return {"pass": False, "scores": None, "total_score": 0.0,
                "reason": f"运行失败: {record.get('error') or 'answer为空'}"}
    return judge_one(args, question_text(row), str(row["gold_answer"]), str(record["pred"]))


def judge_and_save(args: argparse.Namespace, row: dict[str, Any],
                   record: dict[str, Any], output_path: Path) -> tuple[bool, float]:
    """立即判分并落盘（同 key 追加、后行覆盖前行）；裁判调用异常时留给收尾补判。"""
    try:
        judge = judge_record(args, row, record)
    except Exception as exc:
        print(f"[runner] qid={record['question_id']} run={record.get('run')} 判分调用失败（收尾补判）: {exc}")
        return False, 0.0
    append_prediction(output_path, {**record, "judge": judge})
    return bool(judge["pass"]), float(judge.get("total_score") or 0.0)


def complete_judgments(args: argparse.Namespace, dataset: list[dict[str, Any]],
                       records: dict[tuple[str, int], dict[str, Any]],
                       output_path: Path) -> list[dict[str, Any]]:
    """补齐缺失的判决并重写状态文件（同 key 去重，后行覆盖前行）。

    范围外（--ids/--max-questions 未选中）的记录原样留在状态文件里，
    不参与本次判分与报告，避免子集运行截断掉其它题的既有记录。
    """
    row_by_id = {str(r["question_id"]): r for r in dataset}
    final: dict[tuple[str, int], dict[str, Any]] = {}
    untouched: dict[tuple[str, int], dict[str, Any]] = {}
    missing: list[tuple[str, int]] = []
    for key, record in records.items():
        if key[0] not in row_by_id:
            untouched[key] = record
            continue
        final[key] = record
        if not record.get("judge"):
            missing.append(key)

    if missing:
        print(f"[eval] 补判 {len(missing)} 条")
        with ThreadPoolExecutor(max_workers=args.concurrency) as executor:
            futures = {executor.submit(judge_record, args, row_by_id[k[0]], records[k]): k
                       for k in missing}
            for future in as_completed(futures):
                key = futures[future]
                try:
                    judge = future.result()
                except Exception as exc:
                    print(f"[eval] 补判失败（保留待下次）: {exc}")
                    continue
                final[key] = {**records[key], "judge": judge}

    ordered = sorted([*final.values(), *untouched.values()],
                     key=lambda r: (int(r["question_id"]), int(r.get("run") or 1)))
    with WRITE_LOCK:
        with output_path.open("w", encoding="utf-8") as file:
            for r in ordered:
                file.write(json.dumps(r, ensure_ascii=False) + "\n")
    return list(final.values())


# ────────────── 汇总与报告 ──────────────

def dataset_by_id(dataset: list[dict[str, Any]], question_id: str) -> dict[str, Any]:
    for row in dataset:
        if str(row["question_id"]) == question_id:
            return row
    raise KeyError(question_id)


def question_text(row: dict[str, Any]) -> str:
    """题目文本：多轮题按轮次渲染，单轮题原样返回（给裁判与报告用）。"""
    question = row["question"]
    if isinstance(question, list):
        return "\n".join(f"第{n}轮：{str(t)}" for n, t in enumerate(question, start=1))
    return str(question)


def question_queries(row: dict[str, Any]) -> list[str]:
    """要发给 Agent 的轮次列表：多轮题 question 本身就是按序数组。"""
    question = row["question"]
    return [str(t) for t in question] if isinstance(question, list) else [str(question)]


def load_dataset(dataset_path: Path) -> list[dict[str, Any]]:
    rows = [json.loads(line) for line in
            dataset_path.read_text(encoding="utf-8").splitlines() if line.strip()]
    required = {"question_id", "difficulty", "question", "run_role", "gold_sql", "gold_answer"}
    for index, row in enumerate(rows):
        if not required.issubset(row):
            missing = sorted(required - set(row))
            raise SystemExit(f"Invalid dataset row {index}, missing fields: {missing}")
    return rows


def load_done(output_path: Path, rerun_failed: bool) -> set[tuple[str, int]]:
    done: set[tuple[str, int]] = set()
    if not output_path.exists():
        return done
    for line in output_path.read_text(encoding="utf-8").splitlines():
        try:
            record = json.loads(line)
        except json.JSONDecodeError:
            continue
        if record.get("question_id") is None:
            continue
        if rerun_failed and record.get("error"):
            continue
        done.add((str(record["question_id"]), int(record.get("run") or 1)))
    return done


def load_records(output_path: Path) -> dict[tuple[str, int], dict[str, Any]]:
    """读状态文件（追加式），同 key 后写的覆盖先写的。"""
    records: dict[tuple[str, int], dict[str, Any]] = {}
    if not output_path.exists():
        return records
    for line in output_path.read_text(encoding="utf-8").splitlines():
        try:
            record = json.loads(line)
        except json.JSONDecodeError:
            continue
        if record.get("question_id") is not None:
            records[(str(record["question_id"]), int(record.get("run") or 1))] = record
    return records


def table_text(value: Any) -> str:
    return str(value or "-").replace("|", "\\|").replace("\n", " ")


def format_duration(milliseconds: int) -> str:
    total_seconds = milliseconds / 1000
    if total_seconds < 60:
        return f"{total_seconds:.1f}s"
    minutes, seconds = divmod(int(total_seconds), 60)
    return f"{minutes}m{seconds:02d}s"


def question_pass_rates(verdicts: list[dict[str, Any]]) -> dict[str, float]:
    """单题通过率 = 该题通过题次 / 运行题次（文档口径：先单题再跨题平均）。"""
    flags: dict[str, list[bool]] = {}
    for v in verdicts:
        flags.setdefault(v["question_id"], []).append(v["pass"])
    return {qid: sum(runs) / len(runs) for qid, runs in flags.items()}


def mean_total_score(verdicts: list[dict[str, Any]]) -> float:
    """平均分：先单题均分（运行失败题次不计分）、再跨题平均，与通过率同口径。"""
    by_question: dict[str, list[float]] = {}
    for v in verdicts:
        if v["reason"].startswith("运行失败"):
            continue  # 运行失败没有答题质量可言，由「运行失败」指标单独反映
        by_question.setdefault(v["question_id"], []).append(v["total_score"])
    if not by_question:
        return 0.0
    return sum(sum(s) / len(s) for s in by_question.values()) / len(by_question)


def dimension_means(verdicts: list[dict[str, Any]]) -> dict[str, float]:
    """维度均分：同平均分口径，先单题均分再跨题平均。"""
    dims = ("correctness", "completeness", "relevance", "logic")
    by_question: dict[str, list[dict[str, Any]]] = {}
    for v in verdicts:
        if v.get("scores"):
            by_question.setdefault(v["question_id"], []).append(v["scores"])
    if not by_question:
        return {}
    n = len(by_question)
    return {d: sum(sum(s[d] for s in scores) / len(scores)
                   for scores in by_question.values()) / n for d in dims}


def write_report(args: argparse.Namespace, dataset: list[dict[str, Any]],
                 records: list[dict[str, Any]], output_path: Path) -> Path:
    diff_by_id = {str(r["question_id"]): str(r.get("difficulty") or "") for r in dataset}
    verdicts = []
    for record in records:
        judge = record.get("judge")
        if not judge:
            continue
        verdicts.append({"question_id": str(record["question_id"]),
                         "run": int(record.get("run") or 1),
                         "difficulty": diff_by_id.get(str(record["question_id"]), ""),
                         "pass": bool(judge.get("pass")),
                         "reason": str(judge.get("reason") or ""),
                         "pred": str(record.get("pred") or ""),
                         "scores": judge.get("scores"),
                         "total_score": float(judge.get("total_score") or 0.0),
                         "duration_ms": int(record.get("duration_ms") or 0)})
    unjudged = sum(1 for r in records if not r.get("judge"))

    report_path = output_path.with_suffix(".report.md")
    total = len(verdicts)
    passed = sum(1 for v in verdicts if v["pass"])
    failed_run = [v for v in verdicts if not v["pass"] and v["reason"].startswith("运行失败")]
    wrong = [v for v in verdicts if not v["pass"] and not v["reason"].startswith("运行失败")]
    by_diff: dict[str, list[dict[str, Any]]] = {}
    for v in verdicts:
        by_diff.setdefault(v["difficulty"], []).append(v)
    rates = question_pass_rates(verdicts)
    by_question: dict[str, list[bool]] = {}
    for v in verdicts:
        by_question.setdefault(v["question_id"], []).append(v["pass"])
    all_pass = sum(1 for flags in by_question.values() if all(flags))
    duration_ms = sum(int(v.get("duration_ms") or 0) for v in verdicts)
    dims = dimension_means(verdicts)
    # 展示用的运行次数按状态文件实际数据统计（--judge-only 重出报告时保持一致）
    runs_seen = max((v["run"] for v in verdicts), default=int(args.runs))

    lines = [
        "# DataAgent 业务评测报告",
        "",
        f"- 生成时间：{datetime.now():%Y-%m-%d %H:%M:%S}",
        f"- 评测集：`{args.dataset}`",
        f"- 评测接口：`{args.endpoint}`",
        f"- 裁判：`/agent/eval/judge`（LLM-as-Judge 四维度 rubric，正确性≥3 记通过，数值 ±1% 容差）",
        "",
        "## 分数",
        "",
        "通过率与平均分同口径：先算单题（通过率 = 通过题次/运行题次；均分 = 该题各遍加权总分平均、"
        "运行失败不计分），再跨题平均；维度均分同此口径（各维度档位分 0-5）。",
        "",
        "| 难度 | 题数 | 题次 | 通过题次 | 通过率 | 平均分 | 正确性 | 完整性 | 相关性 | 逻辑性 |",
        "| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |",
    ]
    dim_keys = ("correctness", "completeness", "relevance", "logic")
    for level in ("简单", "中等", "困难"):
        if level in by_diff:
            group = by_diff[level]
            group_rates = [rates[qid] for qid in rates
                           if qid in {v["question_id"] for v in group}]
            ok = sum(1 for v in group if v["pass"])
            g_dims = dimension_means(group)
            lines.append(f"| {level} | {len(group_rates)} | {len(group)} | {ok} | "
                         f"{sum(group_rates) * 100.0 / len(group_rates):.2f} | "
                         f"{mean_total_score(group):.2f} | "
                         + " | ".join(f"{g_dims[d]:.2f}" for d in dim_keys) + " |")
    if total:
        overall = sum(rates.values()) / len(rates) * 100.0 if rates else 0.0
        lines.append(f"| total | {len(rates)} | {total} | {passed} | "
                     f"{overall:.2f} | {mean_total_score(verdicts):.2f} | "
                     + " | ".join(f"{dims[d]:.2f}" for d in dim_keys) + " |")

    lines.extend([
        "",
        "## 运行摘要",
        "",
        f"- 评分题次：{total}（{len(by_question)} 题 × {runs_seen} 次运行）",
        f"- 通过率：{sum(rates.values()) / len(rates) * 100.0:.2f}%（先单题再跨题平均）" if rates else "- 通过率：--",
        f"- 平均分：{mean_total_score(verdicts):.2f} / 5（先单题均分再跨题平均，运行失败不计分）",
        f"- 全对率：{all_pass}/{len(by_question)}"
        f"（{all_pass * 100.0 / len(by_question):.2f}%，{runs_seen} 次运行全通过的题目占比）",
        f"- 运行失败：{len(failed_run)}",
        f"- 判分未通过：{len(wrong)}",
    ])
    if unjudged:
        lines.append(f"- 未判分：{unjudged}（下次运行会自动补判）")
    if dims:
        lines.append(f"- 维度均分：正确性 {dims['correctness']:.2f} / 完整性 {dims['completeness']:.2f} / "
                     f"相关性 {dims['relevance']:.2f} / 逻辑性 {dims['logic']:.2f}")
    if duration_ms:
        lines.append(f"- 运行累计耗时：{format_duration(duration_ms)}（并发执行，非墙钟时间）")

    lines.extend(["", "## 题目明细", "",
                  "| question_id | 难度 | run | 通过 | 总分 | 正确性 | 完整性 | 相关性 | 逻辑性 | 耗时 |",
                  "| --- | ---: | ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: |"])
    for v in sorted(verdicts, key=lambda x: (int(x["question_id"]), x["run"])):
        scores = v.get("scores") or {}
        dim_cells = " | ".join(
            "-" if scores.get(d) is None else str(scores[d]) for d in dim_keys)
        lines.append(f"| {v['question_id']} | {v['difficulty']} | {v['run']} | "
                     f"{'PASS' if v['pass'] else 'FAIL'} | {v['total_score']:.2f} | "
                     f"{dim_cells} | {v['duration_ms'] / 1000:.1f}s |")

    lines.extend(["", "## 运行失败", ""])
    if failed_run:
        lines.extend(["| question_id | run | 失败原因 |", "| --- | --- | --- |"])
        for v in failed_run:
            lines.append(f"| {v['question_id']} | {v['run']} | {table_text(v['reason'])} |")
    else:
        lines.append("无。")

    lines.extend(["", "## 错题分析", ""])
    if not wrong:
        lines.append("无错题。")
    for v in wrong:
        row = dataset_by_id(dataset, v["question_id"])
        scores = v.get("scores")
        score_text = (f"正确性 {scores['correctness']} / 完整性 {scores['completeness']} / "
                      f"相关性 {scores['relevance']} / 逻辑性 {scores['logic']} "
                      f"（总分 {v.get('total_score', 0.0):.2f}）") if scores else "--"
        lines.extend([
            f"### question_id={v['question_id']}（run {v['run']}）",
            "",
            f"- 难度：`{v['difficulty']}`",
            f"- 问题：{table_text(question_text(row))}",
            f"- 标准答案：{table_text(row['gold_answer'])}",
            f"- 维度得分：{score_text}",
            f"- 裁判理由：{table_text(v['reason'])}",
            "",
            "Agent 回答：",
            "",
            "```text",
            str(v.get("pred") or "-- EMPTY --"),
            "```",
            "",
        ])

    report_path.write_text("\n".join(lines).rstrip() + "\n", encoding="utf-8")
    print(f"[eval] report: {report_path}")
    return report_path


def run(args: argparse.Namespace) -> int:
    dataset_path = Path(args.dataset)
    output_path = Path(args.output)
    if not dataset_path.is_file():
        raise SystemExit(f"评测集不存在：{dataset_path}，先运行 build_dataset.py 生成")
    dataset = load_dataset(dataset_path)

    if args.ids:
        only = {x.strip() for x in args.ids.split(",") if x.strip()}
        dataset = [row for row in dataset if str(row["question_id"]) in only]
    if args.max_questions > 0:
        dataset = dataset[: args.max_questions]
    output_path.parent.mkdir(parents=True, exist_ok=True)

    done = load_done(output_path, rerun_failed=args.rerun_failed)
    todo = [(str(row["question_id"]), run_no)
            for row in dataset for run_no in range(1, args.runs + 1)
            if (str(row["question_id"]), run_no) not in done]

    print(f"[runner] dataset={dataset_path}")
    print(f"[runner] selected={len(dataset)}x{args.runs} todo={len(todo)} skipped={len(dataset) * args.runs - len(todo)}")

    success = 0
    started = time.monotonic()
    if todo and not args.judge_only:
        tokens: dict[str, str] = {}
        roles = {str(row.get("run_role") or "admin") for row in dataset}
        for role in sorted(roles):  # 每个角色只登录一次
            tokens[role] = login(args, role)
            print(f"[runner] login ok: {role}")
        row_by_id = {str(row["question_id"]): row for row in dataset}

        # 按题分组：一题的 runs 并发跑（含判分），全部完成后出该题小结，再进下一题
        runs_by_question: dict[str, list[int]] = {}
        for qid, run_no in todo:
            runs_by_question.setdefault(qid, []).append(run_no)

        def per_run_log(question_id: str, run_no: int, ok: bool,
                        judge_passed: bool, duration_ms: int) -> None:
            status = "成功" if ok else "失败"
            judge_status = "PASS" if judge_passed else "FAIL"
            print(f"[runner]   qid={question_id} run={run_no} {status} "
                  f"判分={judge_status} 耗时={duration_ms / 1000:.1f}s")

        with ThreadPoolExecutor(max_workers=max(args.runs, 1)) as executor:
            for q_index, (qid, run_nos) in enumerate(runs_by_question.items(), start=1):
                futures = [executor.submit(process_question, args, tokens,
                                           row_by_id[qid], run_no, output_path)
                           for run_no in run_nos]
                results = []
                for future in futures:
                    question_id, run_no, ok, duration_ms, judge_passed, total_score = future.result()
                    success += int(ok)
                    results.append((ok, judge_passed, total_score))
                    per_run_log(question_id, run_no, ok, judge_passed, duration_ms)
                ok_cnt = sum(1 for r in results if r[0])
                pass_cnt = sum(1 for r in results if r[1])
                avg_score = sum(r[2] for r in results) / len(results)
                print(f"[runner] [{q_index}/{len(runs_by_question)}] qid={qid} 完成 | "
                      f"运行 {ok_cnt}/{len(results)} | 判分通过 {pass_cnt}/{len(results)} | "
                      f"平均分 {avg_score:.2f}")

    records = load_records(output_path)
    dataset_ids = {str(row["question_id"]) for row in dataset}
    if not any(key[0] in dataset_ids for key in records):
        raise SystemExit("没有可判分的结果，请先运行评测阶段（去掉 --judge-only）")
    final_records = complete_judgments(args, dataset, records, output_path)
    write_report(args, dataset, final_records, output_path)

    elapsed = time.monotonic() - started
    print(f"[runner] 完成 | 运行成功={success} 运行失败={len(todo) - success} 总耗时={elapsed:.1f}s")
    return 0 if success == len(todo) else 2


if __name__ == "__main__":
    sys.exit(run(parse_args()))
