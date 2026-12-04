<template>
  <div v-loading="loading">
    <div class="head">
      <div>
        <h2 class="page-title">练习记录</h2>
        <p class="page-sub">每一场练习都在这里。未交卷的可以接着答，交过卷的可以回看逐题解析。</p>
      </div>
      <el-button type="primary" @click="$router.push('/practice')">开始刷题</el-button>
    </div>

    <div class="card summary">
      <div class="stat">
        <div class="v">{{ stats.sessionCount ?? '—' }}</div>
        <div class="muted small">练习场次</div>
      </div>
      <div class="stat">
        <div class="v">{{ stats.answerCount ?? '—' }}</div>
        <div class="muted small">累计作答</div>
      </div>
      <div class="stat">
        <div class="v">{{ stats.correctRate ?? '—' }}</div>
        <div class="muted small">正确率（%）</div>
      </div>
      <div class="stat">
        <div class="v">{{ fmtMinutes(stats.studySeconds) }}</div>
        <div class="muted small">累计用时</div>
      </div>
    </div>

    <div class="toolbar">
      <el-radio-group v-model="status" size="small" @change="load(1)">
        <el-radio-button value="ALL">全部 {{ stats.sessionCount ?? total }}</el-radio-button>
        <el-radio-button value="GRADED">已交卷</el-radio-button>
        <el-radio-button value="ONGOING">进行中</el-radio-button>
      </el-radio-group>
    </div>

    <el-empty v-if="!loading && !rows.length" :description="status === 'ALL' ? '还没有练习记录' : '这个分类下暂时没有记录'">
      <el-button type="primary" @click="$router.push('/practice')">去刷一局</el-button>
    </el-empty>

    <div v-for="s in rows" :key="s.id" class="card item" :class="{ ongoing: s.status === 'ONGOING' }">
      <div class="date">
        <div class="d">{{ day(s.createdAt) }}</div>
        <div class="t">{{ time(s.createdAt) }}</div>
      </div>

      <div class="main">
        <div class="r-head">
          <span class="bank">{{ s.bankName }}</span>
          <el-tag size="small" effect="plain">{{ scopeName(s.scopeType) }}</el-tag>
          <el-tag size="small" effect="plain">{{ s.practiceType === 'EXAM' ? '考试' : '练习' }}</el-tag>
          <el-tag v-if="s.status === 'ONGOING'" size="small" type="warning" effect="dark">进行中</el-tag>
          <el-tag v-else size="small" type="success" effect="plain">已交卷</el-tag>
          <el-tag v-if="s.pendingEssay" size="small" type="warning" effect="plain">
            {{ s.pendingEssay }} 题待评分
          </el-tag>
        </div>
        <div class="meta">
          <span>{{ s.actualCount }} 题</span>
          <span v-if="s.groupCount">{{ s.groupCount }} 个题组</span>
          <span v-if="s.status === 'GRADED'">答对 {{ s.correctCount }}</span>
          <span>用时 {{ fmtDuration(s.durationSec) }}</span>
          <span v-if="s.status === 'ONGOING'" class="muted">上次作答 {{ time(s.startedAt) }}</span>
        </div>
      </div>

      <div class="score">
        <template v-if="s.status === 'GRADED'">
          <span class="got">{{ trim(s.scoreGot) }}</span>
          <span class="slash">/ {{ trim(s.scoreTotal) }}</span>
        </template>
        <template v-else>
          <span class="dash">未交卷</span>
        </template>
      </div>

      <div class="ops">
        <el-button
          v-if="s.status === 'ONGOING'"
          size="small"
          type="primary"
          @click="$router.push('/session/' + s.id)"
        >
          继续作答
        </el-button>
        <template v-else>
          <el-button size="small" type="primary" plain @click="$router.push('/result/' + s.id)">看成绩</el-button>
          <el-button size="small" text @click="$router.push('/practice?bankId=' + s.bankId)">再练一次</el-button>
        </template>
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
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api'
import { scopeName } from '../constants'
import { useUserStore } from '../store'

const store = useUserStore()
const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const status = ref('ALL')
const stats = ref({})

function day(v) {
  return v ? String(v).slice(5, 10) : '—'
}

function time(v) {
  return v ? String(v).replace('T', ' ').slice(11, 16) : ''
}

function fmtDuration(sec) {
  if (!sec) return '0 分'
  const m = Math.floor(sec / 60)
  const s = sec % 60
  return m ? `${m} 分` : `${s} 秒`
}

function fmtMinutes(sec) {
  if (!sec) return '0 分'
  return Math.round(sec / 60) + ' 分'
}

function trim(v) {
  if (v === null || v === undefined) return '0'
  return String(Number(v)).replace(/\.0$/, '')
}

async function load(p = 1) {
  loading.value = true
  try {
    const d = await api.history(status.value, p, size)
    rows.value = d.rows
    total.value = d.total
    page.value = d.page
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  await load(1)
  try {
    stats.value = await api.stats()
  } catch (e) {
    /* 汇总失败不影响列表 */
  }
})
</script>

<style scoped>
.head { display: flex; align-items: flex-start; justify-content: space-between; margin-bottom: 4px; }

.summary { display: flex; gap: 44px; padding: 16px 20px; margin-bottom: 14px; }
.stat .v { font-size: 24px; font-weight: 500; color: #246b54; line-height: 1.2; }

.toolbar { display: flex; align-items: center; margin-bottom: 12px; }
.hint { margin-left: auto; }

.item { display: flex; align-items: center; gap: 18px; padding: 15px 18px; margin-bottom: 12px; }
.item.ongoing { border-left: 3px solid #b07b3a; }

.date { flex: 0 0 74px; text-align: center; border-right: 1px solid #e9efe6; padding-right: 12px; }
.date .d {
  font-size: 16px; font-weight: 500; color: #246b54;
  font-family: ui-monospace, Consolas, monospace; white-space: nowrap;
}
.date .t { font-size: 12px; color: #8c9a8e; margin-top: 2px; }

.main { flex: 1; min-width: 0; }
.r-head { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.bank { font-size: 15px; font-weight: 500; }
.meta { display: flex; flex-wrap: wrap; gap: 0 12px; font-size: 12px; color: #6b7a6d; margin-top: 7px; }

.score { flex: 0 0 96px; text-align: right; }
.score .got { font-size: 20px; font-weight: 500; color: #246b54; }
.score .slash { font-size: 12px; color: #8c9a8e; margin-left: 2px; }
.score .dash { font-size: 12px; color: #b07b3a; }

.ops { display: flex; align-items: center; gap: 2px; flex: 0 0 auto; }
</style>
