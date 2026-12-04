<template>
  <div v-loading="loading" class="status-page">
    <div class="head no-print">
      <div>
        <h2 class="page-title">学习状况</h2>
        <p class="page-sub">同一套计算，三个时间切片。可按题库单独看，掌握度为当前快照、已含时间衰减。</p>
      </div>
      <div class="head-right">
        <el-select v-model="bankId" style="width: 200px" @change="load">
          <el-option :value="0" label="全部题库" />
          <el-option v-for="b in banks" :key="b.id" :value="b.id" :label="b.name" />
        </el-select>
        <el-radio-group v-model="range" @change="load">
          <el-radio-button value="TODAY">今日</el-radio-button>
          <el-radio-button value="WEEK">本周</el-radio-button>
          <el-radio-button value="ALL">全程</el-radio-button>
        </el-radio-group>
        <el-button @click="print">打印 / 存为 PDF</el-button>
      </div>
    </div>

    <div v-if="data" class="print-area">
      <div class="print-title">埃思辅 · 学习状况（{{ rangeName }}{{ data.bankName ? ' · ' + data.bankName : '' }}）</div>

      <el-row :gutter="14" class="stats">
        <el-col :span="6" v-for="c in cards" :key="c.label">
          <div class="card stat">
            <div class="label">{{ c.label }}</div>
            <div class="value" :class="c.tone">{{ c.value }}<span class="unit">{{ c.unit }}</span></div>
          </div>
        </el-col>
      </el-row>

      <div class="card block">
        <div class="section-head">
          <span class="section-title">掌握度分布</span>
          <span class="muted">共 {{ data.mastery.total }} 个知识点</span>
        </div>
        <div class="bar">
          <div
            v-for="seg in masterySegs"
            :key="seg.key"
            class="seg"
            :style="{ width: seg.pct + '%', background: seg.color }"
            :title="seg.label + ' ' + seg.count"
          />
        </div>
        <div class="legend">
          <span v-for="seg in masterySegs" :key="seg.key" class="lg">
            <i :style="{ background: seg.color }" />{{ seg.label }} {{ seg.count }}
          </span>
        </div>
        <div class="tip muted">ⓘ 加权掌握度：越近的作答权重越高（7 天半衰期）；样本少于 2 题显示"未测"</div>
      </div>

      <div class="card block">
        <div class="section-head">
          <span class="section-title">知识点掌握雷达</span>
          <span class="muted">
            {{ data.radarTotal }} 个知识点有数据
            <template v-if="data.radarHidden"> · 显示最薄弱的 {{ data.radar.length }} 个</template>
          </span>
        </div>
        <div v-if="data.radar.length" class="radar-row">
          <div class="radar-chart">
            <MasteryRadar
              :items="data.radar"
              :hidden="data.radarHidden"
              :untested-count="data.untested.length"
            />
          </div>
          <div class="radar-list">
            <div class="rl-head muted small">按轴列出具体数值</div>
            <div v-for="r in data.radar" :key="r.kpId || r.name" class="rl-row">
              <i class="rl-dot" :class="stateClass(r.state)" />
              <span class="rl-name">{{ r.name }}</span>
              <span class="muted small">{{ r.answered }} 题</span>
              <span class="rl-p" :class="toneOf(r.p)">{{ Number(r.p).toFixed(1) }}%</span>
            </div>
          </div>
        </div>
        <el-empty v-else description="还没有可画的知识点，先刷几题" :image-size="60" />
      </div>

      <el-row :gutter="14">
        <el-col :span="14">
          <div class="card block">
            <div class="section-head">
              <span class="section-title">痛点排序</span>
              <span class="muted">越靠上越该先补</span>
            </div>
            <el-empty v-if="!data.painPoints.length" description="还没有可判断的数据，先去刷几题" :image-size="60" />
            <div v-for="(k, i) in data.painPoints" :key="k.kpId" class="kp-row">
              <span class="rank">{{ i + 1 }}</span>
              <span class="kp-name">{{ k.name }}</span>
              <span class="muted">{{ k.answered }} 题</span>
              <span class="pct" :class="toneOf(k.p)">{{ k.p == null ? '未测' : k.p.toFixed(1) + '%' }}</span>
              <span class="trend" :class="k.trend > 0 ? 'up' : k.trend < 0 ? 'down' : ''">
                {{ k.trend > 0 ? '↑' : k.trend < 0 ? '↓' : '→' }}
              </span>
            </div>
          </div>
        </el-col>
        <el-col :span="10">
          <div class="card block">
            <div class="section-head"><span class="section-title">已经稳的</span></div>
            <div v-if="!data.strengths.length" class="muted small">还没有达到"已掌握"的知识点</div>
            <div v-for="k in data.strengths" :key="k.kpId" class="kp-row mini">
              <span class="kp-name">{{ k.name }}</span>
              <span class="pct good">{{ k.p.toFixed(1) }}%</span>
            </div>

            <div class="section-head" style="margin-top: 18px">
              <span class="section-title">还没测过的</span>
            </div>
            <div v-if="!data.untested.length" class="muted small">都测过了</div>
            <div v-for="k in data.untested" :key="k.kpId" class="kp-row mini">
              <span class="kp-name">{{ k.name }}</span>
              <span class="muted small">未测</span>
            </div>
          </div>
        </el-col>
      </el-row>

      <el-row :gutter="14">
        <el-col :span="15">
          <div class="card block">
            <div class="section-head">
              <span class="section-title">正确率趋势</span>
              <span class="muted">近 14 天 · 柱为当日题量</span>
            </div>
            <TrendChart :items="data.trend" />
          </div>
        </el-col>
        <el-col :span="9">
          <div class="card block">
            <div class="section-head">
              <span class="section-title">题型分布</span>
              <span class="muted">{{ rangeName }}</span>
            </div>
            <el-empty v-if="!data.typeDist.length" description="这段时间没有作答" :image-size="50" />
            <TypeDistChart v-else :items="data.typeDist" />
          </div>
        </el-col>
      </el-row>

      <div class="card block ai-box no-print">
        <div class="section-head"><span class="section-title">AI 分析</span></div>
        <div v-if="!isAi" class="muted small">
          还没配置 AI Key。配置后可以让 AI 把上面的数字读成一段结论；不配置也不影响刷题和统计。
        </div>
        <template v-else>
          <div class="ai-actions">
            <el-button type="primary" :loading="generating" @click="generate">让 AI 分析一下</el-button>
            <el-button text type="primary" @click="$router.push('/reports')">历史报告</el-button>
            <span class="muted small">消耗 1 次配额（每天 10 次），失败不扣</span>
          </div>
          <div class="muted small" style="margin-top: 8px">
            模型只看到上面的数字，不会看到你的原始作答。
          </div>
        </template>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useRouter } from 'vue-router'
