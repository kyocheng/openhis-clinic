#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把脉云诊所 · 后台日志诊断工具。

只依赖 Python 3 标准库，读取 backend / nginx / mq-actionlog 日志，
输出错误聚合、危险信号、HTTP 5xx、SQL 热点、请求链路与 Markdown 报告。
"""

import argparse
import gzip
import json
import os
import re
import shutil
import subprocess
import sys
from collections import Counter, defaultdict
from dataclasses import dataclass, field
from datetime import datetime, timedelta
from pathlib import Path
from typing import Dict, Iterable, List, Optional, Tuple

DEFAULT_ROOT = Path(__file__).resolve().parent.parent.parent
LEVEL_RE = re.compile(r"^(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3})\s+(TRACE|DEBUG|INFO|WARN|ERROR)\b(.*)$")
FILE_LINE_RE = re.compile(r"([\w.$]+\.(?:java|kt):\d+)")
EXCEPTION_RE = re.compile(r"([A-Za-z_$][\w$]*(?:\.[\w$]+)*(?:Exception|Error))")
NGINX_RE = re.compile(
    r'^(\S+) \S+ \S+ \[([^\]]+)\] "(\S+) (\S+)[^"]*" (\d{3}) (\S+)'
    r'(?: "([^"]*)" "([^"]*)")?(.*)$'
)
SQL_RE = re.compile(r"==>\s+Preparing:\s*(.+)")
REQUEST_ID_RE = re.compile(r"requestId=([A-Za-z0-9_-]{6,64})")

SIGNALS = [
    ("空指针 NullPointerException", re.compile(r"NullPointerException")),
    ("类型/数字转换异常", re.compile(r"(NumberFormatException|ClassCastException)")),
    ("查询返回多行 TooManyResults", re.compile(r"TooManyResultsException")),
    ("唯一键/数据完整性冲突", re.compile(r"(Duplicate entry|DataIntegrityViolation|SQLIntegrityConstraintViolation)")),
    ("数据库死锁", re.compile(r"(Deadlock|deadlock)")),
    ("锁等待超时", re.compile(r"Lock wait timeout")),
    ("数据库连接失败", re.compile(r"(Connection refused|Communications link failure|Could not get JDBC Connection|Unable to acquire JDBC Connection)")),
    ("网络/读超时", re.compile(r"(SocketTimeoutException|Read timed out|connect timed out)")),
    ("内存溢出", re.compile(r"(OutOfMemoryError|Java heap space)")),
    ("栈溢出", re.compile(r"StackOverflowError")),
    ("表/字段不存在", re.compile(r"(Table .* doesn't exist|Unknown column|SQLSyntaxErrorException)")),
    ("权限拒绝", re.compile(r"(AccessDeniedException|AuthenticationException|401 Unauthorized|403 Forbidden)")),
    ("请求参数缺失/格式错误", re.compile(r"(MissingServletRequestParameter|HttpMessageNotReadable|MethodArgumentNotValid)")),
    ("库存不足", re.compile(r"库存不足")),
    ("盘点/业务拦截", re.compile(r"(正在进行盘点|已发药，无法退费|未收费，无法退费)")),
]

NOISE_PATTERNS = [
    ("认证/会话过期", re.compile(r"(Access allowed error|Can not get token|Get session id by parse token|Session is expired|Not logged in)")),
    ("静态资源/健康检查", re.compile(r"(/actuator/health.*Can not get token)")),
]

COMMON_REDACTIONS = [
    (re.compile(r'(?i)(password|passwd|pwd|token|secret|session[_-]?key)\s*[:=]\s*["\']?[^,\s"\']+'),
     r"\1=***"),
    (re.compile(r"\b1[3-9]\d{9}\b"), "1**********"),
    (re.compile(r"\b\d{17}[\dXx]\b"), "******************"),
]


@dataclass
class LogEntry:
    ts: datetime
    level: str
    message: str
    logger: str = ""
    thread: str = ""
    file: str = ""
    line: str = ""
    stack: List[str] = field(default_factory=list)
    request_id: str = ""
    source: str = ""

    def text(self) -> str:
        return (self.message + "\n" + "\n".join(self.stack)).strip()

    def exception(self) -> str:
        match = EXCEPTION_RE.search(self.text())
        return match.group(1) if match else ""

    def to_dict(self) -> Dict:
        return {
            "ts": self.ts.strftime("%Y-%m-%d %H:%M:%S.%f")[:-3],
            "level": self.level,
            "logger": self.logger,
            "thread": self.thread,
            "file": self.file,
            "line": self.line,
            "requestId": self.request_id,
            "message": self.message,
            "exception": self.exception(),
            "stack": self.stack[:12],
            "source": self.source,
        }


@dataclass
class HttpEntry:
    ts: datetime
    method: str
    path: str
    status: int
    bytes: str
    request_time: Optional[float] = None
    upstream_time: Optional[float] = None
    raw: str = ""


@dataclass
class LoadResult:
    entries: List[LogEntry]
    http: List[HttpEntry]
    files: List[Dict]
    lines: int
    since: datetime


def parse_since(value: str, now: Optional[datetime] = None) -> datetime:
    now = now or datetime.now()
    value = (value or "24h").strip().lower()
    if value in ("all", "0"):
        return datetime(1970, 1, 1)
    match = re.fullmatch(r"(\d+)([mhdw])", value)
    if match:
        number, unit = int(match.group(1)), match.group(2)
        seconds = {"m": 60, "h": 3600, "d": 86400, "w": 604800}[unit]
        return now - timedelta(seconds=number * seconds)
    for fmt in ("%Y-%m-%d %H:%M:%S", "%Y-%m-%d %H:%M", "%Y-%m-%d"):
        try:
            return datetime.strptime(value, fmt)
        except ValueError:
            continue
    raise ValueError("无法解析 --since: %s（支持 30m/12h/7d 或 2026-12-04 10:00:00）" % value)


def open_text(path: Path):
    if path.suffix == ".gz":
        return gzip.open(path, "rt", encoding="utf-8", errors="replace")
    return open(path, "r", encoding="utf-8", errors="replace")


def collect_log_files(root: Path, extra_dirs: List[str]) -> List[Path]:
    dirs = [root / "logs", root / "deploy" / "logs", root / "Code" / "medical2.0" / "back" / "logs",
            Path("/var/lib/openhis-clinic/logs"), Path("/opt/openhis-clinic/logs")]
    for item in extra_dirs:
        path = Path(item)
        dirs.append(path if path.is_absolute() else root / path)
    seen = set()
    files = []
    for base in dirs:
        if not base.exists():
            continue
        for path in sorted(base.rglob("*")):
            if not path.is_file():
                continue
            name = path.name.lower()
            if not (name.endswith(".log") or name.endswith(".log.gz")):
                continue
            resolved = path.resolve()
            if resolved in seen:
                continue
            seen.add(resolved)
            files.append(path)
    return files


def split_file_bracket(value: str) -> Tuple[str, str]:
    match = FILE_LINE_RE.search(value)
    if not match:
        return "", ""
    file_line = match.group(1)
    file_name, _, line_no = file_line.rpartition(":")
    return file_name, line_no


def parse_backend_line(ts: datetime, level: str, rest: str) -> LogEntry:
    entry = LogEntry(ts=ts, level=level, message=rest.strip())
    tail = rest
    if "---" in rest:
        _, tail = rest.split("---", 1)
        tail = tail.strip()
        brackets = re.findall(r"\[([^\]]*)\]", tail)
        if brackets:
            first = brackets[0]
            file_name, line_no = split_file_bracket(first)
            if file_name:
                entry.file, entry.line = file_name, line_no
                if len(brackets) > 1:
                    entry.thread = brackets[1]
            else:
                entry.thread = first
        body = re.sub(r"^(?:\[[^\]]*\]\s*)+", "", tail).strip()
        if body.startswith("-"):
            body = body[1:].strip()
        if " : " in body:
            entry.logger, entry.message = body.split(" : ", 1)
        else:
            entry.message = body
    else:
        if " : " in tail:
            entry.logger, entry.message = tail.split(" : ", 1)
        else:
            entry.message = tail.strip()
    entry.logger = entry.logger.strip()
    entry.message = entry.message.strip()
    request = REQUEST_ID_RE.search(rest)
    if request:
        entry.request_id = request.group(1)
    else:
        # 日志 pattern 中 requestId 位于最后一个方括号；避免把线程名误当 requestId
        brackets = re.findall(r"\[([^\]]*)\]", rest)
        if brackets:
            candidate = brackets[-1].strip()
            if (re.fullmatch(r"[0-9a-fA-F]{32}", candidate)
                    or re.fullmatch(r"[A-Za-z0-9_-]{20,64}", candidate)) \
                    and not FILE_LINE_RE.search(candidate):
                entry.request_id = candidate
    return entry


def parse_backend_line_ts(line: str) -> Optional[Tuple[datetime, str, str]]:
    match = LEVEL_RE.match(line)
    if not match:
        return None
    try:
        ts = datetime.strptime(match.group(1), "%Y-%m-%d %H:%M:%S.%f")
    except ValueError:
        return None
    return ts, match.group(2), match.group(3)


def parse_nginx_line(line: str) -> Optional[HttpEntry]:
    match = NGINX_RE.match(line.strip())
    if not match:
        return None
    try:
        ts = datetime.strptime(match.group(2), "%d/%b/%Y:%H:%M:%S %z").astimezone().replace(tzinfo=None)
    except ValueError:
        return None
    extra = (match.group(9) or "").split()
    request_time = None
    upstream_time = None
    if len(extra) >= 2:
        try:
            request_time = float(extra[0])
            upstream_time = float(extra[1])
        except ValueError:
            request_time = None
    elif len(extra) == 1:
        try:
            request_time = float(extra[0])
        except ValueError:
            request_time = None
    return HttpEntry(ts=ts, method=match.group(3), path=match.group(4),
                     status=int(match.group(5)), bytes=match.group(6),
                     request_time=request_time, upstream_time=upstream_time, raw=line.strip())


def load_logs(root: Path, extra_dirs: List[str], since: datetime) -> LoadResult:
    entries: List[LogEntry] = []
    http: List[HttpEntry] = []
    files_meta: List[Dict] = []
    total_lines = 0
    for path in collect_log_files(root, extra_dirs):
        is_nginx = "nginx" in path.name.lower()
        count = 0
        file_entries = 0
        current: Optional[LogEntry] = None
        try:
            with open_text(path) as handle:
                for raw in handle:
                    count += 1
                    line = raw.rstrip("\n")
                    if not line:
                        continue
                    if is_nginx:
                        row = parse_nginx_line(line)
                        if row and row.ts >= since:
                            http.append(row)
                            file_entries += 1
                        continue
                    parsed = parse_backend_line_ts(line)
                    if parsed:
                        ts, level, rest = parsed
                        if ts >= since:
                            current = parse_backend_line(ts, level, rest)
                            current.source = str(path)
                            entries.append(current)
                            file_entries += 1
                        else:
                            current = None
                    elif current is not None:
                        stripped = line.strip()
                        if stripped.startswith("at ") or stripped.startswith("Caused by") or line.startswith("\t"):
                            current.stack.append(line)
        except OSError as exc:
            files_meta.append({"path": str(path), "error": str(exc)})
            continue
        total_lines += count
        files_meta.append({
            "path": str(path),
            "lines": count,
            "entries": file_entries,
            "size": path.stat().st_size if path.exists() else 0,
            "mtime": datetime.fromtimestamp(path.stat().st_mtime).strftime("%Y-%m-%d %H:%M:%S")
            if path.exists() else "",
        })
    entries.sort(key=lambda item: item.ts)
    http.sort(key=lambda item: item.ts)
    return LoadResult(entries=entries, http=http, files=files_meta, lines=total_lines, since=since)


def normalize_message(message: str) -> str:
    text = message.strip()
    text = re.sub(r"[0-9a-fA-F]{8}-[0-9a-fA-F-]{27,}", "<uuid>", text)
    text = re.sub(r"\b\d{15,}\b", "<id>", text)
    text = re.sub(r"'[^']{0,80}'", "'<v>'", text)
    text = re.sub(r"\b\d+(?:\.\d+)?\b", "<n>", text)
    return text[:160]


def error_key(entry: LogEntry) -> str:
    exception = entry.exception()
    if exception:
        return exception.split(".")[-1]
    return normalize_message(entry.message)


def is_noise(entry: LogEntry) -> bool:
    text = entry.text()
    return any(pattern.search(text) for _, pattern in NOISE_PATTERNS)


def build_summary(result: LoadResult) -> Dict:
    levels = Counter(entry.level for entry in result.entries)
    all_error_entries = [entry for entry in result.entries if entry.level == "ERROR" or entry.exception()]
    noise = Counter()
    for entry in all_error_entries:
        for label, pattern in NOISE_PATTERNS:
            if pattern.search(entry.text()):
                noise[label] += 1
                break
    error_entries = [entry for entry in all_error_entries if not is_noise(entry)]
    groups = defaultdict(list)
    for entry in error_entries:
        groups[error_key(entry)].append(entry)
    top_errors = []
    for key, items in sorted(groups.items(), key=lambda pair: len(pair[1]), reverse=True)[:15]:
        sample = items[-1]
        top_errors.append({
            "key": key,
            "count": len(items),
            "first": items[0].ts.strftime("%Y-%m-%d %H:%M:%S"),
            "last": items[-1].ts.strftime("%Y-%m-%d %H:%M:%S"),
            "level": sample.level,
            "logger": sample.logger,
            "file": sample.file,
            "line": sample.line,
            "message": sample.message[:300],
            "stack": sample.stack[:8],
            "requestId": sample.request_id,
        })

    signals = Counter()
    for entry in result.entries:
        text = entry.text()
        for label, pattern in SIGNALS:
            if pattern.search(text):
                signals[label] += 1

    status = Counter()
    five_xx_paths = Counter()
    slow = []
    for row in result.http:
        status[row.status] += 1
        if row.status >= 500:
            five_xx_paths[row.path] += 1
        if row.request_time is not None:
            slow.append(row)
    slow.sort(key=lambda item: item.request_time or 0, reverse=True)

    sqls = Counter()
    for entry in result.entries:
        match = SQL_RE.search(entry.message)
        if match:
            sql = re.sub(r"\s+", " ", match.group(1)).strip()
            sqls[normalize_message(sql)[:180]] += 1

    http_2xx = sum(count for code, count in status.items() if 200 <= code < 300)
    http_3xx = sum(count for code, count in status.items() if 300 <= code < 400)
    http_4xx = sum(count for code, count in status.items() if 400 <= code < 500)
    http_5xx = sum(count for code, count in status.items() if code >= 500)
    return {
        "since": result.since.strftime("%Y-%m-%d %H:%M:%S"),
        "files": result.files,
        "lines": result.lines,
        "levels": dict(levels),
        "noise": dict(noise.most_common()),
        "errors": top_errors,
        "signals": dict(signals.most_common()),
        "http": {
            "total": len(result.http),
            "2xx": http_2xx,
            "3xx": http_3xx,
            "4xx": http_4xx,
            "5xx": http_5xx,
            "status": dict(sorted(status.items())),
            "top5xx": five_xx_paths.most_common(10),
            "slow": [{
                "ts": row.ts.strftime("%Y-%m-%d %H:%M:%S"),
                "method": row.method,
                "path": row.path,
                "status": row.status,
                "requestTime": row.request_time,
                "upstreamTime": row.upstream_time,
            } for row in slow[:10]],
        },
        "sql": sqls.most_common(10),
    }


def redact(text: str) -> str:
    for pattern, replacement in COMMON_REDACTIONS:
        text = pattern.sub(replacement, text)
    return text


def print_summary(summary: Dict, as_json: bool) -> None:
    if as_json:
        print(json.dumps(summary, ensure_ascii=False, indent=2))
        return
    print("===== 把脉云诊所 · 日志诊断摘要 =====")
    print("起始时间: %s" % summary["since"])
    print("日志文件: %d 个，读取 %d 行" % (len(summary["files"]), summary["lines"]))
    levels = summary["levels"]
    print("级别分布: " + " ".join("%s=%s" % (k, levels.get(k, 0))
                                  for k in ("ERROR", "WARN", "INFO", "DEBUG", "TRACE")))
    http = summary["http"]
    print("HTTP: total=%d 2xx=%d 3xx=%d 4xx=%d 5xx=%d" %
          (http["total"], http["2xx"], http["3xx"], http["4xx"], http["5xx"]))
    print("")
    if summary.get("noise"):
        print("噪声过滤: " + "，".join("%s ×%d" % (k, v) for k, v in summary["noise"].items())
              + "（可用 errors 查看）")
        print("")
    if summary["errors"]:
        print("Top 错误/异常:")
        for index, item in enumerate(summary["errors"], 1):
            where = "%s:%s" % (item["file"], item["line"]) if item["file"] else item["logger"]
            print("  %2d. %-45s ×%-4d 最近=%s  %s" %
                  (index, item["key"][:45], item["count"], item["last"], where))
            print("      示例: %s" % item["message"][:180])
            if item.get("requestId"):
                print("      requestId: %s" % item["requestId"])
    else:
        print("Top 错误/异常: 未发现 ERROR/异常")
    print("")
    if summary["signals"]:
        print("危险信号:")
        for label, count in summary["signals"].items():
            print("  - %-28s ×%d" % (label, count))
    else:
        print("危险信号: 未命中常见故障特征")
    print("")
    if http["top5xx"]:
        print("5xx Top 路径:")
        for path, count in http["top5xx"]:
            print("  - %-60s ×%d" % (path[:60], count))
        print("")
    if http["slow"]:
        print("慢请求 Top:")
        for row in http["slow"]:
            print("  - %6.3fs %s %s -> %s" %
                  (row["requestTime"] or 0, row["method"], row["path"], row["status"]))
        print("")
    else:
        print("慢请求: 未发现 request_time 字段（可在 nginx log_format 增加 $request_time）")
        print("")
    if summary["sql"]:
        print("SQL 热点（按出现次数）:")
        for sql, count in summary["sql"]:
            print("  - ×%-4d %s" % (count, sql[:150]))
        print("")
    print("日志文件新鲜度:")
    for item in summary["files"][:20]:
        if item.get("error"):
            print("  - %s  读取失败: %s" % (item["path"], item["error"]))
        else:
            print("  - %s  行=%d  条目=%d  mtime=%s" %
                  (item["path"], item.get("lines", 0), item.get("entries", 0), item.get("mtime", "")))
    print("")


def command_errors(result: LoadResult, args) -> int:
    keyword = (args.grep or "").lower()
    entries = [entry for entry in result.entries if entry.level == "ERROR" or entry.exception()]
    if keyword:
        entries = [entry for entry in entries if keyword in entry.text().lower()
                   or keyword in entry.logger.lower() or keyword in entry.request_id.lower()]
    entries = entries[-args.limit:]
    if args.json:
        print(json.dumps([entry.to_dict() for entry in entries], ensure_ascii=False, indent=2))
        return 0
    if not entries:
        print("未发现符合条件的错误日志。")
        return 0
    print("最近 %d 条错误日志:" % len(entries))
    for entry in entries:
        print("")
        print("[%s] %-5s %s" % (entry.ts.strftime("%Y-%m-%d %H:%M:%S"), entry.level,
                                  entry.file or entry.logger))
        print("  %s" % entry.message)
        if entry.request_id:
            print("  requestId=%s" % entry.request_id)
        for line in entry.stack[:8]:
            print("  %s" % line)
    return 0


def command_trace(result: LoadResult, args) -> int:
    keyword = args.keyword.lower()
    matched = []
    for entry in result.entries:
        haystack = " ".join([entry.message, entry.logger, entry.thread,
                             entry.request_id, "\n".join(entry.stack)]).lower()
        if keyword in haystack:
            matched.append(entry)
    matched = matched[-args.limit:]
    http_matched = [row for row in result.http if keyword in row.path.lower() or keyword in row.raw.lower()]
    if not matched and not http_matched:
        print("未找到包含 %r 的日志。" % args.keyword)
        return 1
    print("请求/关键字: %s  命中日志 %d 条，HTTP %d 条" %
          (args.keyword, len(matched), len(http_matched)))
    for entry in matched:
        print("")
        print("[%s] %-5s %s  thread=%s" %
              (entry.ts.strftime("%Y-%m-%d %H:%M:%S"), entry.level,
               entry.file or entry.logger, entry.thread))
        print("  %s" % entry.message)
        if entry.request_id:
            print("  requestId=%s" % entry.request_id)
        for line in entry.stack[:10]:
            print("  %s" % line)
    for row in http_matched[-20:]:
        print("")
        print("[HTTP] %s %s -> %s%s" %
              (row.method, row.path, row.status,
               ("  %.3fs" % row.request_time) if row.request_time is not None else ""))
    return 0


def command_slow(result: LoadResult, args) -> int:
    rows = [row for row in result.http if row.request_time is not None]
    if not rows:
        print("未发现 request_time 字段。请在 nginx log_format 中增加 $request_time $upstream_response_time。")
        return 1
    rows.sort(key=lambda item: item.request_time or 0, reverse=True)
    print("慢请求 Top %d:" % min(args.limit, len(rows)))
    for row in rows[:args.limit]:
        print("%8.3fs  %s %-60s -> %s  (%s)" %
              (row.request_time or 0, row.method, row.path[:60], row.status,
               row.ts.strftime("%Y-%m-%d %H:%M:%S")))
    return 0


def command_sql(result: LoadResult, args) -> int:
    sqls = Counter()
    for entry in result.entries:
        match = SQL_RE.search(entry.message)
        if match:
            sql = re.sub(r"\s+", " ", match.group(1)).strip()
            sqls[normalize_message(sql)[:200]] += 1
    if not sqls:
        print("未发现 MyBatis Preparing 日志；请确认日志级别或开启 SQL 日志。")
        return 1
    print("SQL 热点 Top %d（仅统计出现次数，不含耗时）:" % min(args.limit, len(sqls)))
    for sql, count in sqls.most_common(args.limit):
        print("%5d  %s" % (count, sql))
    return 0


def command_health(result: LoadResult, args) -> int:
    print("===== 服务与日志健康检查 =====")
    status_script = args.root / "deploy" / "status.sh"
    status_ok = 0
    if status_script.exists() and not args.no_status:
        print("")
        print("-- deploy/status.sh --")
        try:
            proc = subprocess.run([str(status_script)], cwd=str(args.root),
                                  capture_output=True, text=True, timeout=20)
            print(proc.stdout.strip())
            if proc.stderr.strip():
                print(proc.stderr.strip())
            status_ok = proc.returncode
        except Exception as exc:
            print("执行 status.sh 失败: %s" % exc)
            status_ok = 1
    print("")
    print("-- 日志文件 --")
    if not result.files:
        print("未发现日志文件（检查 --root / --log-dir）")
        return 1
    latest = None
    for item in result.files:
        print("%-70s 行=%-8d 大小=%-10d mtime=%s" %
              (item["path"], item.get("lines", 0), item.get("size", 0), item.get("mtime", "")))
        if item.get("mtime"):
            latest = max(latest or item["mtime"], item["mtime"])
    print("最近更新: %s" % latest)
    print("")
    error_entries = [entry for entry in result.entries if entry.level == "ERROR"]
    print("最近 ERROR: %d 条" % len(error_entries))
    for entry in error_entries[-5:]:
        print("  [%s] %s" % (entry.ts.strftime("%Y-%m-%d %H:%M:%S"), entry.message[:160]))
    print("")
    total, used, free = shutil.disk_usage(str(args.root))
    print("磁盘: 总=%.1fGB 已用=%.1fGB 可用=%.1fGB" %
          (total / 1e9, used / 1e9, free / 1e9))
    return 1 if status_ok != 0 and not args.no_status else 0


def build_report(summary: Dict) -> str:
    lines = ["# 把脉云诊所 · 日志诊断报告", ""]
    lines.append("- 生成时间：%s" % datetime.now().strftime("%Y-%m-%d %H:%M:%S"))
    lines.append("- 起始时间：%s" % summary["since"])
    lines.append("- 日志文件：%d 个，读取 %d 行" % (len(summary["files"]), summary["lines"]))
    lines.append("")
    lines.append("> 本报告由 `deploy/diagnose.sh report` 生成，含日志原文，可能包含患者信息，请勿直接外发。")
    lines.append("")
    lines.append("## 1. 级别分布")
    lines.append("")
    levels = summary["levels"]
    lines.append("| 级别 | 数量 |")
    lines.append("| --- | --- |")
    for key in ("ERROR", "WARN", "INFO", "DEBUG", "TRACE"):
        lines.append("| %s | %s |" % (key, levels.get(key, 0)))
    lines.append("")
    lines.append("## 2. 噪声过滤")
    lines.append("")
    if summary.get("noise"):
        lines.append("| 类型 | 次数 |")
        lines.append("| --- | --- |")
        for label, count in summary["noise"].items():
            lines.append("| %s | %d |" % (label, count))
    else:
        lines.append("无")
    lines.append("")
    lines.append("## 3. Top 错误/异常")
    lines.append("")
    if summary["errors"]:
        for index, item in enumerate(summary["errors"], 1):
            lines.append("### %d. %s ×%d" % (index, item["key"], item["count"]))
            lines.append("")
            lines.append("- 时间：%s ~ %s" % (item["first"], item["last"]))
            lines.append("- 位置：%s" % (("%s:%s" % (item["file"], item["line"]))
                                          if item["file"] else item["logger"]))
            if item.get("requestId"):
                lines.append("- requestId：`%s`" % item["requestId"])
            lines.append("")
            lines.append("```text")
            lines.append(redact(item["message"]))
            for stack_line in item.get("stack", [])[:8]:
                lines.append(redact(stack_line))
            lines.append("```")
            lines.append("")
    else:
        lines.append("未发现 ERROR/异常。")
        lines.append("")
    lines.append("## 4. 危险信号")
    lines.append("")
    if summary["signals"]:
        lines.append("| 信号 | 次数 |")
        lines.append("| --- | --- |")
        for label, count in summary["signals"].items():
            lines.append("| %s | %d |" % (label, count))
    else:
        lines.append("未命中常见故障特征。")
    lines.append("")
    lines.append("## 5. HTTP 状态")
    lines.append("")
    http = summary["http"]
    lines.append("- 总请求：%d；2xx=%d，3xx=%d，4xx=%d，5xx=%d" %
                 (http["total"], http["2xx"], http["3xx"], http["4xx"], http["5xx"]))
    lines.append("")
    if http["top5xx"]:
        lines.append("| 5xx 路径 | 次数 |")
        lines.append("| --- | --- |")
        for path, count in http["top5xx"]:
            lines.append("| `%s` | %d |" % (path, count))
        lines.append("")
    if http["slow"]:
        lines.append("### 慢请求 Top")
        lines.append("")
        for row in http["slow"]:
            lines.append("- `%.3fs` %s `%s` -> %s" %
                         (row["requestTime"] or 0, row["method"], row["path"], row["status"]))
        lines.append("")
    lines.append("## 6. SQL 热点")
    lines.append("")
    if summary["sql"]:
        for sql, count in summary["sql"]:
            lines.append("- ×%d `%s`" % (count, sql[:180].replace("`", "'")))
    else:
        lines.append("未发现 MyBatis Preparing 日志。")
    lines.append("")
    lines.append("## 7. 日志文件")
    lines.append("")
    lines.append("| 文件 | 行数 | 条目 | 最后更新 |")
    lines.append("| --- | --- | --- | --- |")
    for item in summary["files"]:
        lines.append("| `%s` | %s | %s | %s |" %
                     (item["path"], item.get("lines", 0), item.get("entries", 0), item.get("mtime", "")))
    lines.append("")
    lines.append("## 8. 建议")
    lines.append("")
    lines.append("1. 先按 Top 异常和 requestId 在原始日志中检索完整调用链。")
    lines.append("2. 5xx 结合 nginx 访问日志定位接口与客户端 IP。")
    lines.append("3. 数据库死锁/连接失败优先检查 MySQL 状态、连接池与慢查询。")
    lines.append("4. 本报告含日志原文，外发前请脱敏。")
    return "\n".join(lines)


def command_report(result: LoadResult, args) -> int:
    summary = build_summary(result)
    content = build_report(summary)
    if args.out:
        output = Path(args.out)
        if not output.is_absolute():
            output = args.root / output
    else:
        output = args.root / "Doc" / ("诊断报告-%s.md" % datetime.now().strftime("%Y%m%d-%H%M%S"))
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(content, encoding="utf-8")
    print("诊断报告已生成: %s" % output)
    return 0


def add_common(sub, since=True):
    if since:
        sub.add_argument("--since", default="24h", help="时间范围，如 30m/12h/7d 或 2026-12-04 10:00:00")
    sub.add_argument("--log-dir", action="append", default=[], help="额外日志目录，可重复")
    sub.add_argument("--limit", type=int, default=20, help="输出条数")


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="把脉云诊所后台日志诊断工具")
    parser.add_argument("--root", default=str(DEFAULT_ROOT), help="项目根目录")
    sub = parser.add_subparsers(dest="command", required=True)

    p = sub.add_parser("summary", help="错误/信号/HTTP/SQL 汇总")
    add_common(p)
    p.add_argument("--json", action="store_true")

    p = sub.add_parser("errors", help="查看最近错误")
    add_common(p)
    p.add_argument("--grep", default="")
    p.add_argument("--json", action="store_true")

    p = sub.add_parser("trace", help="按 requestId/路径/关键字追踪")
    add_common(p)
    p.add_argument("keyword")

    p = sub.add_parser("slow", help="慢请求 Top")
    add_common(p)

    p = sub.add_parser("sql", help="SQL 热点")
    add_common(p)

    p = sub.add_parser("health", help="服务/日志/磁盘健康检查")
    add_common(p)
    p.add_argument("--no-status", action="store_true")

    p = sub.add_parser("report", help="生成 Markdown 诊断报告")
    add_common(p)
    p.add_argument("--out", default="")
    return parser


def main(argv=None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    args.root = Path(args.root).resolve()
    try:
        since = parse_since(args.since)
    except ValueError as exc:
        print(str(exc))
        return 2
    result = load_logs(args.root, args.log_dir, since)
    if args.command == "summary":
        print_summary(build_summary(result), args.json)
        return 0
    if args.command == "errors":
        return command_errors(result, args)
    if args.command == "trace":
        return command_trace(result, args)
    if args.command == "slow":
        return command_slow(result, args)
    if args.command == "sql":
        return command_sql(result, args)
    if args.command == "health":
        return command_health(result, args)
    if args.command == "report":
        return command_report(result, args)
    parser.print_help()
    return 2


if __name__ == "__main__":
    sys.exit(main())
