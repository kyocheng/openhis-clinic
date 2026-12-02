<template>
  <div style="padding: 40px;">
    <el-alert
      title="该功能已停用"
      type="info"
      :closable="false"
      show-icon
      description="原页面为第三方外链（随访/大屏），已按安全要求关闭外部访问。"
    />
  </div>
</template>

<script>
export default {
  name: 'ExternalLinkDisabled'
}
</script>
