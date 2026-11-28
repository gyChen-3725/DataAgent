#!/usr/bin/env python3
"""DataAgent 错题诊断脚本（单题，评测体系第三阶段：问题定位）。

前置：先用 agent_eval_runner.py 跑完评测出报告。发现某题分数低，拿题号来触发诊断：
脚本从评测状态文件挑出该题「判不通过且总分最低」的一遍（运行失败无 trace 可查，跳过），
取出它落库的 conversation_id，连同题目、标准答案、Agent 回答、裁判理由调服务端
/agent/eval/diagnose（带 trace 工具的 ReactAgent：traceOverview 通读全程 →
traceRound 还原可疑轮现场 → traceFirstAppear 反查错误值首现，
定位第一次出错的轮次并归因到 模型能力/提示词/工具/框架）。
诊断结果单独输出一份错题诊断报告，不写回评测状态文件。

用法：
    python agent_diagnose.py --id 23        # 诊断第 23 题分数最低的那遍判错
"""

from __future__ import annotations

import argparse
import re
import sys
import time
from datetime import datetime
from pathlib import Path
from typing import Any

from agent_eval_runner import (
    format_duration,
    load_dataset,
    load_records,
    post_json,
    question_text,
    table_text,
)

SCRIPT_DIR = Path(__file__).resolve().parent


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="DataAgent 错题诊断脚本（单题）")
    parser.add_argument("--id", required=True,
                        help="要诊断的题号（评测报告错题分析里的 question_id）")
    parser.add_argument("--base-url", default="http://127.0.0.1:8889",
                        help="DataAgent service address")
    parser.add_argument("--dataset", default=str(SCRIPT_DIR / "dataset.jsonl"),
                        help="评测集 JSONL（build_dataset.py 生成）")
    parser.add_argument("--output", default=str(SCRIPT_DIR / "report" / "agent_results.jsonl"),
                        help="评测状态 JSONL（agent_eval_runner.py 的 --output），只读不写")
    parser.add_argument("--timeout", type=float, default=600.0,
                        help="HTTP timeout in seconds（诊断 Agent 跑得久）")
    parser.add_argument("--retry", type=int, default=1,
                        help="HTTP retry count with exponential backoff")
    return parser.parse_args()


def pick_worst_failed(records: dict[tuple[str, int], dict[str, Any]],
                      question_id: str) -> tuple[dict[str, Any], int] | None:
    """挑诊断对象：该题判不通过的遍次里总分最低的一遍（运行失败无 conversation_id，不在候选）。"""
    candidates = [(float((record.get("judge") or {}).get("total_score") or 0.0), run, record)
                  for (qid, run), record in records.items()
                  if qid == question_id
                  and (record.get("judge") or {}).get("pass") is False
                  and record.get("conversation_id")]
    if not candidates:
        return None
    _, run, record = min(candidates, key=lambda c: (c[0], c[1]))
    return record, run


def diagnose(args: argparse.Namespace, row: dict[str, Any],
             record: dict[str, Any]) -> dict[str, Any]:
    """调服务端诊断接口（失败带指数退避重试），返回响应 JSON。"""
    payload = {
        "conversationId": record["conversation_id"],
        "question": question_text(row),
        "goldAnswer": str(row["gold_answer"]),
        "agentAnswer": str(record.get("pred") or ""),
        "judgeReason": str((record.get("judge") or {}).get("reason") or ""),
    }
    last_error = ""
    for attempt in range(args.retry + 1):
        try:
            body = post_json(f"{args.base_url.rstrip('/')}/agent/eval/diagnose",
                             payload, token="", timeout=args.timeout)
            if not body.get("success"):
                raise RuntimeError(str(body.get("error") or "未知错误"))
            return body
        except Exception as exc:
            last_error = str(exc)
            if attempt < args.retry:
                time.sleep(2 ** attempt)
    raise SystemExit(f"诊断接口调用失败: {last_error}")


def evidence_lines(evidence: str) -> list[str]:
    """兜底断句：模型偶发不守约定写成一整段时，按 。；？！ 断句换行、保留句末标点。"""
    text = evidence.replace("\r", " ").replace("\n", " ").strip()
    parts = re.split(r"(?<=[。；？！])\s*", text)
    return [part for part in parts if part]


def render_evidence(evidence: str) -> list[str]:
    """证据嵌入报告：服务端约定 evidence 为 markdown 无序列表，原样嵌入；
    一整段（旧格式/模型没守约定）时兜底断句成列表，两种情况都不糊成一行。"""
    text = (evidence or "").strip()
    if not text:
        return ["-- 无 --"]
    text = text.replace("```", "'''")  # 防止证据里的围栏破坏报告排版
    if "\n" in text or text.startswith(("- ", "* ", "1. ")):
        return [text]
    return [f"- {line}" for line in evidence_lines(text)]


