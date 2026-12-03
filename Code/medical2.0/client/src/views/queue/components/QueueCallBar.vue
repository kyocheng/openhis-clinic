<template>
  <div class="queue-call-bar">
    <div class="qcb-head">
      <span class="qcb-title">叫号</span>
      <el-select
        v-if="!currentUserIsDoctor"
        v-model="doctorId"
        size="mini"
        class="qcb-select"
        placeholder="选择医生"
        @change="onDoctorChange">
        <el-option
          v-for="doc in doctors"
          :key="doc.doctorId"
          :label="doc.doctorName + (doc.waiting ? '（候诊' + doc.waiting + '）' : '')"
          :value="doc.doctorId">
        </el-option>
      </el-select>
      <el-button
        class="qcb-next"
        size="mini"
        type="primary"
        :disabled="!doctorId"
        @click="callNext">
        叫下一位
      </el-button>
    </div>

    <div class="qcb-current" v-if="current">
      <span class="qcb-no">{{ current.ticketNo }}</span>
      <span class="qcb-name">{{ current.patientName }}</span>
      <span class="qcb-actions">
        <el-button type="text" size="mini" @click="recall">重呼</el-button>
        <el-button type="text" size="mini" @click="pass">过号</el-button>
      </span>
    </div>
    <div class="qcb-idle" v-else>当前暂无叫号</div>

    <div class="qcb-waiting" v-if="waiting > 0">
      候诊 {{ waiting }} 人
      <span v-if="waitingNos.length" class="qcb-nos">{{ waitingNos.join('  ') }}</span>
    </div>
  </div>
</template>

<script>
  import {getMyQueue, callNext as callNextApi, recallTicket, passTicket} from '@/api/queue'

  /**
   * 医生叫号条（医生工作台、医生门诊共用）。
   *
   * - 医生本人：只显示自己的队列；
   * - 管理员/前台：显示医生下拉，可切换医生，并通过 doctor-change 通知父页面过滤患者列表；
   * - 每 5 秒刷新当前叫号/候诊。
   */
  export default {
    name: 'QueueCallBar',
    data() {
      return {
        doctorId: null,
        doctorName: '',
        currentUserIsDoctor: false,
        doctors: [],
        current: null,
        waiting: 0,
        waitingNos: [],
        timer: null,
        lastEmitted: null
      }
    },
    methods: {
      async load() {
        try {
          const res = await getMyQueue(this.doctorId)
          if (res.code == 100 && res.data) {
            const data = res.data
            if (data.doctorId) {
              this.doctorId = data.doctorId
            }
            this.doctorName = data.doctorName || ''
            this.currentUserIsDoctor = !!data.currentUserIsDoctor
            this.doctors = data.doctors || []
            this.current = data.current || null
            this.waiting = data.waiting || 0
            this.waitingNos = data.waitingNos || []

            if (this.doctorId && this.doctorId !== this.lastEmitted) {
              this.lastEmitted = this.doctorId
              this.$emit('doctor-change', this.doctorId)
            }
          }
        } catch (e) {
          // 轮询失败静默处理
        }
      },
      onDoctorChange() {
        this.current = null
        this.waiting = 0
        this.waitingNos = []
        this.load()
      },
      async callNext() {
        if (!this.doctorId) {
          await this.load()
        }
        if (!this.doctorId) {
          this.$message.warning('请选择医生后再叫号')
          return
        }
        try {
          const res = await callNextApi(this.doctorId)
          if (res.code == 100) {
            const data = res.data || {}
            if (data.empty) {
              this.$message.warning('当前暂无待叫号患者，大屏已同步')
            } else if (data.current) {
              this.$message.success('正在叫号：' + data.current.ticketNo + ' ' + data.current.patientName)
            }
            this.load()
          } else {
            this.$message.error(res.msg || '叫号失败')
          }
        } catch (e) {
          this.$message.error('叫号失败，请稍后重试')
        }
      },
      async recall() {
        if (!this.current || !this.current.ticketId) {
          return
        }
        try {
          const res = await recallTicket(this.current.ticketId)
          if (res.code == 100) {
            this.$message.success('已重呼')
            this.load()
          } else {
            this.$message.error(res.msg || '重呼失败')
          }
        } catch (e) {
          this.$message.error('重呼失败')
        }
      },
      async pass() {
        if (!this.current || !this.current.ticketId) {
          return
        }
        try {
          await this.$confirm('确认将该患者标记为过号吗？', '提示', {type: 'warning'})
        } catch (e) {
          return
        }
        try {
          const res = await passTicket(this.current.ticketId)
          if (res.code == 100) {
            this.$message.success('已过号，大屏已同步')
            this.load()
          } else {
            this.$message.error(res.msg || '过号失败')
          }
        } catch (e) {
          this.$message.error('过号失败')
        }
      }
    },
    mounted() {
      this.load()
      this.timer = setInterval(this.load, 5000)
    },
    beforeDestroy() {
      if (this.timer) {
        clearInterval(this.timer)
        this.timer = null
      }
    }
  }
</script>

<style scoped>
  .queue-call-bar {
    padding: 8px 10px;
    border-bottom: 1px solid #ebeef5;
    background: #f8fbff;
  }

  .qcb-head {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
  }

  .qcb-title {
    margin-right: 6px;
    font-size: 13px;
    font-weight: 600;
    color: #303133;
  }

  .qcb-select {
    flex: 1 1 120px;
    min-width: 110px;
    margin-right: 6px;
  }

  .qcb-next {
    margin-left: auto;
  }

  .qcb-current {
    display: flex;
    align-items: center;
    margin-top: 6px;
    font-size: 13px;
    color: #303133;
  }

  .qcb-no {
    margin-right: 6px;
    font-size: 18px;
    font-weight: 700;
    color: #409eff;
    font-family: Menlo, Consolas, monospace;
  }

  .qcb-name {
    margin-right: auto;
  }

  .qcb-actions {
    white-space: nowrap;
  }

  .qcb-idle {
    margin-top: 6px;
    font-size: 12px;
    color: #909399;
  }

  .qcb-waiting {
    margin-top: 4px;
    font-size: 12px;
    color: #606266;
  }

  .qcb-nos {
    margin-left: 6px;
    color: #909399;
  }
</style>
