<template>
  <div>
    <h2 class="page-title">工作台</h2>
    <p class="page-sub">{{ greeting }}，{{ store.user?.nickname }}。今天想刷点什么？</p>

    <div v-if="dueCount" class="card due-banner" @click="$router.push('/wrong')">
      <div class="due-text">
        <b>今天有 {{ dueCount }} 道错题到期</b>
        <span class="muted">按 1 / 3 / 7 / 15 天的节奏复习，答对 4 次就掌握了</span>
      </div>
      <span class="due-go">去复做 →</span>
    </div>

    <el-row :gutter="16" class="cards">
      <el-col :span="6" v-for="c in cards" :key="c.label">
        <div class="card stat">
          <div class="label">{{ c.label }}</div>
          <div class="value">{{ c.value }}<span class="unit">{{ c.unit }}</span></div>
        </div>
      </el-col>
    </el-row>

    <el-row :gutter="16" style="margin-top: 16px">
      <el-col :span="14">
        <div class="card">
          <div class="section-title with-link">
            最近练习
            <el-button text type="primary" size="small" @click="$router.push('/history')">查看全部 →</el-button>
          </div>
          <el-empty v-if="!stats?.recent?.length" description="还没有练习记录，先去做一套题" :image-size="80">
            <el-button type="primary" @click="$router.push('/banks')">去选题库</el-button>
          </el-empty>
          <div v-for="s in stats?.recent" :key="s.id" class="recent" @click="openSession(s)">
            <span class="mono">#{{ s.id }}</span>
            <span class="r-bank">{{ s.bankName }}</span>
            <span>{{ s.actualCount }} 题</span>
            <span class="muted">{{ fmtTime(s.createdAt) }}</span>
            <span v-if="s.status === 'ONGOING'" class="ongoing">进行中</span>
            <span v-else class="score">{{ s.scoreGot }} / {{ s.scoreTotal }} 分</span>
          </div>
        </div>
      </el-col>
      <el-col :span="10">
        <div class="card">
          <div class="section-title">快速开始</div>
          <div class="quick" @click="$router.push('/banks')">
            <div class="q-title">题库管理</div>
            <div class="q-sub">下载模板题库，或查看你已有的题库</div>
          </div>
          <div class="quick" @click="$router.push('/practice')">
            <div class="q-title">开始刷题</div>
            <div class="q-sub">选范围、定题量，马上开练</div>
          </div>
          <div class="quick" @click="$router.push('/wrong')">
            <div class="q-title">错题本</div>
            <div class="q-sub">
              {{ dueCount ? `今天有 ${dueCount} 道到期，去复做` : '复习做错的题，按节奏推进掌握' }}
            </div>
          </div>
        </div>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api'
import { useUserStore } from '../store'

const store = useUserStore()
const router = useRouter()
const stats = ref(null)
const summary = ref({})
const dueCount = computed(() => summary.value.due || 0)

function openSession(s) {
  router.push(s.status === 'ONGOING' ? '/session/' + s.id : '/result/' + s.id)
}

const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 6) return '夜深了'
  if (h < 12) return '早上好'
  if (h < 18) return '下午好'
  return '晚上好'
})

function fmtTime(v) {
  if (!v) return ''
  return String(v).replace('T', ' ').slice(0, 16)
}

const cards = computed(() => [  { label: '练习次数', value: stats.value?.sessionCount ?? '-', unit: ' 次' },
  { label: '累计作答', value: stats.value?.answerCount ?? '-', unit: ' 题' },
  { label: '正确率', value: stats.value?.correctRate ?? '—', unit: ' %' },
  { label: '错题', value: stats.value?.wrongCount ?? '-', unit: ' 道' }
])

onMounted(async () => {
  if (!store.user) await store.fetchMe()
  try {
    const [s, w] = await Promise.all([api.stats(), api.wrongSummary()])
    stats.value = s
    summary.value = w
  } catch (e) {
    console.warn(e.message)
  }
})
</script>

<style scoped>
.cards { margin-bottom: 4px; }
.due-banner {
  display: flex;
  align-items: center;
  margin-bottom: 16px;
  padding: 14px 18px;
  cursor: pointer;
  border: 1px solid #dbe8dc;
  border-left: 3px solid var(--brand);
  background: #f2f8f1;
  font-size: 14px;
}
.due-text { display: flex; flex-direction: column; gap: 3px; }
.due-text b { font-weight: 600; color: var(--text); }
.due-banner .muted { font-size: 12px; }
.due-go { margin-left: auto; color: #246b54; font-size: 13px; }
.stat { padding: 18px 20px; }
.label { color: #6b7a6d; font-size: 13px; }
.value { font-size: 30px; font-weight: 500; margin-top: 6px; color: #246b54; }
.unit { font-size: 13px; color: #8c9a8e; font-weight: 400; }
.section-title { font-size: 15px; font-weight: 500; margin-bottom: 14px; }
.section-title.with-link { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; }
.with-link :deep(.el-button) { padding: 0; font-size: 12px; }
.r-bank {
  max-width: 150px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #25382f;
}
.recent .ongoing { margin-left: auto; color: #b07b3a; font-size: 12px; }
.recent {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 10px 12px;
  border-radius: 8px;
  cursor: pointer;
  font-size: 13px;
}
.recent:hover { background: #f5f7f4; }
.score { margin-left: auto; color: #246b54; }
.quick {
  padding: 14px 16px;
  border: 1px solid #e2e9e1;
  border-radius: 10px;
  margin-bottom: 10px;
  cursor: pointer;
  transition: 0.15s;
}
.quick:hover { border-color: #246b54; background: #f8fbfe; }
.q-title { font-size: 14px; font-weight: 500; }
.q-sub { font-size: 12px; color: #6b7a6d; margin-top: 4px; }
</style>
