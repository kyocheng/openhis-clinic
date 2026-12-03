#!/usr/bin/env bash
#
# 把脉云诊所 · 重新构建前端 dist
#
# 说明：
#   - 使用 .runtime/node12（node-sass 4.14.1 只有 darwin-x64-72 / Node 12 预编译二进制）
#   - 构建配置已在源码中固定：
#       build/webpack.prod.conf.js  DefinePlugin -> config/prod.env（NODE_ENV=production，路由懒加载）
#       config/prod.env.js          BASE_API    -> "/api"（走同源反向代理）
#     因此本脚本不再临时改动任何配置文件。
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"
CLIENT_DIR="$ROOT_DIR/Code/medical2.0/client"
NODE_BIN_DIR="$ROOT_DIR/.runtime/node12/bin"

[[ -x "$NODE_BIN_DIR/node" ]] || { echo "缺少 $NODE_BIN_DIR/node"; exit 1; }

echo "[build] Node: $("$NODE_BIN_DIR/node" -v)  目录: $CLIENT_DIR"
cd "$CLIENT_DIR"
export PATH="$NODE_BIN_DIR:$PATH"
export NODE_OPTIONS=--max-old-space-size=4096
node build/build.js

echo "[build] 校验产物"
"$NODE_BIN_DIR/node" -e '
const fs=require("fs");
const idx=fs.readFileSync("dist/index.html","utf8");
const app=(idx.match(/static\/js\/app\.[a-z0-9]+\.js/)||[])[0];
if(!app){console.error("dist/index.html 中找不到 app bundle");process.exit(1);}
const js=fs.readFileSync("dist/"+app,"utf8");
console.log("  app:", app);
console.log("  BASE_API 本地代理:", js.includes("\"/api\""));
const isProd=js.includes("_import_production")||js.includes("productionTip=!1");
console.log("  NODE_ENV:", isProd ? "production" : "未知");
console.log("  异步 chunk 数:", fs.readdirSync("dist/static/js").length);
'
echo "[build] 完成"
