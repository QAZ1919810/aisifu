<template>
  <div v-loading="loading">
    <div class="head">
      <div>
        <h2 class="page-title">学习报告</h2>
        <p class="page-sub">AI 生成的学情分析，按时间倒序。报告是生成时的快照，回看不会随数据变化。</p>
      </div>
      <div class="head-right">
        <el-button @click="$router.push('/status')">回学习状况</el-button>
        <el-button type="primary" :loading="generating" @click="generate">生成新报告</el-button>
      </div>
    </div>

    <div v-if="!isAi" class="card tip-card">
      学习报告由 AI 生成。配置 AI Key 之后，可以让 AI 把学习状况读成一份带图表的报告。
      <el-button size="small" text type="primary" @click="$router.push('/ai')">去配置 Key</el-button>
    </div>

    <el-empty v-if="!loading && !rows.length" :description="isAi ? '还没有生成过报告' : '配置 AI Key 后可以生成报告'">
      <el-button type="primary" @click="generate">让 AI 分析一下</el-button>
    </el-empty>

    <div v-for="r in rows" :key="r.id" class="card item">
      <div class="date">
        <div class="d">{{ day(r.createdAt) }}</div>
        <div class="t">{{ time(r.createdAt) }}</div>
      </div>

      <div class="main">
        <div class="r-head">
          <span class="r-title">{{ r.title }}</span>
          <el-tag v-if="r.bankName" size="small" type="info" effect="plain">{{ r.bankName }}</el-tag>
        </div>
        <div class="r-sum">{{ r.summary || '这份报告没有摘要，点开看全文' }}</div>
        <div class="r-tags">
          <el-tag v-if="r.typeRange" size="small" effect="plain">统计口径 {{ r.typeRange }}</el-tag>
          <el-tag size="small" type="danger" effect="plain">薄弱 {{ r.weakCount }} 项</el-tag>
          <el-tag size="small" type="success" effect="plain">建议 {{ r.suggestionCount }} 条</el-tag>
          <el-tag v-if="r.chartCount" size="small" effect="plain">图表 {{ r.chartCount }} 组</el-tag>
          <span class="muted small">{{ r.tokens || 0 }} tokens</span>
        </div>
      </div>

      <div class="ops">
        <el-button size="small" type="primary" plain @click="$router.push('/ai/report/' + r.id)">查看</el-button>
        <el-button size="small" text type="danger" @click="remove(r)">删除</el-button>
      </div>
    </div>

    <el-pagination
      v-if="total > size"
      layout="prev, pager, next"
      :total="total"
      :page-size="size"
      :current-page="page"
      style="margin-top: 14px"
      @current-change="load"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api'
import { useUserStore } from '../store'

const store = useUserStore()
const router = useRouter()
const loading = ref(false)
const generating = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = 10

const isAi = computed(() => store.aiReady)

function day(v) {
  return v ? String(v).slice(5, 10) : '—'
}

function time(v) {
  return v ? String(v).replace('T', ' ').slice(11, 16) : ''
}

async function load(p = 1) {
  loading.value = true
  try {
    const d = await api.aiReports(p, size)
    rows.value = d.rows
    total.value = d.total
    page.value = d.page
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function generate() {
  if (!isAi.value) {
    ElMessage.warning('请先在 AI 中心配置密钥')
    return
  }
  generating.value = true
  try {
    const r = await api.aiGenerateReport()
    ElMessage.success('报告已生成')
    router.push('/ai/report/' + r.id)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    generating.value = false
  }
}

async function remove(r) {
  try {
    await ElMessageBox.confirm(
      '删除后这份报告和其中的图表快照都无法恢复。确定删除吗？',
      '删除报告',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await api.aiDeleteReport(r.id)
    ElMessage.success('已删除')
    // 删完当前页最后一条时回到上一页
    const nextPage = rows.value.length === 1 && page.value > 1 ? page.value - 1 : page.value
    await load(nextPage)
  } catch (e) {
    ElMessage.error(e.message)
  }
}

onMounted(() => load(1))
</script>

<style scoped>
.head { display: flex; align-items: flex-start; justify-content: space-between; margin-bottom: 4px; }
.head-right { display: flex; gap: 10px; }
.tip-card { font-size: 13px; color: #6b7a6d; padding: 14px 18px; margin-bottom: 14px; }

.item { display: flex; align-items: center; gap: 20px; padding: 16px 20px; margin-bottom: 12px; }
.date {
  flex: 0 0 78px;
  text-align: center;
  border-right: 1px solid #e9efe6;
  padding-right: 14px;
}
.date .d {
  font-size: 16px;
  font-weight: 500;
  color: #246b54;
  font-family: ui-monospace, Consolas, monospace;
  white-space: nowrap;
  letter-spacing: 0.5px;
}
.date .t { font-size: 12px; color: #8c9a8e; margin-top: 2px; }

.main { flex: 1; min-width: 0; }
.r-head { display: flex; align-items: center; gap: 8px; }
.r-title { font-size: 15px; font-weight: 500; }
.r-sum {
  font-size: 13px;
  color: #3d4f45;
  line-height: 1.7;
  margin: 6px 0 8px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.r-tags { display: flex; align-items: center; gap: 8px; }
.ops { display: flex; align-items: center; gap: 2px; }
</style>
