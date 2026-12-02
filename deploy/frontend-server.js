#!/usr/bin/env node
/**
 * OpenHIS 云诊所 · 本地前端静态服务器
 *
 * 作用：
 *   1. 托管 Code/medical2.0/client/dist（生产构建产物）
 *   2. 把 /api/* 反向代理到本地后端（默认 127.0.0.1:7016），并去掉 /api 前缀
 *   3. 单页应用 history 路由回退（未命中静态资源时返回 index.html）
 *
 * 仅依赖 Node 内置模块，Node 12+ 均可运行（本地使用 .runtime/node16）。
 *
 * 可用环境变量：
 *   PORT        监听端口，默认 7020
 *   API_TARGET  后端地址，默认 http://127.0.0.1:7016
 *   ROOT        静态目录，默认 ../Code/medical2.0/client/dist
 */
'use strict';

const http = require('http');
const fs = require('fs');
const path = require('path');

const PORT = Number(process.env.PORT || 7020);
const API_TARGET = process.env.API_TARGET || 'http://127.0.0.1:7016';
const ROOT = path.resolve(
  process.env.ROOT || path.join(__dirname, '..', 'Code', 'medical2.0', 'client', 'dist')
);
const BACKEND = new URL(API_TARGET);

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.map': 'application/json; charset=utf-8',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.gif': 'image/gif',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
  '.webp': 'image/webp',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
  '.ttf': 'font/ttf',
  '.eot': 'application/vnd.ms-fontobject',
  '.otf': 'font/otf',
  '.mp4': 'video/mp4',
  '.swf': 'application/x-shockwave-flash',
  '.txt': 'text/plain; charset=utf-8',
  '.pdf': 'application/pdf',
  '.xlsx': 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  '.doc': 'application/msword',
  '.docx': 'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
};

const INDEX_HTML = path.join(ROOT, 'index.html');

// 安全响应头：禁止外部脚本/样式/图片/iframe/接口请求，阻断残留外链
const CSP = [
  "default-src 'self'",
  "script-src 'self' 'unsafe-inline' 'unsafe-eval'",
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data: blob:",
  "font-src 'self' data:",
  "connect-src 'self'",
  "frame-src 'self'",
  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self'"
].join('; ');

function setSecurityHeaders(res) {
  res.setHeader('Content-Security-Policy', CSP);
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('X-Frame-Options', 'SAMEORIGIN');
  res.setHeader('Referrer-Policy', 'no-referrer');
}

function log(...args) {
  const ts = new Date().toLocaleString('zh-CN', { hour12: false });
  console.log(`[${ts}] [frontend]`, ...args);
}

function mimeOf(file) {
  return MIME[path.extname(file).toLowerCase()] || 'application/octet-stream';
}

function sendFile(res, file, status) {
  setSecurityHeaders(res);
  fs.stat(file, (err, stat) => {
    if (err || !stat.isFile()) return sendIndex(res, status);
    res.writeHead(status || 200, {
      'Content-Type': mimeOf(file),
      'Content-Length': stat.size,
      'Cache-Control': 'no-cache'
    });
    fs.createReadStream(file).pipe(res);
  });
}

function sendIndex(res, status) {
  setSecurityHeaders(res);
  fs.readFile(INDEX_HTML, (err, buf) => {
    if (err) {
      res.writeHead(500, { 'Content-Type': 'text/plain; charset=utf-8' });
      return res.end('index.html 不存在，请先构建前端：deploy/README.md');
    }
    res.writeHead(status || 200, {
      'Content-Type': 'text/html; charset=utf-8',
      'Content-Length': buf.length,
      'Cache-Control': 'no-cache'
    });
    res.end(buf);
  });
}

/** /api/xxx -> 后端 /xxx */
function proxyToBackend(req, res) {
  const incoming = req.url || '/';
  const targetPath = incoming.replace(/^\/api/, '') || '/';
  const headers = Object.assign({}, req.headers, {
    host: BACKEND.host,
    'x-forwarded-host': req.headers.host || '',
    'x-forwarded-proto': 'http'
  });

  const upstream = http.request(
    {
      protocol: BACKEND.protocol,
      hostname: BACKEND.hostname,
      port: BACKEND.port || 80,
      method: req.method,
      path: targetPath,
      headers
    },
    (upRes) => {
      res.writeHead(upRes.statusCode || 502, upRes.headers);
      upRes.pipe(res);
    }
  );

  upstream.on('error', (err) => {
    log(`[proxy] 后端不可用: ${err.message}`);
    if (!res.headersSent) {
      res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
    }
    res.end(JSON.stringify({ code: '502', type: 'error', msg: '后端服务不可用，请检查 7016 端口的 gserver' }));
  });

  req.pipe(upstream);
}

function serveStatic(req, res) {
  const pathname = decodeURIComponent((req.url || '/').split('?')[0]);
  const relative = path.normalize(pathname).replace(/^([/\\])+/, '');
  const file = path.resolve(ROOT, relative);

  // 防目录穿越
  if (file !== ROOT && !file.startsWith(ROOT + path.sep)) {
    res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' });
    return res.end('forbidden');
  }

  fs.stat(file, (err, stat) => {
    if (!err && stat.isFile()) return sendFile(res, file);
    if (!err && stat.isDirectory()) {
      const idx = path.join(file, 'index.html');
      return fs.existsSync(idx) ? sendFile(res, idx) : sendIndex(res);
    }
    // history 路由回退
    sendIndex(res);
  });
}

const server = http.createServer((req, res) => {
  if (req.url === '/healthz') {
    res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' });
    return res.end('ok');
  }
  if (/^\/api(\/|$|\?)/.test(req.url || '')) return proxyToBackend(req, res);
  if (req.method !== 'GET' && req.method !== 'HEAD') {
    res.writeHead(405, { 'Content-Type': 'text/plain; charset=utf-8' });
    return res.end('method not allowed');
  }
  serveStatic(req, res);
});

// 后端 WebSocket（如有）透传
server.on('upgrade', (req, socket, head) => {
  if (!/^\/api(\/|$|\?)/.test(req.url || '')) return socket.destroy();
  const targetPath = (req.url || '/').replace(/^\/api/, '') || '/';
  const upstream = http.request({
    protocol: BACKEND.protocol,
    hostname: BACKEND.hostname,
    port: BACKEND.port || 80,
    method: 'GET',
    path: targetPath,
    headers: Object.assign({}, req.headers, { host: BACKEND.host })
  });
  upstream.on('upgrade', (upRes, upSocket) => {
    socket.write(
      `HTTP/1.1 101 Switching Protocols\r\n` +
        Object.entries(upRes.headers)
          .map(([k, v]) => `${k}: ${v}`)
          .join('\r\n') +
        '\r\n\r\n'
    );
    upSocket.pipe(socket);
    socket.pipe(upSocket);
  });
  upstream.on('error', () => socket.destroy());
  upstream.end();
});

server.listen(PORT, '127.0.0.1', () => {
  log(`静态目录: ${ROOT}`);
  log(`监听: http://127.0.0.1:${PORT}  (API -> ${API_TARGET})`);
});

process.on('SIGTERM', () => server.close(() => process.exit(0)));
process.on('SIGINT', () => server.close(() => process.exit(0)));
