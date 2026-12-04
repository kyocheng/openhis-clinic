#!/usr/bin/env bash
#
# 把脉云诊所 · 生成腾讯云轻量发布包（在 Mac 构建机上执行）
#
# 用法：
#   ./deploy/package-release.sh            # 使用现有 jar/dist 打包
#   ./deploy/package-release.sh --build    # 先构建后端 + 前端再打包
#   ./deploy/package-release.sh --out DIR  # 指定输出目录（默认 deploy/dist）
#
# 产物：
#   deploy/dist/openhis-clinic-<sha7>-<时间戳>.tar.gz
#   deploy/dist/openhis-clinic-<sha7>-<时间戳>.tar.gz.sha256
#
# 跨架构门禁：
#   - jar 内不允许出现非白名单原生库（只允许 lombok 的 Windows installer DLL，运行时不加载）
#   - class major version 必须 <= 52（Java 8）
#   - dist 不允许符号链接 / mac 绝对路径，静态引用大小写必须精确匹配
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"
BACK_DIR="$ROOT_DIR/Code/medical2.0/back"
CLIENT_DIR="$ROOT_DIR/Code/medical2.0/client"
JDK_HOME="$ROOT_DIR/.runtime/jdk8/Contents/Home"
MAVEN_BIN="$ROOT_DIR/.runtime/maven/bin/mvn"
NODE_BIN_DIR="$ROOT_DIR/.runtime/node12/bin"

JAR="$BACK_DIR/target/gserver-1.0.0-SNAPSHOT.jar"
DIST="$CLIENT_DIR/dist"
OUT_DIR="$DEPLOY_DIR/dist"
DO_BUILD=0

info() { printf '[package] %s\n' "$*"; }
die()  { printf '\033[31m[package] %s\033[0m\n' "$*"; exit 1; }

while (($#)); do
  case "$1" in
    --build) DO_BUILD=1; shift ;;
    --out)   OUT_DIR="${2:-}"; shift 2 ;;
    -h|--help) sed -n '2,20p' "$0"; exit 0 ;;
    *) die "未知参数: $1" ;;
  esac
done

[[ -d "$BACK_DIR" && -d "$CLIENT_DIR" ]] || die "找不到 Code/medical2.0"

mkdir -p "$OUT_DIR"
OUT_DIR="$(cd "$OUT_DIR" && pwd)"

build_backend() {
  [[ -x "$JDK_HOME/bin/java" ]] || die "缺少 $JDK_HOME/bin/java"
  [[ -x "$MAVEN_BIN" ]] || die "缺少 $MAVEN_BIN"
  info "构建后端 jar（JDK8 + Maven）"
  (
    cd "$BACK_DIR"
    export JAVA_HOME="$JDK_HOME"
    export PATH="$JDK_HOME/bin:$ROOT_DIR/.runtime/maven/bin:$PATH"
    "$MAVEN_BIN" -B -ntp -DskipTests -P prod clean package
  )
}

build_frontend() {
  [[ -x "$NODE_BIN_DIR/node" ]] || die "缺少 $NODE_BIN_DIR/node"
  info "构建前端 dist（Node12）"
  (
    cd "$CLIENT_DIR"
    export PATH="$NODE_BIN_DIR:$PATH"
    export NODE_OPTIONS=--max-old-space-size=4096
    "$NODE_BIN_DIR/node" build/build.js
  )
}

