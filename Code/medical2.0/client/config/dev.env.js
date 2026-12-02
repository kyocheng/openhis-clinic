'use strict'
const merge = require('webpack-merge')

module.exports = merge({
  NODE_ENV: '"development"',
  BASE_API: '"/api"',

  // 报表/文件预览地址：默认留空，走同源；如确需外部服务，请在本地环境中显式配置并自行评估。
  // REPORT_CLIENT_URL: '""',
  // REPORT_SERVER_URL: '""',
  // FILE_PREVIEW_URL: '""',
  // KK_FILE_URL: '""',
})
