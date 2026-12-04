<template>
  <div v-loading="loading">
    <h2 class="page-title">学习包</h2>
    <p class="page-sub">
      把一套题库打包成 zip 带走，或在另一台设备/另一个账号导入。<strong>只打包题库内容</strong>，不含账号信息。
    </p>

    <el-tabs v-model="tab">
      <!-- ============ 导出 ============ -->
      <el-tab-pane label="导出" name="export">
        <div class="card">
          <div class="section-title">选择要导出的题库</div>
          <div v-if="!banks.length" class="muted small" style="margin-top: 12px">
            还没有自己的题库。先去
            <el-link type="primary" @click="$router.push('/banks')">题库页</el-link>
            下载或新建一套。
          </div>
          <el-radio-group v-else v-model="selectedBank" class="bank-list">
            <el-radio v-for="b in banks" :key="b.id" :value="b.id" class="bank-item" border>
              <div class="b-main">
                <span class="b-name">{{ b.name }}</span>
                <span class="muted small">{{ b.subject || '未填学科' }}</span>
              </div>
              <div class="muted small">{{ b.questionCount }} 题 · {{ b.groupCount }} 个题组</div>
            </el-radio>
          </el-radio-group>

          <div class="tip">
            包里包含：题库信息、知识点树、材料题组、题目（选项 / 答案 / 解析）。
            <br />包里<strong>不包含</strong>：错题本、收藏、答题记录、账号信息。
          </div>

          <el-button
            type="primary"
            style="margin-top: 16px"
            :loading="exporting"
            :disabled="!selectedBank"
            @click="doExport"
          >
            导出并下载
          </el-button>
          <span v-if="lastExport" class="muted small" style="margin-left: 12px">
            已生成 {{ lastExport.fileName }}（{{ (lastExport.fileSize / 1024).toFixed(0) }} KB）
          </span>
        </div>
      </el-tab-pane>

      <!-- ============ 导入 ============ -->
      <el-tab-pane label="导入" name="import">
        <div class="card">
          <input ref="fileInput" type="file" accept=".zip,.aisifu" hidden @change="onFile" />
          <div class="upload-row">
            <el-button type="primary" :loading="inspecting" @click="pick">选择学习包（.zip）</el-button>
            <span class="muted small">最多 200MB；校验只读包标识，不会解压全部内容</span>
            <el-button v-if="info" text @click="reset">重新选择</el-button>
          </div>

          <div v-if="info" class="inspect-card">
            <div class="i-row">
              <span class="i-label">来源</span>
              <span>{{ info.exportedBy || '未知' }}</span>
              <span class="muted small">{{ fmt(info.createdAt) }} 导出</span>
            </div>
            <div class="i-row">
              <span class="i-label">内容</span>
              <span class="chip">{{ info.counts?.questions || 0 }} 道题</span>
              <span class="chip">{{ info.counts?.groups || 0 }} 个题组</span>
              <span class="chip">{{ info.counts?.kps || 0 }} 个知识点</span>
            </div>
            <div class="i-row">
              <span class="i-label">标识</span>
              <span class="mono small muted">{{ info.bundleId }}</span>
            </div>
            <el-alert
              v-if="info.duplicate"
              type="warning"
              :closable="false"
              show-icon
              title="你之前导入过这个学习包"
              description="继续导入会再生成一套题库副本，不会覆盖已有题库。"
              style="margin-top: 10px"
            />
            <div class="i-actions">
              <el-button type="primary" :loading="importing" @click="doImport">
                {{ info.duplicate ? '仍要再导入一份' : '确认导入' }}
              </el-button>
              <span class="muted small">导入后可在自己的题库里自由修改，不影响导出方</span>
            </div>
          </div>

          <div v-if="result" class="result-card">
            <div class="r-title">导入完成</div>
            <div class="muted small">
              题库「{{ result.bankName }}」· {{ result.questions }} 题 · {{ result.groups }} 个题组
              <span v-if="result.skipped"> · 跳过 {{ result.skipped }} 条重复</span>
            </div>
            <el-button type="primary" plain style="margin-top: 10px" @click="$router.push('/banks/' + result.bankId)">
              去看看
            </el-button>
          </div>

          <div class="tip" style="margin-top: 16px">
            导入会在你自己的题库里新建一份副本（同名自动加序号），不会覆盖现有题库。
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api'

