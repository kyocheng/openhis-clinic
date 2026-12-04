# -*- coding: utf-8 -*-
"""log_diagnose.py 的回归测试：python3 -m unittest discover -s deploy/tools -p 'test_*.py'"""

import contextlib
import io
import json
import tempfile
import unittest
from pathlib import Path

import log_diagnose as ld


class LogDiagnoseTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        (self.root / "logs").mkdir(parents=True)
        (self.root / "deploy" / "logs").mkdir(parents=True)
        request_id = "a" * 32
        self.log_text = (
            "2026-12-04 10:00:00.000 INFO 1 --- [http-nio-1][%s] c.g.Foo : start\n"
            "2026-12-04 10:00:00.100 ERROR 1 --- [http-nio-1][%s] c.g.Bar : java.lang.NullPointerException: boom\n"
            "    at com.geeke.Bar.x(Bar.java:10)\n"
            "2026-12-04 10:00:01.000 INFO 1 --- [http-nio-1][%s] c.g.Foo : done\n"
        ) % (request_id, request_id, request_id)
        (self.root / "logs" / "geeke-2026-12-04.log").write_text(self.log_text, encoding="utf-8")
        (self.root / "deploy" / "logs" / "nginx-access.log").write_text(
            '1.2.3.4 - - [04/Dec/2026:10:00:00 +0800] "POST /api/toll/save HTTP/1.1" 500 12 "-" "ua" 0.123 0.100\n'
            '1.2.3.4 - - [04/Dec/2026:10:00:01 +0800] "POST /api/toll/save HTTP/1.1" 200 12 "-" "ua" 0.050 0.040\n',
            encoding="utf-8",
        )

    def tearDown(self):
        self.tmp.cleanup()

    def run_cli(self, *args):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = ld.main(["--root", str(self.root), *args])
        return code, out.getvalue()

    def test_summary_json_aggregates_errors_and_http(self):
        code, output = self.run_cli("summary", "--since", "all", "--json")
        self.assertEqual(0, code)
        data = json.loads(output)
        self.assertEqual(1, data["levels"]["ERROR"])
        self.assertEqual("NullPointerException", data["errors"][0]["key"])
        self.assertEqual(1, data["http"]["5xx"])
        self.assertEqual("a" * 32, data["errors"][0]["requestId"])
        self.assertTrue(any("空指针" in key for key in data["signals"]))
        self.assertEqual("0.123", str(data["http"]["slow"][0]["requestTime"]))

    def test_trace_finds_request_id(self):
        code, output = self.run_cli("trace", "a" * 32, "--since", "all")
        self.assertEqual(0, code)
        self.assertIn("NullPointerException", output)
        self.assertIn("requestId=" + "a" * 32, output)

    def test_errors_json(self):
        code, output = self.run_cli("errors", "--since", "all", "--json")
        self.assertEqual(0, code)
        data = json.loads(output)
        self.assertEqual(1, len(data))
        self.assertEqual("ERROR", data[0]["level"])

    def test_report_is_written(self):
        out_path = self.root / "Doc" / "report.md"
        code, output = self.run_cli("report", "--since", "all", "--out", str(out_path))
        self.assertEqual(0, code)
        self.assertTrue(out_path.exists())
        text = out_path.read_text(encoding="utf-8")
        self.assertIn("Top 错误/异常", text)
        self.assertIn("NullPointerException", text)
        self.assertIn("把脉云诊所", text)

    def test_slow_uses_request_time(self):
        code, output = self.run_cli("slow", "--since", "all")
        self.assertEqual(0, code)
        self.assertIn("0.123s", output)
        self.assertIn("/api/toll/save", output)

    def test_redaction(self):
        text = ld.redact("password=abc 13800138000 110101199001011234")
        self.assertIn("password=***", text)
        self.assertNotIn("13800138000", text)
        self.assertNotIn("110101199001011234", text)

    def test_invalid_since_is_rejected(self):
        code, output = self.run_cli("summary", "--since", "yesterday")
        self.assertEqual(2, code)


if __name__ == "__main__":
    unittest.main()