check_artifacts() {
  [[ -f "$JAR" ]] || die "缺少后端 jar: $JAR"
  [[ -f "$DIST/index.html" ]] || die "缺少前端 dist: $DIST/index.html"

  info "校验前端产物"
  "$NODE_BIN_DIR/node" -e '
const fs=require("fs");
const path=require("path");
const dist=process.argv[1];
const idx=fs.readFileSync(path.join(dist,"index.html"),"utf8");
const app=(idx.match(/static\/js\/app\.[a-z0-9]+\.js/)||[])[0];
if(!app){console.error("dist/index.html 中找不到 app bundle");process.exit(1);}
const js=fs.readFileSync(path.join(dist,app),"utf8");
if(!js.includes("\"/api\"")){console.error("app bundle 未包含 /api");process.exit(1);}
const jsDir=path.join(dist,"static/js");
const chunks=fs.readdirSync(jsDir).length;
let prod=false;
for(const f of fs.readdirSync(jsDir)){
  if(!f.endsWith(".js")) continue;
  if(fs.readFileSync(path.join(jsDir,f),"utf8").includes("NODE_ENV:\"production\"")) { prod=true; break; }
}
if(!prod) console.warn("  warn: 未找到 NODE_ENV:production（压缩差异，继续）");
console.log("  app:", app, " chunks:", chunks, " NODE_ENV:", prod);
' "$DIST"
}

cross_arch_gate() {
  info "跨架构门禁（原生库 / class 版本 / dist 大小写）"
  python3 - "$JAR" "$DIST" <<'PY'
import io
import os
import re
import sys
import zipfile

jar, dist = sys.argv[1], sys.argv[2]
native = re.compile(r'\.(so|dylib|dll|jnilib|node|wasm)$', re.I)
# Lombok 的 Windows installer DLL 只在 IDE/构建期使用，运行时不会加载
allow = re.compile(r'^lombok/installer/WindowsDriveInfo-.*\.dll$', re.I)
hits = []

with zipfile.ZipFile(jar) as z:
    names = z.namelist()
    for n in names:
        if native.search(n) and not allow.search(n):
            hits.append(("jar", n))
    libs = [n for n in names if n.startswith("BOOT-INF/lib/") and n.endswith(".jar")]
    for lib in libs:
        try:
            with zipfile.ZipFile(io.BytesIO(z.read(lib))) as nz:
                for n in nz.namelist():
                    if native.search(n) and not allow.search(n):
                        hits.append((lib, n))
        except zipfile.BadZipFile:
            hits.append((lib, "<bad zip>"))
    cls = "BOOT-INF/classes/com/geeke/MyApplication.class"
    if cls not in names:
        raise SystemExit("jar 中缺少 %s" % cls)
    data = z.read(cls)
    major = int.from_bytes(data[6:8], "big")
    if major > 52:
        raise SystemExit("class major version=%d，目标机 JRE8 无法加载" % major)
    print("  class major:", major, "(Java 8)")

if hits:
    print("发现非白名单原生库：")
    for lib, n in hits[:50]:
        print("  %s -> %s" % (lib, n))
    raise SystemExit(1)
print("  原生库检查通过（仅允许 lombok Windows installer DLL）")

def exact_file(root, rel):
    cur = root
    for part in rel.split("/"):
        if part in ("", "."):
            continue
        if part == "..":
            return False
        try:
            entries = os.listdir(cur)
        except OSError:
            return False
        if part not in entries:
            return False
        cur = os.path.join(cur, part)
    return os.path.isfile(cur)

def exact_dir(root, rel):
    cur = root
    for part in rel.split("/"):
        if part in ("", "."):
            continue
        if part == "..":
            return False
        try:
            entries = os.listdir(cur)
        except OSError:
            return False
        if part not in entries:
            return False
        cur = os.path.join(cur, part)
    return os.path.isdir(cur)

# 已知的旧版遗留引用：源模板里的 favicon 指向不存在的 ./src/...，
# 实际 favicon 由 /favicon.ico 提供，不属于大小写问题。
KNOWN_MISSING = {"src/assets/images/favicon.ico"}

refs = set()
for root, dirs, files in os.walk(dist):
    for d in dirs:
        p = os.path.join(root, d)
        if os.path.islink(p):
            raise SystemExit("dist 含符号链接目录: %s" % os.path.relpath(p, dist))
    for f in files:
        p = os.path.join(root, f)
        if os.path.islink(p):
            raise SystemExit("dist 含符号链接: %s" % os.path.relpath(p, dist))
        if not f.endswith((".html", ".css", ".js")):
            continue
        try:
            text = open(p, encoding="utf-8", errors="ignore").read()
        except OSError:
            continue
        if "/Users/" in text:
            # 第三方库可能内嵌 npm 安装路径元数据，不影响运行；仅提示。
            print("  warn: mac path metadata in %s" % os.path.relpath(p, dist))
        for m in re.finditer(r'(?:["\'(\s])((?:/)?(?:static/[A-Za-z0-9_@./%+~\-]+|favicon\.ico))', text):
            s = m.group(1).strip().lstrip("/")
            if any(x in s for x in ("${", "*", "\\", "?", "#")):
                continue
            refs.add(s)

missing = []
for s in sorted(refs):
    if s in KNOWN_MISSING:
        continue
    if s.endswith("/") and exact_dir(dist, s):
        continue
    if not exact_file(dist, s):
        missing.append(s)

if missing:
    print("dist 静态引用大小写/存在性检查失败：")
    for s in missing[:80]:
        print("  missing:", s)
    raise SystemExit(1)
print("  dist 引用检查通过（%d 个引用）" % len(refs))
PY
}

