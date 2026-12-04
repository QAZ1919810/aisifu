<template>
  <div v-loading="loading">
    <h2 class="page-title">错题本</h2>
    <p class="page-sub">
      答错自动收入。到期复做答对，节奏依次顺延 1 / 3 / 7 / 15 天，第 4 次答对即判定已掌握。
    </p>

    <div class="card summary">
      <div class="stat">
        <div class="v due">{{ summary.due ?? 0 }}</div>
        <div class="muted small">今日待复习</div>
      </div>
      <div class="stat">
        <div class="v">{{ summary.total ?? 0 }}</div>
        <div class="muted small">错题总数</div>
      </div>
      <div class="stat">
        <div class="v">{{ summary.reviewing ?? 0 }}</div>
        <div class="muted small">复习中</div>
      </div>
      <div class="stat">
        <div class="v">{{ summary.mastered ?? 0 }}</div>
        <div class="muted small">已掌握</div>
      </div>
      <div class="summary-actions">
        <div class="muted small next">
          {{ summary.nextReviewAt ? '下一批复习：' + fmt(summary.nextReviewAt) : '暂无后续复习安排' }}
        </div>
        <el-button type="primary" :disabled="!list.length" @click="openReview">开始复做</el-button>
      </div>
    </div>

    <div class="toolbar">
      <el-radio-group v-model="filter" size="small">
        <el-radio-button value="ALL">全部 {{ list.length }}</el-radio-button>
        <el-radio-button value="DUE">待复习 {{ summary.due || 0 }}</el-radio-button>
        <el-radio-button value="MASTERED">已掌握 {{ summary.mastered || 0 }}</el-radio-button>
      </el-radio-group>
      <span class="muted small hint">
        复做时答对才会推进节奏；平时练习遇到同一题答对，同样算一次成功复习。
      </span>
    </div>

    <el-empty
      v-if="!loading && !list.length"
      description="还没有错题，说明你答得挺好"
    >
      <el-button type="primary" @click="$router.push('/practice')">去刷题</el-button>
    </el-empty>

    <el-empty v-else-if="!loading && !filtered.length" description="这个分类下暂时没有题" :image-size="70" />

    <div v-for="w in filtered" :key="w.id" class="card item" :class="{ mastered: w.mastery === 'MASTERED' }">
      <div class="tag-line">
        <el-tag size="small" effect="plain">{{ typeName(w.type) }}</el-tag>
        <el-tag size="small" type="danger" effect="plain">错 {{ w.wrongCount }} 次</el-tag>
        <el-tag size="small" :type="w.mastery === 'MASTERED' ? 'success' : 'warning'" effect="plain">
          {{ masteryName(w.mastery) }}
        </el-tag>
        <el-tag v-if="w.due" size="small" type="primary" effect="dark">今天到期</el-tag>
        <span class="muted">{{ w.bankName }}</span>
        <span class="muted" style="margin-left: auto">最近答错 {{ fmt(w.lastWrongAt) }}</span>
      </div>

      <div class="stem">{{ w.stem }}</div>

      <div class="line">
        <span class="label">正确答案：</span>
        <span class="ok mono">{{ answerText(w) }}</span>
      </div>

      <div class="review-line">
        <span class="stage">
          复习进度 {{ stageText(w) }}
        </span>
        <span class="bar"><i :style="{ width: stagePercent(w) }"></i></span>
        <span class="muted">{{ reviewText(w) }}</span>
        <span v-if="w.lastReviewAt" class="muted">· 上次复做 {{ fmt(w.lastReviewAt) }}</span>
      </div>

      <div v-if="w.analysis" class="analysis">解析：{{ w.analysis }}</div>

      <div class="actions">
        <el-button size="small" type="primary" plain @click="reviewOne(w)">复做这题</el-button>
        <el-button
          v-if="w.mastery !== 'MASTERED'"
          size="small"
          text
          @click="markMastered(w)"
        >
          标记已掌握
        </el-button>
        <el-button size="small" text type="info" @click="openReport(w)">这题有问题</el-button>
        <el-button size="small" text type="danger" @click="remove(w)">移出错题本</el-button>
      </div>
    </div>

    <!-- 批量复做 -->
    <el-dialog v-model="reviewVisible" title="开始错题复做" width="520px">
      <p class="muted small dialog-tip">
        选题库后开练。默认只练今天到期的题；也可以提前复习未到期的部分。
      </p>

      <el-radio-group v-model="reviewBank" class="bank-list">
        <el-radio v-for="b in summary.banks || []" :key="b.bankId" :value="b.bankId" class="bank-row">
          <span class="bank-name">{{ b.bankName }}</span>
          <span class="muted small">
            到期 {{ b.dueCount }} 题 · 共 {{ b.totalCount }} 题
          </span>
        </el-radio>
      </el-radio-group>

      <el-checkbox v-model="includeEarly" style="margin-top: 12px">
        包含未到期的错题（提前复习）
      </el-checkbox>

      <div class="preview">
        本次将练
        <b class="mono">{{ Math.min(reviewCount, 100) }}</b>
        题{{ reviewCount > 100 ? '（单次上限 100 题，其余下次继续）' : '' }}
      </div>

      <template #footer>
        <el-button @click="reviewVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" :disabled="!reviewBank || !reviewCount" @click="startReview">
          开始复做
        </el-button>
      </template>
    </el-dialog>

    <ReportDialog
      v-model="reportVisible"
      :question-id="reportTarget?.questionId"
      :stem="reportTarget?.stem"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api'