import { api } from '../api'
import MasteryRadar from '../components/MasteryRadar.vue'
import TrendChart from '../components/TrendChart.vue'
import TypeDistChart from '../components/TypeDistChart.vue'
import { useUserStore } from '../store'

const store = useUserStore()
const router = useRouter()
const loading = ref(false)
const generating = ref(false)
const data = ref(null)
const range = ref('TODAY')
const bankId = ref(0)
const banks = ref([])

const isAi = computed(() => store.aiReady)
const rangeName = computed(() => ({ TODAY: '今日', WEEK: '本周', ALL: '全程' }[range.value]))

const cards = computed(() => {
  const s = data.value?.summary || {}
  return [
    { label: '作答', value: s.questions ?? 0, unit: ' 题', tone: '' },
    { label: '正确率', value: s.accuracy == null ? '—' : s.accuracy, unit: s.accuracy == null ? '' : ' %', tone: toneOf(s.accuracy) },
    { label: '用时', value: fmtMin(s.durationSec), unit: '', tone: '' },
    { label: '覆盖知识点', value: s.kpCovered ?? 0, unit: ' 个', tone: '' }
  ]
})

const masterySegs = computed(() => {
  const m = data.value?.mastery || {}
  const total = m.total || 0
  const defs = [
    { key: 'MASTERED', label: '已掌握', color: '#2f7d5d' },
    { key: 'LEARNING', label: '复习中', color: '#5b8f76' },
    { key: 'WEAK', label: '薄弱', color: '#bf6a52' },
    { key: 'UNTESTED', label: '未测', color: '#D3D1C7' }
  ]
  return defs.map((d) => ({
    ...d,
    count: m[d.key] || 0,
    pct: total ? ((m[d.key] || 0) / total) * 100 : 0
  }))
})



function fmtMin(sec) {
  if (!sec) return '0 分'
  const m = Math.floor(sec / 60)
  return m < 1 ? `${sec} 秒` : `${m} 分`
}

function stateClass(state) {
  return { MASTERED: 'mastered', LEARNING: 'learning', WEAK: 'weak' }[state] || ''
}

