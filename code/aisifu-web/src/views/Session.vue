<template>
  <div v-if="session" class="session">
    <div class="bar">
      <div class="bar-left">
        <span class="bank">{{ session.bankName }}</span>
        <el-tag size="small" effect="plain">{{ session.practiceType === 'EXAM' ? '考试模式' : '练习模式' }}</el-tag>
        <span class="muted">{{ session.scopeLabel }}</span>
      </div>
      <PracticeTimer
        :question-sec="spent[cur?.questionId] || 0"
        :total-sec="totalSec"
        :limit-sec="session.timeLimitSec || 0"
        :paused="paused"
        :can-pause="session.practiceType !== 'EXAM'"
        @toggle="togglePause"
      />
      <div class="bar-right">
        <el-button size="small" type="primary" @click="submit()">交卷</el-button>
      </div>
    </div>

    <div class="body">
      <div class="card q-card">
        <div class="q-head">
          <span class="q-no">{{ cur.sortNo }} / {{ session.questions.length }}</span>
          <el-tag size="small" effect="plain">{{ typeName(cur.type) }}</el-tag>
          <span class="muted">{{ cur.score }} 分</span>
          <span class="muted">难度 {{ '★'.repeat(cur.difficulty) }}</span>
          <div class="q-actions">
            <el-button
              v-if="session.status === 'ONGOING'"
              size="small"
              text
              :type="cur.marked ? 'warning' : 'info'"
              @click="toggleMark(cur)"
            >
              {{ cur.marked ? '● 已标记回看' : '标记待回看' }}
            </el-button>
            <el-button size="small" text type="info" @click="reportVisible = true">这题有问题</el-button>
          </div>
        </div>

        <div v-if="cur.material && isGroupFirst(idx)" class="material">
          <div class="material-title">{{ cur.groupTitle || '材料' }}</div>
          {{ cur.material }}
        </div>
        <div v-else-if="cur.material" class="material-ref">
          本题属于材料题组「{{ cur.groupTitle || '材料' }}」，材料见本组第 1 题
        </div>

        <div class="stem">{{ cur.stem }}</div>

        <div class="answer">
          <el-radio-group
            v-if="cur.type === 'SINGLE' || cur.type === 'JUDGE'"
            v-model="answers[cur.questionId]"
            class="opt-group"
          >
            <el-radio v-for="o in cur.options" :key="o.key" :value="o.key" class="opt">
              <span class="opt-key">{{ o.key }}</span> {{ o.content }}
            </el-radio>
          </el-radio-group>

          <el-checkbox-group
            v-else-if="cur.type === 'MULTI'"
            v-model="answers[cur.questionId]"
            class="opt-group"
          >
            <el-checkbox v-for="o in cur.options" :key="o.key" :value="o.key" class="opt">
              <span class="opt-key">{{ o.key }}</span> {{ o.content }}
            </el-checkbox>
          </el-checkbox-group>

          <div v-else-if="cur.type === 'ESSAY'" class="essay-group">
            <el-input
              v-model="answers[cur.questionId]"
              type="textarea"
              :rows="7"
              maxlength="2000"
              show-word-limit
              placeholder="在这里作答。写到采分点上比写得多更重要。"
            />
            <div class="muted small essay-tip">
              本题 {{ cur.score }} 分，提交后由你自己对照参考答案打分（配置 AI 后可由 AI 辅助评分）。
            </div>
          </div>

          <div v-else-if="cur.type === 'BLANK'" class="blank-group">
            <el-input
              v-for="(_, i) in blankSlots(cur)"
              :key="i"
              v-model="answers[cur.questionId][i]"
              :placeholder="`第 ${i + 1} 空`"
              style="margin-bottom: 10px"
            />
          </div>
        </div>

        <div class="q-foot">
          <el-button :disabled="idx === 0" @click="go(idx - 1)">上一题</el-button>
          <el-button :disabled="idx === session.questions.length - 1" type="primary" @click="go(idx + 1)">
            下一题
          </el-button>
        </div>
      </div>

      <div class="card nav-card">
        <div class="section-title">答题卡</div>
        <div class="grid">
          <div
            v-for="(q, i) in session.questions"
            :key="q.questionId"
            class="cell"
            :class="{ active: i === idx, done: isAnswered(q), marked: q.marked }"
            @click="go(i)"
          >
            {{ q.sortNo }}
            <i v-if="q.marked" class="mark-dot" />
          </div>
        </div>
        <div class="legend">
          <span><i class="dot done"></i>已答</span>
          <span><i class="dot active"></i>当前</span>
          <span><i class="dot mark"></i>待回看</span>
        </div>
        <div class="progress">
          已答 {{ answeredCount }} / {{ session.questions.length }}
          <template v-if="markedCount"> · 待回看 {{ markedCount }}</template>
        </div>
      </div>
    </div>

    <div v-if="paused" class="pause-mask">
      <div class="pause-box">
        <div class="pause-time">已暂停 {{ fmtClock(pauseSeconds) }}</div>
        <div class="muted" style="margin: 10px 0 20px">暂停期间不计入用时，题目已隐藏</div>
        <el-button type="primary" size="large" @click="togglePause">继续作答</el-button>
      </div>
    </div>

    <ReportDialog
      v-model="reportVisible"
      :question-id="cur?.questionId"
      :session-id="route.params.id"
      :stem="cur?.stem"
    />
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api'
import { typeName, scopeName } from '../constants'
import { useTimer, fmtClock } from '../composables/useTimer'
import PracticeTimer from '../components/PracticeTimer.vue'
import ReportDialog from '../components/ReportDialog.vue'