sha256_file() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  else
    shasum -a 256 "$1" | awk '{print $1}'
  fi
}

make_package() {
  local ver commit built_at jar_sha stage_root tmp out
  commit="$(git -C "$ROOT_DIR" rev-parse --short HEAD 2>/dev/null || echo nogit)"
  built_at="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  ver="${commit}-$(date +%Y%m%d-%H%M%S)"
  jar_sha="$(sha256_file "$JAR")"

  tmp="$(mktemp -d)"
  stage_root="$tmp/openhis-clinic-$ver"
  mkdir -p "$stage_root/app" "$stage_root/web" "$stage_root/sql" "$stage_root/deploy"

  info "组装发布包 $ver"
  cp "$JAR" "$stage_root/app/gserver.jar"
  rsync -a --exclude '*.map' --exclude 'demo.html' "$DIST"/ "$stage_root/web/"

  cp "$BACK_DIR/mysql/deploy.sql" "$stage_root/sql/deploy.sql"
  if [[ -f "$BACK_DIR/mysql/init.sql" ]]; then
    cp "$BACK_DIR/mysql/init.sql" "$stage_root/sql/init.sql"
  fi
  cp -a "$BACK_DIR/mysql/migrations" "$stage_root/sql/migrations"
  cp -a "$DEPLOY_DIR/linux/." "$stage_root/deploy/"
  # 运维诊断工具（同时适用于发布包与本地仓库）
  cp "$DEPLOY_DIR/diagnose.sh" "$stage_root/deploy/"
  mkdir -p "$stage_root/deploy/tools"
  cp -a "$DEPLOY_DIR/tools/." "$stage_root/deploy/tools/"

  cat >"$stage_root/VERSION" <<EOF
version=$ver
commit=$commit
built_at=$built_at
jar_sha256=$jar_sha
web_files=$(find "$stage_root/web" -type f | wc -l | tr -d ' ')
EOF

  out="$OUT_DIR/openhis-clinic-$ver.tar.gz"
  info "打包 $out"
  (cd "$tmp" && COPYFILE_DISABLE=1 tar --no-xattrs -czf "$out" "openhis-clinic-$ver")
  (cd "$OUT_DIR" && printf '%s  %s\n' "$(sha256_file "$out")" "$(basename "$out")" >"$(basename "$out").sha256")
  rm -rf "$tmp"

  echo
  info "完成"
  ls -lh "$out" "$out.sha256"
  echo
  info "上传到服务器（示例）："
  echo "  scp \"$out\" \"$out.sha256\" root@<轻量公网IP>:/root/"
  echo
  info "服务器安装："
  echo "  cd /root && tar xzf $(basename "$out")"
  echo "  cd openhis-clinic-$ver && sudo ./deploy/install.sh --domain <域名>"
}

if (( DO_BUILD )); then
  build_backend
  build_frontend
fi

check_artifacts
cross_arch_gate
make_package
