<template>
  <div v-loading="loading" class="report-page">
    <div class="head no-print">
      <div>
        <h2 class="page-title">{{ report?.title || '学习报告' }}</h2>
        <p class="page-sub">
          {{ fmt(report?.createdAt) }} 生成 · {{ report?.tokens }} tokens ·
          由 {{ modelName }} 生成，仅供参考
        </p>
      </div>
      <div class="head-right">
        <el-button @click="$router.push('/reports')">报告列表</el-button>
        <el-button @click="$router.push('/status')">回学习状况</el-button>
        <el-button @click="print">打印 / 存为 PDF</el-button>
      </div>
    </div>

    <div v-if="report" class="print-area">
      <div class="print-title">{{ report.title }}</div>

      <div class="card sec summary">
        <div class="sec-tag">现状</div>
        <p class="summary-text">{{ clean(d.summary) }}</p>
      </div>

      <div v-if="d.chartNotes?.length" class="card sec">
        <div class="sec-tag">图上读到的</div>
        <div v-for="(c, i) in d.chartNotes" :key="i" class="note-row">
          <span class="note-tag" :class="c.source">{{ sourceName(c.source) }}</span>
          <span class="note-text">{{ clean(c.text) }}</span>
        </div>
        <div class="muted small" style="margin-top: 6px">
          这三条是从雷达、趋势、题型分布三张图上读出来的结论，数字与学习状况页一致。
        </div>
      </div>

      <el-row :gutter="14">
        <el-col :span="12">
          <div class="card sec">
            <div class="sec-tag good">优点</div>
            <el-empty v-if="!d.strengths?.length" description="暂无明显优势项" :image-size="50" />
            <div v-for="(s, i) in d.strengths" :key="i" class="item">
              <div class="item-name">{{ s.name }}</div>
              <div class="item-text">{{ clean(s.evidence) }}</div>
            </div>
          </div>
        </el-col>
        <el-col :span="12">
          <div class="card sec">
            <div class="sec-tag bad">需要补的</div>
            <el-empty v-if="!d.weaknesses?.length" description="暂无明显短板" :image-size="50" />
            <div v-for="(w, i) in d.weaknesses" :key="i" class="item">
              <div class="item-name">{{ w.name }}</div>
              <div class="item-text">{{ clean(w.evidence) }}</div>
              <div class="item-advice">怎么补：{{ clean(w.advice) }}</div>
            </div>
          </div>
        </el-col>
      </el-row>

      <div class="card sec">
        <div class="sec-tag">下一步</div>
        <div v-for="(s, i) in d.suggestions" :key="i" class="step">
          <span class="num">{{ i + 1 }}</span>
          <span class="step-text">{{ clean(s.action) }}</span>
          <span v-if="s.count" class="muted">{{ s.count }} 题<template v-if="s.minutes"> / {{ s.minutes }} 分钟</template></span>
        </div>
      </div>

      <div v-if="charts" class="card sec">
        <div class="sec-tag">图表依据</div>
        <el-row :gutter="16">
          <el-col :span="10">
            <MasteryRadar
              v-if="charts.radar?.length"
              :items="charts.radar"
              :hidden="0"
              :untested-count="0"
            />
            <div v-else class="muted small">暂无知识点数据</div>
          </el-col>
          <el-col :span="14">
            <TrendChart v-if="charts.trend?.length" :items="charts.trend" />
            <div v-else class="muted small">暂无趋势数据</div>
          </el-col>
        </el-row>
        <div v-if="charts.typeDist?.length" style="margin-top: 8px">
          <div class="muted small" style="margin-bottom: 4px">题型分布（{{ charts.typeRange }}）</div>
          <TypeDistChart :items="charts.typeDist" />
        </div>
      </div>

      <div class="card sec practice-box no-print">
        <div>
          <div class="sec-tag">按这个建议练一轮</div>
          <div class="muted small">
            范围：<b>{{ (d.practice?.kps || []).join('、') || '未指定' }}</b>
            · 题量 {{ d.practice?.count || 10 }}
            · 难度 {{ '★'.repeat(d.practice?.difficulty || 3) }}
          </div>
        </div>
        <el-button type="primary" @click="goPractice">去组卷（可修改）</el-button>
      </div>

      <div class="card sec no-print">
        <div class="sec-tag">针对性出题（AI）</div>
        <div class="muted small" style="margin-bottom: 12px">
          基于上面的薄弱知识点出一组题，生成后进入「AI 生成题库」。
          题目由模型生成，<b>答案未经人工核验</b>，做的时候留意一下。
        </div>
        <div class="gen-form">
          <span class="muted small">题型</span>
          <el-select v-model="gen.type" size="small" style="width: 100px">
            <el-option label="多选" value="MULTI" />
            <el-option label="单选" value="SINGLE" />
            <el-option label="判断" value="JUDGE" />
          </el-select>
          <span class="muted small">数量</span>
          <el-input-number v-model="gen.count" :min="1" :max="10" size="small" style="width: 110px" />
          <el-button type="primary" :loading="generating" @click="generateQuestions">生成这组题</el-button>
          <span class="muted small">
            基于：{{ (d.practice?.kps || []).join('、') || '当前最薄弱的知识点' }}
          </span>
        </div>

        <div v-if="genResult" class="gen-result">
          <div>
            已生成 <b>{{ genResult.created }}</b> 题到「{{ genResult.bankName }}」
            <span class="muted small">（{{ genResult.tokens }} tokens）</span>
          </div>
          <div class="gen-list">
            <div v-for="(q, i) in genResult.questions" :key="q.questionId" class="gen-item">
              <span class="gen-no muted small">{{ i + 1 }}</span>
              <span class="gen-kp">{{ q.kpName }}</span>
              <span class="gen-stem">{{ q.stem }}</span>
            </div>
          </div>
          <div class="gen-actions">
            <el-button size="small" type="primary" plain @click="practiceGenerated">去刷这组题</el-button>
            <el-button size="small" text @click="$router.push('/banks/' + genResult.bankId)">查看题库</el-button>
            <span class="muted small">题库里已有的 AI 题也可能被抽到</span>
          </div>
        </div>
      </div>

      <div class="disclaimer muted small">
        ⚠ 本报告由大模型根据你的作答数据生成，可能存在判断偏差，请结合自身情况参考。
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../api'
import MasteryRadar from '../components/MasteryRadar.vue'
import TrendChart from '../components/TrendChart.vue'
import TypeDistChart from '../components/TypeDistChart.vue'