const route = useRoute()
const router = useRouter()
const session = ref(null)
const idx = ref(0)
const answers = reactive({})
const spent = reactive({})
const submitting = ref(false)
const reportVisible = ref(false)
let autosaveHandle = null
let autoSubmitted = false

const cur = computed(() => session.value?.questions[idx.value])

// 计时器独立成 composable：界面只管展示，规则只在这里改
const timer = useTimer(() => {
  const q = cur.value
  if (q) spent[q.questionId] = (spent[q.questionId] || 0) + 1
})
const { totalSec, pauseSec: pauseSeconds, paused } = timer

const scopeLabel = computed(() => (session.value ? scopeName(session.value.scopeType) : ''))

const answeredCount = computed(() =>
  session.value ? session.value.questions.filter((q) => isAnswered(q)).length : 0
)

const markedCount = computed(() =>
  session.value ? session.value.questions.filter((q) => q.marked).length : 0
)

async function toggleMark(q) {
  if (!session.value || session.value.status !== 'ONGOING') return
  const next = !q.marked
  q.marked = next
  try {
    await api.markQuestion(route.params.id, q.questionId, next)
  } catch (e) {
    q.marked = !next
    ElMessage.error(e.message)
  }
}

function blankSlots(q) {
  return new Array(Math.max(1, q.blankCount || 1)).fill(0)
}

function isAnswered(q) {
  const v = answers[q.questionId]
  if (Array.isArray(v)) return v.some((x) => x !== '' && x !== null && x !== undefined)
  return v !== undefined && v !== null && v !== ''
}

function isGroupFirst(i) {
  const q = session.value.questions[i]
  if (!q.groupId) return false
  const first = session.value.questions.findIndex((x) => x.groupId === q.groupId)
  return first === i
}

function initAnswer(q) {
  const raw = q.myAnswer
  if (q.type === 'ESSAY') {
    if (!raw) return ''
    try {
      return JSON.parse(raw).text || ''
    } catch (e) {
      return ''
    }
  }
  if (q.type === 'BLANK') {
    const arr = new Array(Math.max(1, q.blankCount || 1)).fill('')
    if (raw) {
      try {
        const o = JSON.parse(raw)
        ;(o.texts || []).forEach((t, i) => (arr[i] = t))
      } catch (e) { /* ignore */ }
    }
    return arr
  }
  if (q.type === 'MULTI') {
    if (!raw) return []
    try {
      return JSON.parse(raw).keys || []
    } catch (e) {
      return []
    }
  }
  if (!raw) return ''
  try {
    return (JSON.parse(raw).keys || [])[0] || ''
  } catch (e) {
    return ''
  }
}

