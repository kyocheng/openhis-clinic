#!/usr/bin/env bash
#
# OpenHIS 云诊所 · 重新构建后端 jar
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"
BACK_DIR="$ROOT_DIR/Code/medical2.0/back"

JAVA_HOME_LOCAL="$ROOT_DIR/.runtime/jdk8/Contents/Home"
MAVEN_BIN="$ROOT_DIR/.runtime/maven/bin/mvn"

[[ -x "$JAVA_HOME_LOCAL/bin/java" ]] || { echo "缺少 $JAVA_HOME_LOCAL"; exit 1; }
[[ -x "$MAVEN_BIN" ]] || { echo "缺少 $MAVEN_BIN"; exit 1; }

export JAVA_HOME="$JAVA_HOME_LOCAL"
export PATH="$JAVA_HOME_LOCAL/bin:$ROOT_DIR/.runtime/maven/bin:$PATH"

echo "[build] JDK: $("$JAVA_HOME_LOCAL/bin/java" -version 2>&1 | head -1)"
cd "$BACK_DIR"
mvn -B -ntp -DskipTests -P prod clean package

JAR="$BACK_DIR/target/gserver-1.0.0-SNAPSHOT.jar"
[[ -f "$JAR" ]] || { echo "构建失败：$JAR 不存在"; exit 1; }
echo "[build] 产物: $JAR"
ls -lh "$JAR"

echo "[build] 重启后端"
"$DEPLOY_DIR/start.sh" backend
