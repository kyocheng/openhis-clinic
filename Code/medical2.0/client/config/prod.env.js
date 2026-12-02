'use strict'
module.exports = {
  NODE_ENV: '"production"',
  // 同源部署：前端与后端经同一域名反代（nginx 或 deploy/frontend-server.js）
  BASE_API: '"/api"',

  // 报表/在线预览默认关闭外部地址；如需外部服务，请显式配置并自行评估。
  REPORT_CLIENT_URL: '""',
  REPORT_SERVER_URL: '""',
  REPORT_URL: '""',
  FILE_PREVIEW_URL: '""',
  KK_FILE_URL: '""'
}