function payloadOf(q) {
  const v = answers[q.questionId]
  if (q.type === 'ESSAY') return { text: typeof v === 'string' ? v : '' }
  if (q.type === 'MULTI') return { keys: Array.isArray(v) ? v : [] }
  if (q.type === 'BLANK') return { texts: Array.isArray(v) ? v : [] }
  return { keys: v ? [v] : [] }
}

async function saveCurrent() {
  const q = cur.value
  if (!q) return
  const body = {
    questionId: q.questionId,
    answer: payloadOf(q),
    timeSpentSec: spent[q.questionId] || 0,
    pauseSec: pauseSeconds.value,
    wallSec: totalSec.value
  }
  try {
    const r = await api.saveAnswer(route.params.id, body)
    q.lastResult = r
  } catch (e) {
    console.warn('保存作答失败', e.message)
  }
}

async function go(i) {
  if (i < 0 || i >= session.value.questions.length) return
  await saveCurrent()
  idx.value = i
}

function togglePause() {
  if (session.value.practiceType === 'EXAM') {
    ElMessage.warning('考试模式不支持暂停')
    return
  }
  timer.togglePause()
}

async function submit(force = false) {
  if (submitting.value) return
  if (force !== true) {
    const unanswered = session.value.questions.length - answeredCount.value
    try {
      await ElMessageBox.confirm(
        unanswered > 0 ? `还有 ${unanswered} 题没有作答，确定交卷吗？` : '确定交卷吗？交卷后不能再修改。',
        '交卷确认',
        { confirmButtonText: '交卷', cancelButtonText: '再检查一下' }
      )
    } catch {
      return
    }
  }
  submitting.value = true
  try {
    await saveCurrent()
    await api.submit(route.params.id)
    timer.stop()
    ElMessage.success('已交卷')
    router.push('/result/' + route.params.id)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    submitting.value = false
  }
}

/** 到点自动交卷：不再弹确认框，先保存当前题再提交 */
async function autoSubmit() {
  if (submitting.value) return
  ElMessage.warning('时间到，已自动交卷')
  await submit(true)
}

// 倒计时归零 → 自动交卷；只触发一次
watch(totalSec, (v) => {
  const limit = session.value?.timeLimitSec || 0
  if (!limit || autoSubmitted || submitting.value) return
  if (v >= limit) {
    autoSubmitted = true
    autoSubmit()
  }
})

/** 每 10 秒自动保存当前题，避免刷新/断网丢作答（PRAC-07） */
function startAutosave() {
  autosaveHandle = setInterval(() => {
    if (paused.value || submitting.value) return
    const q = cur.value
    if (q && isAnswered(q)) saveCurrent()
  }, 10000)
}

onBeforeUnmount(() => {
  if (autosaveHandle) clearInterval(autosaveHandle)
})

onMounted(async () => {
  try {
    const data = await api.session(route.params.id)
    session.value = data
    data.questions.forEach((q) => {
      answers[q.questionId] = initAnswer(q)
      spent[q.questionId] = 0
    })
    timer.start()
    startAutosave()
  } catch (e) {
    ElMessage.error(e.message)
  }
})
</script>