import { typeName, masteryName } from '../constants'
import ReportDialog from '../components/ReportDialog.vue'

const router = useRouter()
const loading = ref(false)
const creating = ref(false)
const list = ref([])
const summary = ref({})
const filter = ref('ALL')

const reviewVisible = ref(false)
const reviewBank = ref(null)
const includeEarly = ref(false)

const reportVisible = ref(false)
const reportTarget = ref(null)

const filtered = computed(() => {
  const rows = [...list.value]
  // 到期的排前面，其余按最近答错时间
  rows.sort((a, b) => (b.due ? 1 : 0) - (a.due ? 1 : 0) || String(b.lastWrongAt).localeCompare(String(a.lastWrongAt)))
  if (filter.value === 'DUE') return rows.filter((w) => w.due)
  if (filter.value === 'MASTERED') return rows.filter((w) => w.mastery === 'MASTERED')
  return rows
})

const reviewCount = computed(() => {
  const b = (summary.value.banks || []).find((x) => x.bankId === reviewBank.value)
  if (!b) return 0
  return includeEarly.value ? b.totalCount : b.dueCount
})

function fmt(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(5, 16)
}

function answerText(w) {
  if (w.type === 'BLANK') return (w.blanks || []).join(' / ') || '见解析'
  if (w.type === 'ESSAY') return '见解析'
  return (w.correctKeys || []).join('、') || '见解析'
}

function stageText(w) {
  if (w.mastery === 'MASTERED') return '已完成'
  const stage = w.reviewStage || 0
  return `${stage} / 4`
}

function stagePercent(w) {
  if (w.mastery === 'MASTERED') return '100%'
  return `${Math.min(100, ((w.reviewStage || 0) / 4) * 100)}%`
}

function reviewText(w) {
  if (w.mastery === 'MASTERED') return '已掌握，不再排期'
  if (w.due) return '已到期，随时可以复做'
  return '下次复习 ' + fmt(w.nextReviewAt)
}