const loading = ref(false)
const tab = ref('export')
const banks = ref([])
const selectedBank = ref(null)
const exporting = ref(false)
const lastExport = ref(null)

const fileInput = ref(null)
const inspecting = ref(false)
const importing = ref(false)
const info = ref(null)
const result = ref(null)

function pick() {
  fileInput.value?.click()
}

function fmt(v) {
  if (!v) return ''
  return String(v).replace('T', ' ').slice(0, 16)
}

async function doExport() {
  exporting.value = true
  try {
    const r = await api.exportBundle(selectedBank.value)
    lastExport.value = r
    await api.downloadBundle(r.exportId, r.fileName)
    ElMessage.success(`已生成 ${r.questions} 题的题库包`)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    exporting.value = false
  }
}

async function onFile(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  inspecting.value = true
  info.value = null
  result.value = null
  try {
    info.value = await api.inspectBundle(file)
    if (info.value.duplicate) {
      ElMessage.warning('这个包你以前导入过')
    }
  } catch (err) {
    ElMessage.error(err.message)
  } finally {
    inspecting.value = false
  }
}

async function doImport() {
  if (info.value.duplicate) {
    try {
      await ElMessageBox.confirm(
        '你已经导入过这个学习包。再导入会新建一套题库副本，确定吗？',
        '重复导入',
        { confirmButtonText: '再导入一份', cancelButtonText: '取消', type: 'warning' }
      )
    } catch {
      return
    }
  }
  importing.value = true
  try {
    result.value = await api.importBundle(info.value.importId, true)
    ElMessage.success(`导入成功：${result.value.questions} 道题`)
    info.value = null
    await loadBanks()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    importing.value = false
  }
}

function reset() {
  info.value = null
  result.value = null
}

async function loadBanks() {
  const d = await api.banks()
  banks.value = d.mine || []
  if (banks.value.length && !banks.value.some((b) => b.id === selectedBank.value)) {
    selectedBank.value = banks.value[0].id
  }
}

onMounted(async () => {
  loading.value = true
  try {
    await loadBanks()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.bank-list { display: flex; flex-direction: column; gap: 10px; margin-top: 14px; }
.bank-item {
  width: 100%;
  height: auto;
  margin-right: 0;
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid var(--border);
  transition: border-color 0.15s, background 0.15s;
}
.bank-item:hover { border-color: #b9d2c2; }
.bank-item.is-checked { background: #f2f8f1; border-color: #7fa891; }
.bank-item :deep(.el-radio__label) {
  display: flex; justify-content: space-between; width: 100%; gap: 20px;
}
.b-main { display: flex; align-items: center; gap: 10px; }
.b-name { font-weight: 500; }
.tip {
  margin-top: 16px; padding: 12px 14px; border-radius: 8px;
  background: #f5f7f4; font-size: 13px; color: #3d4f45; line-height: 1.8;
}
.upload-row { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.inspect-card { margin-top: 18px; padding: 16px; border: 1px solid #e2e9e1; border-radius: 10px; background: #fbfdfa; }
.i-row { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; flex-wrap: wrap; }
.i-label { width: 48px; color: #8c9a8e; font-size: 13px; }
.chip { font-size: 12px; padding: 2px 8px; border-radius: 10px; background: #eaf3ed; color: #246b54; }
.i-actions { display: flex; align-items: center; gap: 12px; margin-top: 14px; }
.result-card { margin-top: 18px; padding: 16px; border-radius: 10px; background: #e9f4ec; }
.r-title { font-weight: 500; color: #2f7d5d; margin-bottom: 4px; }
</style>