function toneOf(v) {
  if (v == null) return 'muted'
  if (v >= 85) return 'good'
  if (v >= 60) return 'mid'
  return 'bad'
}

function print() {
  window.print()
}

async function generate() {
  generating.value = true
  try {
    const r = await api.aiGenerateReport(bankId.value || null)
    ElMessage.success('报告已生成')
    router.push('/ai/report/' + r.id)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    generating.value = false
  }
}

async function load() {
  loading.value = true
  try {
    data.value = await api.learningStatus(range.value, bankId.value || null)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  if (!store.user) await store.fetchMe()
  try {
    const b = await api.banks()
    banks.value = b.mine || []
  } catch (e) {
    /* 题库列表失败不影响主视图 */
  }
  await load()
})
</script>

<style scoped>
.head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; }
.head-right { display: flex; gap: 12px; align-items: center; }
.stats { margin-bottom: 14px; }
.stat { padding: 16px 18px; }
.label { color: #6b7a6d; font-size: 13px; }
.value { font-size: 26px; font-weight: 500; margin-top: 6px; color: #246b54; }
.unit { font-size: 13px; color: #8c9a8e; font-weight: 400; }
.value.good { color: #2f7d5d; }
.value.mid { color: #5b8f76; }
.value.bad { color: #bf6a52; }
.block { margin-bottom: 14px; }
.section-head { display: flex; align-items: baseline; gap: 10px; margin-bottom: 12px; }
.section-title { font-size: 15px; font-weight: 500; }
.radar-row { display: flex; gap: 24px; align-items: flex-start; }
.radar-chart { flex: 0 0 520px; }
.radar-list { flex: 1; padding-top: 12px; }
.rl-head { margin-bottom: 10px; }
.rl-row { display: flex; align-items: center; gap: 10px; padding: 7px 0; border-bottom: 1px dashed #e9efe6; }
.rl-row:last-child { border-bottom: none; }
.rl-dot { width: 8px; height: 8px; border-radius: 50%; flex: 0 0 8px; background: #a4b0a3; }
.rl-dot.mastered { background: #2f7d5d; }
.rl-dot.learning { background: #246b54; }
.rl-dot.weak { background: #bf6a52; }
.rl-name { flex: 1; font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.rl-p { font-size: 13px; font-weight: 500; min-width: 56px; text-align: right; }
@media print { .radar-chart { flex: 0 0 420px; } }
.bar { display: flex; height: 16px; border-radius: 8px; overflow: hidden; background: #f1f5ee; }
.seg { height: 100%; }
.legend { display: flex; gap: 18px; margin-top: 10px; flex-wrap: wrap; }
.lg { font-size: 12px; color: #6b7a6d; display: flex; align-items: center; gap: 6px; }
.lg i { width: 10px; height: 10px; border-radius: 3px; display: inline-block; }
.tip { font-size: 12px; margin-top: 10px; }
.kp-row { display: flex; align-items: center; gap: 12px; padding: 9px 0; border-bottom: 1px dashed #e9efe6; font-size: 13px; }
.kp-row:last-child { border-bottom: none; }
.kp-row.mini { padding: 6px 0; }
.rank { width: 20px; height: 20px; border-radius: 50%; background: #f1f5ee; color: #6b7a6d; display: flex; align-items: center; justify-content: center; font-size: 11px; }
.kp-name { flex: 1; }
.pct { font-family: ui-monospace, Consolas, monospace; }
.pct.good { color: #2f7d5d; }
.pct.mid { color: #5b8f76; }
.pct.bad { color: #bf6a52; }
.trend { width: 16px; text-align: center; color: #a4b0a3; }
.trend.up { color: #2f7d5d; }
.trend.down { color: #bf6a52; }
.day-row { display: flex; align-items: center; gap: 12px; padding: 6px 0; font-size: 12px; }
.day { width: 44px; color: #6b7a6d; }
.day-bar { flex: 1; height: 10px; background: #f1f5ee; border-radius: 5px; overflow: hidden; }
.day-fill { height: 100%; background: #85b7eb; border-radius: 5px; }
.small { font-size: 12px; }
.ai-box { border-style: dashed; }
.ai-actions { display: flex; align-items: center; gap: 12px; }
.warn-line { margin-bottom: 12px; line-height: 1.8; }
.print-title { display: none; }
@media print {
  .print-title {
    display: block;
    font-size: 16px;
    font-weight: 500;
    margin-bottom: 12px;
  }
  .block, .stat { break-inside: avoid; }
}
</style>