<style scoped>
.session { max-width: 1120px; }
.bar {
  position: sticky;
  top: 0;
  z-index: 6;
  display: flex;
  align-items: center;
  gap: 20px;
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: blur(8px);
  border: 1px solid var(--border-soft);
  border-radius: 14px;
  padding: 14px 20px;
  margin-bottom: 18px;
  box-shadow: var(--shadow);
}
.bar-left { display: flex; align-items: center; gap: 10px; }
.bank { font-weight: 600; color: var(--text); }
.bar-right { display: flex; gap: 8px; }
.body { display: flex; gap: 18px; align-items: flex-start; }
.q-card {
  flex: 1;
  min-height: 480px;
  display: flex;
  flex-direction: column;
  padding: 30px 32px;
}
.q-head { display: flex; align-items: center; gap: 10px; margin-bottom: 18px; }
.q-no { font-weight: 600; color: var(--brand); }
.q-actions { margin-left: auto; display: flex; align-items: center; gap: 2px; }
.material-title { font-weight: 600; margin-bottom: 6px; color: var(--text-body); }
.material-ref { font-size: 12px; color: var(--text-faint); margin-bottom: 12px; }
.q-card :deep(.stem) {
  font-size: 18px;
  line-height: 1.95;
  font-weight: 500;
  color: var(--text);
}
.answer { margin-top: 24px; }
.opt-group { display: flex; flex-direction: column; gap: 12px; align-items: stretch; width: 100%; }
.opt {
  position: relative;
  margin: 0;
  min-height: 58px;
  padding: 14px 46px 14px 16px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: #fff;
  width: 100%;
  height: auto;
  transition: border-color 0.15s, background 0.15s, box-shadow 0.15s;
}
.opt:hover { border-color: #b9d2c2; background: #fbfdfa; }
.opt :deep(.el-radio__input),
.opt :deep(.el-checkbox__input) { display: none; }
.opt :deep(.el-radio__label),
.opt :deep(.el-checkbox__label) {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  padding: 0;
  font-size: 15px;
  line-height: 1.7;
  color: var(--text);
  white-space: normal;
}
.opt-key {
  flex: 0 0 28px;
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border: 1px solid #dfe7da;
  border-radius: 8px;
  background: #fff;
  color: #8a9a8c;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 13px;
  font-weight: 500;
  margin: 0;
}
.opt.is-checked {
  border-color: #7fa891;
  background: #f2f8f1;
  box-shadow: 0 0 0 1px rgba(36, 107, 84, 0.12);
}
.opt.is-checked .opt-key {
  background: var(--brand);
  border-color: var(--brand);
  color: #fff;
}
.opt.is-checked::after {
  content: '✓';
  position: absolute;
  right: 16px;
  top: 50%;
  transform: translateY(-50%);
  color: var(--brand);
  font-size: 14px;
  font-weight: 600;
}
.q-foot { margin-top: auto; padding-top: 24px; display: flex; justify-content: space-between; }
.nav-card { width: 248px; position: sticky; top: 88px; }
.nav-card .section-title { font-size: 14px; font-weight: 600; margin-bottom: 14px; }
.grid { display: grid; grid-template-columns: repeat(5, 1fr); gap: 7px; }
.cell {
  position: relative;
  height: 34px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--border);
  border-radius: 8px;
  font-size: 12px;
  cursor: pointer;
  color: var(--muted);
  background: #fff;
  transition: all 0.15s;
}
.cell:hover { border-color: #b9d2c2; }
.mark-dot {
  position: absolute;
  top: 3px;
  right: 4px;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--warn);
}
.cell.done { background: var(--brand-light); border-color: #cfe3d6; color: var(--brand); }
.cell.active {
  border-color: var(--brand);
  color: #fff;
  background: var(--brand);
  font-weight: 600;
}
.legend { display: flex; gap: 14px; font-size: 12px; color: var(--text-faint); margin-top: 14px; }
.dot { display: inline-block; width: 10px; height: 10px; border-radius: 3px; margin-right: 4px; }
.dot.done { background: #cfe3d6; }
.dot.active { background: var(--brand); }
.dot.mark { background: var(--warn); }
.progress { margin-top: 10px; font-size: 12px; color: var(--muted); }
.pause-mask {
  position: fixed;
  inset: 0;
  background: rgba(29, 45, 37, 0.92);
  z-index: 3000;
  display: flex;
  align-items: center;
  justify-content: center;
}
.pause-box { text-align: center; color: #fff; }
.pause-time { font-size: 34px; font-weight: 500; letter-spacing: 2px; }
.pause-box .muted { color: #a4b0a3; }
</style>