async function load() {
  loading.value = true
  try {
    const [rows, sum] = await Promise.all([api.wrongBook(), api.wrongSummary()])
    list.value = rows
    summary.value = sum
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function openReview() {
  const banks = summary.value.banks || []
  if (!banks.length) {
    ElMessage.warning('还没有可复做的错题')
    return
  }
  const dueBank = banks.find((b) => b.dueCount > 0)
  reviewBank.value = (dueBank || banks[0]).bankId
  includeEarly.value = !dueBank
  reviewVisible.value = true
}

async function startReview() {
  const count = Math.min(reviewCount.value, 100)
  if (!count) {
    ElMessage.warning('这个题库没有可练的题，可以勾选「提前复习」')
    return
  }
  creating.value = true
  try {
    const data = await api.createSession({
      bankId: reviewBank.value,
      scopeType: 'REVIEW',
      reviewScope: includeEarly.value ? 'ALL' : 'DUE',
      targetUnit: 'QUESTION',
      targetCount: count,
      practiceType: 'PRACTICE'
    })
    reviewVisible.value = false
    router.push('/session/' + data.sessionId)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    creating.value = false
  }
}

async function reviewOne(w) {
  try {
    const data = await api.createSession({
      bankId: w.bankId,
      scopeType: 'REVIEW',
      reviewScope: 'ALL',
      questionIds: [w.questionId],
      targetUnit: 'QUESTION',
      targetCount: 1,
      practiceType: 'PRACTICE'
    })
    router.push('/session/' + data.sessionId)
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function markMastered(w) {
  try {
    await ElMessageBox.confirm(
      '标记已掌握后不再安排复习，题目仍留在错题本里可以随时复看。确定吗？',
      '标记已掌握',
      { confirmButtonText: '标记', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await api.markWrongMastered(w.id)
    ElMessage.success('已标记为掌握')
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function remove(w) {
  try {
    await ElMessageBox.confirm(
      '移出后这道题不再进入错题本，之前的错题记录也会一并删除。确定吗？',
      '移出错题本',
      { confirmButtonText: '移出', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await api.removeWrong(w.id)
    ElMessage.success('已移出')
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function openReport(w) {
  reportTarget.value = w
  reportVisible.value = true
}

onMounted(load)
</script>

<style scoped>
.summary { display: flex; align-items: center; gap: 36px; margin-bottom: 14px; }
.stat .v { font-size: 26px; font-weight: 500; color: #25382f; line-height: 1.2; }
.stat .v.due { color: #bf6a52; }
.summary-actions { margin-left: auto; text-align: right; }
.summary-actions .next { margin-bottom: 8px; }

.toolbar { display: flex; align-items: center; margin-bottom: 12px; }
.hint { margin-left: auto; }

.item { margin-bottom: 14px; }
.item.mastered { opacity: 0.82; }
.line { font-size: 13px; margin: 10px 0 6px; }
.label { color: #8c9a8e; }
.ok { color: #2f7d5d; }

.review-line { display: flex; align-items: center; gap: 10px; font-size: 12px; color: #6b7a6d; margin: 8px 0 10px; }
.stage { color: #246b54; }
.bar { width: 90px; height: 6px; background: #e9efe6; border-radius: 4px; overflow: hidden; }
.bar i { display: block; height: 100%; background: #246b54; border-radius: 4px; }

.analysis { background: #f5f7f4; padding: 12px 14px; border-radius: 8px; font-size: 13px; color: #3d4f45; line-height: 1.7; }
.actions { display: flex; gap: 4px; margin-top: 10px; }

.dialog-tip { margin: 0 0 12px; }
.bank-list { display: flex; flex-direction: column; gap: 6px; width: 100%; }
.bank-row {
  height: auto;
  width: 100%;
  margin-right: 0;
  padding: 9px 12px;
  border: 1px solid #e2e9e1;
  border-radius: 8px;
}
.bank-row:hover { background: #f5f7f4; }
.bank-name { margin-right: 8px; }
.preview { margin-top: 14px; font-size: 13px; color: #25382f; }
.mono { font-family: ui-monospace, Consolas, monospace; }
</style>
