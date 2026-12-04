<template>
  <div class="ai-page">
    <div class="head">
      <div>
        <h2 class="page-title">AI 中心</h2>
        <p class="page-sub">模型密钥只用于你自己的请求，服务端加密存储，任何接口都不会返回明文。</p>
      </div>
      <el-tag :type="configured ? 'success' : 'info'" effect="plain">
        {{ configured ? '已配置' : '未配置' }}
      </el-tag>
    </div>

    <div v-if="loading" class="card">加载中…</div>

    <!-- 已配置：状态卡 -->
    <div v-else-if="configured" class="card status-card">
      <div class="row">
        <span class="k">供应商</span>
        <span class="v">{{ providerName(current.provider) }}</span>
      </div>
      <div class="row">
        <span class="k">模型</span>
        <span class="v mono">{{ current.model }}</span>
      </div>
      <div class="row">
        <span class="k">接口地址</span>
        <span class="v mono">{{ current.baseUrl }}</span>
      </div>
      <div class="row">
        <span class="k">密钥</span>
        <span class="v mono">{{ current.keyMask }}</span>
      </div>
      <div class="row">
        <span class="k">最近测试</span>
        <span class="v">
          <template v-if="current.lastTestAt">
            {{ fmt(current.lastTestAt) }}
            <el-tag size="small" :type="current.lastTestOk ? 'success' : 'danger'" effect="plain">
              {{ current.lastTestOk ? '通过' : '失败' }}
            </el-tag>
          </template>
          <span v-else class="muted">还没测过</span>
        </span>
      </div>

      <div class="actions">
        <el-button type="primary" :loading="testing" @click="testSaved">测试连接</el-button>
        <el-button @click="editing = true">更换密钥</el-button>
        <el-button type="danger" plain @click="remove">删除</el-button>
      </div>

      <el-alert
        v-if="testResult"
        :type="testResult.status === 'connected' ? 'success' : 'error'"
        :closable="false"
        show-icon
        style="margin-top: 14px"
      >
        <template #title>
          <span v-if="testResult.status === 'connected'">
            连接正常，延迟 {{ testResult.latencyMs }}ms，模型回复：{{ testResult.reply }}
          </span>
          <span v-else>{{ testResult.message || '连接失败' }}</span>
        </template>
      </el-alert>
    </div>

    <!-- 未配置 / 更换：表单 -->
    <div v-if="!configured || editing" class="card form-card">
      <div class="section-title">{{ editing ? '更换密钥' : '配置你的模型密钥' }}</div>
      <p class="hint">
        目前支持任何 OpenAI 兼容接口。DeepSeek 最省，也最省事。
        密钥加密后存库，只用于你自己的请求，费用由你的账户承担。
      </p>

      <el-form label-width="96px" label-position="left">
        <el-form-item label="供应商">
          <el-select v-model="form.provider" style="width: 220px" @change="onProvider">
            <el-option label="DeepSeek" value="deepseek" />
            <el-option label="通义千问" value="qwen" />
            <el-option label="智谱 GLM" value="zhipu" />
            <el-option label="OpenAI" value="openai" />
            <el-option label="本地 Ollama" value="ollama" />
          </el-select>
        </el-form-item>
        <el-form-item label="接口地址">
          <el-input v-model="form.baseUrl" placeholder="https://api.deepseek.com" />
        </el-form-item>
        <el-form-item label="模型名">
          <el-input v-model="form.model" placeholder="deepseek-chat" />
        </el-form-item>
        <el-form-item label="密钥">
          <el-input v-model="form.apiKey" type="password" show-password placeholder="sk-..." />
        </el-form-item>
      </el-form>

      <div class="actions">
        <el-button :loading="testing" :disabled="!form.apiKey" @click="testRaw">测试连接</el-button>
        <el-button type="primary" :loading="saving" :disabled="!form.apiKey" @click="save">
          保存并启用
        </el-button>
        <el-button v-if="editing" @click="cancelEdit">取消</el-button>
      </div>

      <el-alert
        v-if="testResult"
        :type="testResult.status === 'connected' ? 'success' : 'error'"
        :closable="false"
        show-icon
        style="margin-top: 14px"
      >
        <template #title>
          <span v-if="testResult.status === 'connected'">
            连接正常，延迟 {{ testResult.latencyMs }}ms，模型回复：{{ testResult.reply }}
          </span>
          <span v-else>{{ testResult.message || '连接失败' }}</span>
        </template>
      </el-alert>
    </div>

    <div class="card note">
      <div class="section-title">为什么需要你自己的密钥</div>
      <ul>
        <li>平台不代付模型费用，你用自己的账户，花多少看得到；</li>
        <li>密钥用 AES-GCM 加密后存库，接口只返回 <code>sk-****3456</code> 这样的掩码；</li>
        <li>换供应商只改接口地址和模型名，代码不用动。</li>
      </ul>
    </div>

    <div class="card note disabled-note">
      <div class="section-title">下一步</div>
      <p class="muted">
        不配置 Key 也能完整刷题、看统计、管错题；配置之后多出 AI 评分、学习报告和针对性出题。
        报告正文与图表快照会存库，可在「学习报告」里回看历史，导出走浏览器打印。
      </p>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api'