def write_report(args: argparse.Namespace, row: dict[str, Any], record: dict[str, Any],
                 run_no: int, result: dict[str, Any]) -> Path:
    """单独输出错题诊断报告（与评测报告同目录，不写回评测状态文件）。"""
    judge = record.get("judge") or {}
    scores = judge.get("scores") or {}
    report_path = Path(args.output).with_name(f"agent_diagnosis_{record['question_id']}.md")
    root_round = result.get("rootRound")
    root_text = (f"session {result.get('rootSessionId')} round {root_round}"
                 if root_round else "未定位到具体轮次")
    score_text = (f"总分 {float(judge.get('total_score') or 0.0):.2f}（正确性 {scores['correctness']}"
                  f" / 完整性 {scores['completeness']} / 相关性 {scores['relevance']}"
                  f" / 逻辑性 {scores['logic']}）") if scores else "--"
    lines = [
        "# DataAgent 错题诊断报告",
        "",
        f"- 生成时间：{datetime.now():%Y-%m-%d %H:%M:%S}",
        f"- 题号：`{record['question_id']}`（run {run_no}，判不通过遍次中总分最低的一遍）",
        f"- 难度：`{row.get('difficulty')}`",
        f"- 诊断会话：`{record.get('conversation_id')}`",
        f"- 问题：{table_text(question_text(row))}",
        f"- 标准答案：{table_text(row['gold_answer'])}",
        f"- 裁判得分：{score_text}",
        f"- 裁判理由：{table_text(judge.get('reason'))}",
        "",
        "## Agent 回答",
        "",
        "```text",
        str(record.get("pred") or "-- EMPTY --"),
        "```",
        "",
        "## 诊断结论",
        "",
        f"- 归因：`{table_text(result.get('attribution') or '未定位')}`（根源：{table_text(root_text)}）",
        f"- 诊断分析：{table_text(result.get('analysis'))}",
        f"- 修改建议：{table_text(result.get('suggestion'))}",
        f"- 诊断耗时：{format_duration(int(result.get('durationMs') or 0))}",
        "",
        "## 诊断证据",
        "",
        *render_evidence(str(result.get("evidence") or "")),
        "",
    ]
    report_path.write_text("\n".join(lines).rstrip() + "\n", encoding="utf-8")
    return report_path


def run(args: argparse.Namespace) -> int:
    question_id = args.id.strip()
    dataset_path = Path(args.dataset)
    output_path = Path(args.output)
    if not dataset_path.is_file():
        raise SystemExit(f"评测集不存在：{dataset_path}，先运行 build_dataset.py 生成")
    if not output_path.is_file():
        raise SystemExit(f"评测状态文件不存在：{output_path}，先运行 agent_eval_runner.py")

    dataset = load_dataset(dataset_path)
    row = next((r for r in dataset if str(r["question_id"]) == question_id), None)
    if row is None:
        raise SystemExit(f"题号 {question_id} 不在评测集 {dataset_path} 中")

    records = load_records(output_path)
    picked = pick_worst_failed(records, question_id)
    if picked is None:
        runs = [r for (qid, _), r in records.items() if qid == question_id]
        if not runs:
            raise SystemExit(f"状态文件中没有题 {question_id} 的运行记录，先运行 agent_eval_runner.py")
        failed = [r for r in runs if (r.get("judge") or {}).get("pass") is False]
        if not failed:
            raise SystemExit(f"题 {question_id} 没有判不通过的遍次（若还有未判分题次，"
                             f"先跑 agent_eval_runner.py --judge-only），无需诊断")
        raise SystemExit(f"题 {question_id} 判不通过的 {len(failed)} 遍均为运行失败（无 trace 可查），"
                         f"可先运行 agent_eval_runner.py --rerun-failed --ids {question_id}")
    record, run_no = picked

    judge = record["judge"]
    print(f"[diagnose] qid={question_id} run={run_no} "
          f"总分={float(judge.get('total_score') or 0.0):.2f} 会话={record['conversation_id']}")
    print("[diagnose] 诊断 Agent 排查 trace 中（多轮工具调用，可能需要几分钟）...")
    result = diagnose(args, row, record)
    report_path = write_report(args, row, record, run_no, result)

    root_round = result.get("rootRound")
    print(f"[diagnose] 归因={result.get('attribution') or '未定位'} "
          f"根源={'round ' + str(root_round) if root_round else '未定位'}")
    print(f"[diagnose] report: {report_path}")
    return 0


if __name__ == "__main__":
    sys.exit(run(parse_args()))
