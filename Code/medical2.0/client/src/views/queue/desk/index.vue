<template>
  <div class="queue-desk">
    <el-card class="page-card" v-loading="loading">
      <div slot="header" class="card-header">
        <div>
          <span class="title">叫号大屏</span>
          <span class="subtitle">医生在「医生工作台 → 待就诊」中叫号，本页面用于监控与二维码设置</span>
        </div>
        <div>
          <span class="updated" v-if="board.now">更新于 {{ board.now }}</span>
          <el-button size="mini" icon="el-icon-refresh" @click="loadBoard">刷新</el-button>
        </div>
      </div>

      <div v-if="!rooms.length" class="empty-tip">今日暂无叫号记录。患者扫码登记或前台登记后会自动出现在这里。</div>

      <el-row :gutter="16" v-else>
        <el-col :xs="24" :sm="12" :md="8" :lg="6" v-for="room in rooms" :key="room.doctorId">
          <div class="room-card" :class="'is-' + room.state">
            <div class="room-head">
              <span class="office">{{ room.officeName }}</span>
              <span class="doctor">{{ room.doctorName }}</span>
            </div>
            <div class="room-state">{{ stateText(room.state) }}</div>
            <div class="room-no">{{ room.current ? room.current.ticketNo : '—' }}</div>
            <div class="room-patient">
              <template v-if="room.current">{{ room.current.patientName }}</template>
              <template v-else-if="room.state === 'idle'">暂无待叫号</template>
              <template v-else>等待叫号</template>
            </div>
            <div class="room-waiting" v-if="room.waitingNos && room.waitingNos.length">
              候诊号码：{{ room.waitingNos.join('  ') }}
            </div>
            <div class="room-count">等待 {{ room.waiting }} 人</div>
          </div>
        </el-col>
      </el-row>
    </el-card>

    <el-row :gutter="16">
      <el-col :xs="24" :md="12">
        <el-card class="page-card">
          <div slot="header" class="card-header">
            <span class="title">扫码登记二维码（打印张贴）</span>
            <el-button size="mini" type="text" @click="resetToken('appointment')">重置二维码</el-button>
          </div>
          <div class="qr-block">
            <div class="qr-box" ref="apptQr" v-if="appointmentUrl"></div>
            <div class="qr-box qr-placeholder" v-else>正在生成二维码…</div>
            <div class="qr-info">
              <p class="qr-label">打印张贴，或由候诊区大屏展示；患者微信扫码登记，当天登记提交后立即排号：</p>
              <el-input :value="appointmentUrl" readonly size="small"></el-input>
              <div class="qr-actions">
                <el-button size="mini" @click="copy(appointmentUrl)">复制链接</el-button>
              </div>
              <p class="qr-tip">二维码等同于诊所预约入口；重置后旧二维码立即失效。</p>
            </div>
          </div>
        </el-card>
      </el-col>

      <el-col :xs="24" :md="12">
        <el-card class="page-card">
          <div slot="header" class="card-header">
            <span class="title">候诊区大屏</span>
            <el-button size="mini" type="text" @click="resetToken('screen')">重置链接</el-button>
          </div>
          <div class="qr-block">
            <div class="qr-box" ref="screenQr" v-if="screenUrl"></div>
            <div class="qr-box qr-placeholder" v-else>正在生成二维码…</div>
            <div class="qr-info">
              <p class="qr-label">用电视浏览器打开以下地址并全屏：</p>
              <el-input :value="screenUrl" readonly size="small"></el-input>
              <div class="qr-actions">
                <el-button size="mini" @click="copy(screenUrl)">复制链接</el-button>
                <el-button size="mini" @click="testVoice">语音测试</el-button>
              </div>
              <p class="qr-tip">首次打开需点一次“开启语音播报”。链接包含令牌，请勿外传；泄露后可点“重置链接”。</p>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script>
  import MainUI from '@/views/components/mainUI'
  import QRCode from 'qrcodejs2'
  import {
    getQueueDesk,
    getQueueSettings,
    resetQueueToken
  } from '@/api/queue'

  export default {
    extends: MainUI,
    name: 'queue-desk',
    data() {
      return {
        loading: false,
        board: {
          clinicName: '',
          now: '',
          rooms: []
        },
        settings: null,
        timer: null
      }
    },
    computed: {
      rooms() {
        return (this.board && this.board.rooms) || []
      },
      screenUrl() {
        if (!this.settings || !this.settings.screenPath) {
          return ''
        }
        return window.location.origin + this.settings.screenPath
      },
      appointmentUrl() {
        if (!this.settings || !this.settings.appointmentPath) {
          return ''
        }
        return window.location.origin + this.settings.appointmentPath
      }
    },
    methods: {
      stateText(state) {
        if (state === 'calling') return '正在叫号'
        if (state === 'waiting') return '候诊中'
        return '暂无待叫号'
      },
      async loadBoard() {
        try {
          const res = await getQueueDesk()
          if (res.code == 100) {
            this.board = res.data || {rooms: []}
          } else {
            this.showMessage(res)
          }
        } catch (e) {
          this.outputError(e)
        }
      },
      async loadSettings() {
        try {
          const res = await getQueueSettings()
          if (res.code == 100) {
            this.settings = res.data
            this.$nextTick(this.renderQrs)
          } else {
            this.showMessage(res)
          }
        } catch (e) {
          this.outputError(e)
        }
      },
      renderQrs() {
        this.renderQr(this.$refs.screenQr, this.screenUrl)
        this.renderQr(this.$refs.apptQr, this.appointmentUrl)
      },
      renderQr(el, url) {
        if (!el || !url) {
          return
        }
        el.innerHTML = ''
        // 二维码用固定宽度，避免大屏/手机预览差异
        new QRCode(el, {
          text: url,
          width: 200,
          height: 200,
          colorDark: '#000000',
          colorLight: '#ffffff',
          correctLevel: QRCode.CorrectLevel.M
        })
      },
      async resetToken(type) {
        const name = type === 'screen' ? '大屏链接' : '预约二维码'
        try {
          await this.$confirm('重置后旧的' + name + '立即失效，确定继续吗？', '提示', {
            type: 'warning'
          })
        } catch (e) {
          return
        }
        try {
          const res = await resetQueueToken(type)
          if (res.code == 100) {
            this.settings = res.data
            this.$nextTick(this.renderQrs)
            this.$message.success(name + '已重置，请重新分发')
          } else {
            this.showMessage(res)
          }
        } catch (e) {
          this.outputError(e)
        }
      },
      copy(text) {
        if (!text) {
          return
        }
        if (navigator.clipboard && navigator.clipboard.writeText) {
          navigator.clipboard.writeText(text)
            .then(() => this.$message.success('已复制'))
            .catch(() => this.fallbackCopy(text))
        } else {
          this.fallbackCopy(text)
        }
      },
      fallbackCopy(text) {
        const textarea = document.createElement('textarea')
        textarea.value = text
        textarea.style.position = 'fixed'
        textarea.style.opacity = '0'
        document.body.appendChild(textarea)
        textarea.select()
        try {
          document.execCommand('copy')
          this.$message.success('已复制')
        } catch (e) {
          this.$message.warning('复制失败，请手动选择链接复制')
        }
        document.body.removeChild(textarea)
      },
      testVoice() {
        if (!window.speechSynthesis) {
          this.$message.warning('当前浏览器不支持语音播报，请使用 Chrome/Edge')
          return
        }
        const utterance = new SpeechSynthesisUtterance('语音测试：请 001 号 张* 到 内科 就诊')
        utterance.lang = 'zh-CN'
        utterance.rate = 0.95
        window.speechSynthesis.speak(utterance)
      }
    },
    mounted() {
      this.loadBoard()
      this.loadSettings()
      this.timer = setInterval(this.loadBoard, 5000)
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
  .queue-desk {
    padding: 16px;
    background: #f5f7fa;
    min-height: calc(100vh - 60px);
  }

  .page-card {
    margin-bottom: 16px;
    border-radius: 8px;
  }

  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .title {
    font-size: 16px;
    font-weight: 600;
    color: #303133;
  }

  .subtitle {
    margin-left: 12px;
    font-size: 12px;
    color: #909399;
  }

  .updated {
    margin-right: 12px;
    font-size: 12px;
    color: #909399;
  }

  .empty-tip {
    padding: 40px 0;
    text-align: center;
    color: #909399;
  }

  .room-card {
    margin-bottom: 16px;
    padding: 16px;
    border-radius: 8px;
    background: #fff;
    border: 1px solid #ebeef5;
    text-align: center;
  }

  .room-card.is-calling {
    border-color: #409eff;
    box-shadow: 0 0 0 1px #409eff inset;
  }

  .room-head {
    display: flex;
    justify-content: space-between;
    color: #606266;
    font-size: 13px;
  }

  .office {
    font-weight: 600;
    color: #303133;
  }

  .room-state {
    margin-top: 8px;
    font-size: 12px;
    color: #909399;
  }

  .is-calling .room-state {
    color: #409eff;
  }

  .room-no {
    margin: 6px 0 2px;
    font-size: 48px;
    font-weight: 700;
    line-height: 1.1;
    color: #409eff;
    font-family: Menlo, Consolas, monospace;
    letter-spacing: 2px;
  }

  .is-idle .room-no {
    color: #c0c4cc;
  }

  .room-patient {
    font-size: 15px;
    color: #303133;
    min-height: 22px;
  }

  .room-waiting {
    margin-top: 6px;
    font-size: 12px;
    color: #606266;
  }

  .room-count {
    margin-top: 4px;
    font-size: 12px;
    color: #909399;
  }

  .qr-block {
    display: flex;
    align-items: flex-start;
  }

  .qr-box {
    flex: 0 0 208px;
    width: 208px;
    height: 208px;
    padding: 4px;
    border: 1px solid #ebeef5;
    border-radius: 8px;
    background: #fff;
  }

  .qr-placeholder {
    display: flex;
    align-items: center;
    justify-content: center;
    color: #909399;
    font-size: 13px;
    text-align: center;
  }

  .qr-info {
    flex: 1;
    min-width: 0;
    padding-left: 16px;
  }

  .qr-label {
    margin: 0 0 8px;
    font-size: 13px;
    color: #606266;
  }

  .qr-actions {
    margin-top: 10px;
  }

  .qr-tip {
    margin: 10px 0 0;
    font-size: 12px;
    color: #909399;
    line-height: 1.5;
  }
</style>
