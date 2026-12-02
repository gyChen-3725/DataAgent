import argparse
import importlib.util
import json
import sqlite3
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch


MODULE_PATH = Path(__file__).with_name("bird_eval_runner.py")
SPEC = importlib.util.spec_from_file_location("bird_eval_runner", MODULE_PATH)
runner = importlib.util.module_from_spec(SPEC)
assert SPEC.loader is not None
sys.modules[SPEC.name] = runner
SPEC.loader.exec_module(runner)


class BirdEvalRunnerTest(unittest.TestCase):
    def test_fixed_subset_keeps_dataset_order_and_rejects_unknown_ids(self):
        rows = [{"question_id": "7"}, {"question_id": "12"}, {"question_id": "15"}]
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "ids.txt"
            args = argparse.Namespace(question_ids_file=str(path), db_filter="", max_questions=0)
            path.write_text("# sample\n15\n7\n", encoding="utf-8")
            self.assertEqual(["7", "15"], [row["question_id"] for row in runner.select_questions(rows, args)])
            path.write_text("7\n99\n", encoding="utf-8")
            with self.assertRaisesRegex(SystemExit, "99"):
                runner.select_questions(rows, args)


    def test_loads_json_and_jsonl(self):
        row = {
            "question_id": 7,
            "db_id": "demo",
            "question": "q",
            "evidence": "",
            "SQL": "SELECT 1",
            "difficulty": "simple",
        }
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            json_path = root / "dev.json"
            jsonl_path = root / "mini_dev_sqlite.jsonl"
            json_path.write_text(json.dumps([row]), encoding="utf-8")
            jsonl_path.write_text(json.dumps(row) + "\n", encoding="utf-8")

            self.assertEqual("7", runner.load_dataset(json_path)[0]["question_id"])
            self.assertEqual("7", runner.load_dataset(jsonl_path)[0]["question_id"])

    def test_strict_ex_ignores_row_order_and_duplicates_but_not_column_order(self):
        with tempfile.TemporaryDirectory() as directory:
            database = Path(directory) / "demo.sqlite"
            connection = sqlite3.connect(database)
            try:
                connection.execute("CREATE TABLE t(a INTEGER, b TEXT)")
                connection.executemany("INSERT INTO t VALUES (?, ?)", [(2, "y"), (1, "x"), (1, "x")])
                connection.commit()
            finally:
                connection.close()

            predicted = runner.execute_sql(database, "SELECT a, b FROM t ORDER BY a", 5)
            reordered = runner.execute_sql(database, "SELECT a, b FROM t ORDER BY a DESC", 5)
            swapped = runner.execute_sql(database, "SELECT b, a FROM t", 5)

            self.assertEqual(predicted.rows, reordered.rows)
            self.assertNotEqual(predicted.rows, swapped.rows)

    def test_existing_output_requires_explicit_resume(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "predictions.jsonl"
            output.write_text("", encoding="utf-8")
            args = argparse.Namespace(resume=False)
            with self.assertRaises(SystemExit):
                runner.prepare_manifest(args, {"manifest_version": 2}, output)

    def test_official_prediction_format(self):
        cases = [{"question_id": "0", "db_id": "demo", "predicted_sql": "SELECT 1"}]
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "predictions.jsonl"
            official = runner.write_official_predictions(cases, output)
            payload = json.loads(official.read_text(encoding="utf-8"))
            self.assertEqual(
                "SELECT 1\t----- bird -----\tdemo",
                payload["0"],
            )

    def test_official_gold_format_handles_multiline_sql(self):
        cases = [{"question_id": "0", "db_id": "demo",
                  "gold_sql": "SELECT 1\nFROM demo"}]
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "predictions.jsonl"
            gold = runner.write_official_gold(cases, output)
            self.assertEqual("SELECT 1 FROM demo\tdemo\n",
                             gold.read_text(encoding="utf-8"))

    def test_mini_dev_question_uses_selected_database_and_evidence_setting(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            database_dir = root / "demo"
            database_dir.mkdir()
            database = database_dir / "demo.sqlite"
            sqlite3.connect(database).close()
            output = root / "predictions.jsonl"
            row = {"question_id": "0", "db_id": "demo", "question": "How many?",
                   "evidence": "Count all rows"}
            args = argparse.Namespace(db_root=str(root), no_evidence=False,
                                      generation_retries=0)
            captured = []

            def respond(_args, payload):
                captured.append(payload)
                return {"success": True, "sql": "SELECT 1", "durationMs": 1}

            with patch.object(runner, "call_eval", side_effect=respond):
                runner.process_question(row, args, output)
                args.no_evidence = True
                runner.process_question(row, args, output)

            self.assertEqual(str(database), captured[0]["sqlitePath"])
            self.assertEqual("Count all rows", captured[0]["evidence"])
            self.assertEqual("", captured[1]["evidence"])

    def test_evaluation_report_exports_official_inputs(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            database_dir = root / "demo"
            database_dir.mkdir()
            sqlite3.connect(database_dir / "demo.sqlite").close()
            dataset_file = root / "mini_dev_sqlite.jsonl"
            row = {"question_id": "0", "db_id": "demo", "question": "One?",
                   "evidence": "", "SQL": "SELECT 1", "difficulty": "simple"}
            dataset_file.write_text(json.dumps(row) + "\n", encoding="utf-8")
            output = root / "predictions.jsonl"
            runner.append_prediction(output, "0", "demo", "SELECT 1")
            args = argparse.Namespace(dataset_file=str(dataset_file), db_root=str(root),
                                      sql_timeout=5, endpoint="/bird/eval/question",
                                      model_label="test", run_label="smoke", suite="mini-dev",
                                      no_evidence=False, generation_retries=0)

            cases = runner.evaluate_predictions(args, [row], output)
            runner.write_report(args, cases, output)

            report = json.loads((root / "evaluation_report.json").read_text(encoding="utf-8"))
            self.assertEqual(100, report["by_difficulty"]["total"]["ex"])
            self.assertEqual("SELECT 1\tdemo\n",
                             (root / "gold.official.sql").read_text(encoding="utf-8"))
            self.assertTrue((root / "predictions.official.json").is_file())

    def test_blank_sql_uses_explicit_generation_retry_budget(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            database_dir = root / "demo"
            database_dir.mkdir()
            sqlite3.connect(database_dir / "demo.sqlite").close()
            output = root / "predictions.jsonl"
            row = {"question_id": "0", "db_id": "demo", "question": "One?",
                   "evidence": ""}
            args = argparse.Namespace(db_root=str(root), no_evidence=False,
                                      generation_retries=1)
            responses = [{"success": True, "sql": ""},
                         {"success": True, "sql": "SELECT 1"}]
            with patch.object(runner, "call_eval", side_effect=responses) as called:
                _, success, _ = runner.process_question(row, args, output)

            prediction = runner.load_predictions(output)["0"]
            self.assertTrue(success)
            self.assertEqual(2, called.call_count)
            self.assertEqual(2, prediction["generation_attempts"])

    def test_workflow_trace_is_kept_on_failure_and_disables_runner_retries(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            database = runner.sqlite_path(root, "demo")
            database.parent.mkdir()
            sqlite3.connect(database).close()
            output = root / "predictions.jsonl"
            args = argparse.Namespace(db_root=str(root), no_evidence=False, generation_retries=2)
            row = {"question_id": "40", "db_id": "demo", "question": "One?", "evidence": ""}
            trace = {"modelCalls": 1, "stopReason": "REPAIR_LIMIT", "attempts": [
                {"number": 1, "sql": "SELECT missing", "resultRows": None, "diagnostics": [
                    {"rule": "SQL_SCHEMA_ERROR", "message": "no such column: missing"},
                ]},
            ]}
            response = {"success": False, "sql": "", "error": "blank SQL", "workflowTrace": trace}
            with patch.object(runner, "call_eval", return_value=response) as called:
                _, success, _ = runner.process_question(row, args, output)

            self.assertFalse(success)
            called.assert_called_once()
            prediction = runner.load_predictions(output)["40"]
            self.assertEqual("", prediction["pred"])
            self.assertEqual(trace, prediction["workflow_trace"])
            self.assertEqual(1, prediction["generation_attempts"])

    def test_workflow_summary_compares_first_and_final_on_same_traced_questions(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            database = runner.sqlite_path(root, "demo")
            database.parent.mkdir()
            sqlite3.connect(database).close()
            output = root / "predictions.jsonl"
            args = argparse.Namespace(db_root=str(root), sql_timeout=5)
            rows = [{"question_id": str(i), "db_id": "demo", "SQL": "SELECT 1"} for i in range(4)]
            for question_id, first_sql, final_sql, first_rows in (
                ("0", "SELECT 2", "SELECT 1", 1),
                ("1", "SELECT 1", "SELECT 2", 1),
                ("2", "SELECT missing", "SELECT 1", None),
            ):
                trace = {"modelCalls": 2, "inputTokens": 12, "outputTokens": 6,
                         "stopReason": "SUCCEEDED", "attempts": [
                             {"sql": first_sql, "resultRows": first_rows},
                             {"sql": final_sql, "resultRows": 1},
                         ]}
                runner.append_prediction(output, question_id, "demo", final_sql, workflow_trace=trace)
            runner.append_prediction(output, "3", "demo", "SELECT 1")

            with patch.object(runner, "execute_sql", wraps=runner.execute_sql) as execute:
                cases = runner.evaluate_predictions(args, rows, output)
            self.assertNotIn("SELECT missing", [call.args[1] for call in execute.call_args_list])
            report = runner.workflow_summary(cases)
            self.assertEqual(3, report["traced_questions"])
            self.assertEqual(1, report["first_correct"])
            self.assertEqual(2, report["final_correct"])
            self.assertEqual(2, report["wrong_to_right"])
            self.assertEqual(1, report["right_to_wrong"])
            self.assertEqual(3, report["repair_calls"])
            self.assertEqual(36, report["input_tokens"])

    def test_reports_candidate_pool_even_when_the_selector_kept_the_wrong_primary(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            database = runner.sqlite_path(root, "demo")
            database.parent.mkdir()
            sqlite3.connect(database).close()
            output = root / "predictions.jsonl"
            args = argparse.Namespace(db_root=str(root), sql_timeout=5)
            row = {"question_id": "0", "db_id": "demo", "SQL": "SELECT 1"}
            trace = {"modelCalls": 3, "secondCandidateEnabled": True, "stopReason": "SUCCEEDED",
                     "selection": {"selectedAttempt": 1, "outcome": "INCONCLUSIVE"}, "attempts": [
                         {"phase": "PRIMARY", "sql": "SELECT 2", "resultRows": 1},
                         {"phase": "ALTERNATE", "sql": "SELECT 1", "resultRows": 1},
                         {"phase": "COMPARISON"},
                     ]}
            runner.append_prediction(output, "0", "demo", "SELECT 2", workflow_trace=trace)

            workflow = runner.workflow_summary(runner.evaluate_predictions(args, [row], output))
            selection = workflow["candidate_selection"]
            self.assertEqual(0, workflow["repair_calls"])
            self.assertEqual(1, selection["triggered_questions"])
            self.assertEqual(1, selection["pool_correct"])
            self.assertEqual(0, selection["final_correct"])
            self.assertEqual(1, selection["alternate_calls"])
            self.assertEqual(1, selection["comparison_calls"])
            self.assertIsNone(selection["extra_calls_per_net_correct"])

    def test_http_timeout_is_not_retried_even_when_connect_retries_are_enabled(self):
        args = argparse.Namespace(base_url="http://127.0.0.1:8889",
                                  endpoint="/bird/eval/question", retry=2, timeout=5)
        for error in (TimeoutError("timed out"),
                      runner.urllib.error.URLError(TimeoutError("timed out"))):
            with self.subTest(error=type(error).__name__):
                with patch.object(runner, "post_json", side_effect=error) as called:
                    with self.assertRaisesRegex(RuntimeError, "request not retried"):
                        runner.call_eval(args, {"questionId": "55"})
                self.assertEqual(1, called.call_count)


if __name__ == "__main__":
    unittest.main()