const route = useRoute()
const router = useRouter()
const loading = ref(false)
const report = ref(null)
const modelName = 'deepseek-chat'

const d = computed(() => report.value?.data || {})
const charts = computed(() => d.value.charts || null)

const gen = reactive({ type: 'MULTI', count: 6 })
const generating = ref(false)
const genResult = ref(null)

async function generateQuestions() {
  generating.value = true
  genResult.value = null
  try {
    genResult.value = await api.aiGenerateQuestions({
      type: gen.type,
      count: gen.count,
      difficulty: d.value.practice?.difficulty || 3,
      kpNames: d.value.practice?.kps || []
    })
    ElMessage.success(`已生成 ${genResult.value.created} 道题`)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    generating.value = false
  }
}

function practiceGenerated() {
  const r = genResult.value
  if (!r) return
  router.push({
    path: '/practice',
    query: { bankId: r.bankId, count: r.created, scope: 'ALL' }
  })
}

const SOURCE_NAME = { radar: '雷达', trend: '趋势', type: '题型' }
function sourceName(s) {
  return SOURCE_NAME[s] || '图'
}

function fmt(t) {
  return t ? String(t).replace('T', ' ').slice(0, 16) : ''
}

function clean(v) {
  if (!v) return ''
  return String(v)
    .replace(/\bp\s*=\s*([\d.]+)/g, '掌握度 $1%')
    .replace(/MASTERED/g, '已掌握')
    .replace(/LEARNING/g, '复习中')
    .replace(/WEAK/g, '薄弱')
    .replace(/UNTESTED/g, '未测')
}

function print() {
  window.print()
}

function goPractice() {
  const p = d.value.practice || {}
  router.push({
    path: '/practice',
    query: {
      count: p.count || 10,
      bankId: p.bankId || '',
      kps: (p.kps || []).join(','),
      scope: 'KP'
    }
  })
}

onMounted(async () => {
  loading.value = true
  try {
    report.value = await api.aiReport(route.params.id)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
@media print {
  .card, .sec { break-inside: avoid; page-break-inside: avoid; }
  .sec { padding: 10px 0; margin-bottom: 8px; box-shadow: none; }
  .gen-form, .gen-actions { display: none !important; }
}
.head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; }
.head-right { display: flex; gap: 10px; }
.card { margin-bottom: 14px; }
.sec { padding: 18px 20px; }
.sec-tag { font-size: 13px; font-weight: 500; color: #246b54; margin-bottom: 10px; }
.sec-tag.good { color: #2f7d5d; }
.note-row { display: flex; gap: 10px; align-items: flex-start; margin-bottom: 10px; }
.note-tag {
  flex: 0 0 auto; font-size: 11px; padding: 2px 8px; border-radius: 10px;
  background: #eaf3ed; color: #246b54; margin-top: 1px;
}
.note-tag.trend { background: #e9f4ec; color: #2f7d5d; }
.note-tag.type { background: #fbf3e7; color: #b07b3a; }
.note-text { font-size: 13px; line-height: 1.8; color: #25382f; }
.gen-form { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.gen-result { margin-top: 14px; padding-top: 12px; border-top: 1px dashed #e2e9e1; }
.gen-list { margin: 8px 0 10px; }
.gen-item { display: flex; gap: 8px; font-size: 13px; line-height: 1.9; align-items: baseline; }
.gen-no { width: 14px; text-align: right; }
.gen-kp {
  flex: 0 0 auto; font-size: 11px; padding: 1px 7px; border-radius: 9px;
  background: #eaf3ed; color: #246b54;
}
.gen-stem { color: #25382f; }
.gen-actions { display: flex; align-items: center; gap: 10px; }
.sec-tag.bad { color: #bf6a52; }
.summary-text { font-size: 15px; line-height: 1.9; margin: 0; }
.item { padding: 8px 0; border-bottom: 1px dashed #e9efe6; }
.item:last-child { border-bottom: none; }
.item-name { font-weight: 500; margin-bottom: 4px; }
.item-text { font-size: 13px; color: #6b7a6d; line-height: 1.7; }
.item-advice { font-size: 13px; color: #246b54; margin-top: 6px; background: #f5f9fd; padding: 8px 10px; border-radius: 6px; line-height: 1.7; }
.step { display: flex; align-items: baseline; gap: 10px; padding: 7px 0; font-size: 14px; }
.num { width: 20px; height: 20px; border-radius: 50%; background: #eaf3ed; color: #246b54; display: flex; align-items: center; justify-content: center; font-size: 11px; flex: none; }
.step-text { flex: 1; }
.practice-box { display: flex; justify-content: space-between; align-items: center; gap: 16px; border-style: dashed; }
.small { font-size: 12px; }
.disclaimer { text-align: center; padding: 8px 0 20px; color: #8c9a8e; }
.print-title { display: none; }
@media print {
  .print-title { display: block; font-size: 16px; font-weight: 500; margin-bottom: 14px; }
  .sec { break-inside: avoid; }
}
</style>
