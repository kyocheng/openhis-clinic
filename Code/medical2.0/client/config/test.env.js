'use strict'
module.exports = {
  NODE_ENV: '"test"',
  BASE_API: '"/api"',
  WEB_SOCKET_URL: '""',

  // 报表/文件预览默认走同源，避免构建产物包含外部地址
  REPORT_CLIENT_URL: '""',
  REPORT_SERVER_URL: '""',
  FILE_PREVIEW_URL: '""',
  KK_FILE_URL: '""'
}