import { useUserStore } from '../store'

const store = useUserStore()
const loading = ref(true)
const saving = ref(false)
const testing = ref(false)
const editing = ref(false)
const current = ref(null)
const testResult = ref(null)

const DEFAULTS = {
  deepseek: { baseUrl: 'https://api.deepseek.com', model: 'deepseek-chat' },
  qwen: { baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1', model: 'qwen-plus' },
  zhipu: { baseUrl: 'https://open.bigmodel.cn/api/paas/v4', model: 'glm-4' },
  openai: { baseUrl: 'https://api.openai.com/v1', model: 'gpt-4o-mini' },
  ollama: { baseUrl: 'http://127.0.0.1:11434/v1', model: 'qwen2.5:7b' }
}

const NAMES = { deepseek: 'DeepSeek', qwen: '通义千问', zhipu: '智谱 GLM', openai: 'OpenAI', ollama: '本地 Ollama' }

const form = reactive({ provider: 'deepseek', ...DEFAULTS.deepseek, apiKey: '' })
const configured = computed(() => !!current.value?.configured)

const providerName = (p) => NAMES[p] || p

function onProvider(p) {
  const d = DEFAULTS[p]
  if (d) {
    form.baseUrl = d.baseUrl
    form.model = d.model
  }
  testResult.value = null
}

function fmt(t) {
  return String(t).replace('T', ' ').slice(0, 16)
}

async function load() {
  loading.value = true
  try {
    current.value = await api.aiCurrent()
    // 让全站的 AI 入口（评分、报告、出题）立即跟随 Key 状态
    store.aiReady = !!current.value?.configured
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function testRaw() {
  testing.value = true
  testResult.value = null
  try {
    testResult.value = await api.aiTestRaw({
      provider: form.provider, baseUrl: form.baseUrl, model: form.model, apiKey: form.apiKey
    })
    if (testResult.value.status !== 'connected') {
      ElMessage.warning(testResult.value.message || '连接失败')
    }
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    testing.value = false
  }
}

async function save() {
  saving.value = true
  try {
    await api.aiSaveKey({
      provider: form.provider, baseUrl: form.baseUrl, model: form.model, apiKey: form.apiKey
    })
    ElMessage.success('已保存，密钥已加密存储')
    editing.value = false
    form.apiKey = ''
    testResult.value = null
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

async function testSaved() {
  testing.value = true
  testResult.value = null
  try {
    testResult.value = await api.aiTestKey()
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    testing.value = false
  }
}

async function remove() {
  try {
    await ElMessageBox.confirm('删除后 AI 功能将不可用，需要重新填写密钥。', '确认删除', {
      confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning'
    })
  } catch {
    return
  }
  await api.aiDeleteKey()
  ElMessage.success('已删除')
  await load()
}



function cancelEdit() {
  editing.value = false
  form.apiKey = ''
  testResult.value = null
}

onMounted(load)
</script>

<style scoped>
.head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; }
.card { margin-bottom: 14px; }
.section-title { font-size: 15px; font-weight: 500; margin-bottom: 10px; }
.hint { font-size: 13px; color: #6b7a6d; line-height: 1.7; margin: 0 0 16px; }
.row { display: flex; padding: 8px 0; border-bottom: 1px dashed #e9efe6; font-size: 13px; }
.row:last-of-type { border-bottom: none; }
.k { width: 90px; color: #8c9a8e; }
.v { flex: 1; }
.actions { margin-top: 16px; display: flex; gap: 10px; }
.status-card { max-width: 720px; }
.form-card { max-width: 720px; }
.note ul { margin: 0; padding-left: 18px; color: #6b7a6d; font-size: 13px; line-height: 1.9; }
.note code { background: #f1f5ee; padding: 1px 5px; border-radius: 4px; font-size: 12px; }
.disabled-note { border-style: dashed; }
</style>
