<template>
  <div v-loading="loading">
    <div v-if="data">
      <h2 class="page-title">本次成绩</h2>
      <p class="page-sub">
        {{ data.bankName }} · {{ data.actualCount }} 题 · 交卷于 {{ fmtTime(data.submittedAt) }}
      </p>

      <div v-if="data.status === 'ONGOING'" class="review-banner ongoing-banner">
        本场还没交卷，成绩和掌握度要交卷后才完整。
        <el-button size="small" text type="primary" @click="$router.push('/session/' + data.id)">继续作答</el-button>
      </div>

      <div v-if="data.scopeType === 'REVIEW'" class="review-banner">
        本次是错题复做：答对的题已推进复习节奏，答错的回到第 1 阶段，明天再练。
        <el-button size="small" text type="primary" @click="$router.push('/wrong')">回错题本</el-button>
      </div>

      <div class="card summary">
        <div class="big">
          <div class="score">{{ data.scoreGot }}<span class="slash">/{{ data.scoreTotal }}</span></div>
          <div class="muted">得分</div>
          <div v-if="data.pendingEssay" class="pending-hint">
            另有 {{ data.pendingEssay }} 道简答待评分，未计入
          </div>
        </div>
        <div class="metrics">
          <div><div class="m-val">{{ data.correctCount }} / {{ data.rows.length }}</div><div class="muted">答对</div></div>
          <div><div class="m-val">{{ data.avgSec }}s</div><div class="muted">平均每题</div></div>
          <div><div class="m-val">{{ fmtDuration(data.durationSec) }}</div><div class="muted">总用时</div></div>
          <div><div class="m-val">{{ data.groupCount }}</div><div class="muted">题组</div></div>
        </div>
        <div class="actions">
          <el-button @click="$router.push('/dashboard')">回工作台</el-button>
          <el-button type="primary" @click="$router.push('/practice')">再练一次</el-button>
        </div>
      </div>

      <div class="card" style="margin-top: 16px">
        <div class="section-title">逐题回顾</div>
        <div v-for="r in data.rows" :key="r.questionId" class="row">
          <div class="row-head">
            <span class="no" :class="r.pending ? 'pending' : r.isCorrect ? 'ok' : 'bad'">{{ r.sortNo }}</span>
            <el-tag size="small" effect="plain">{{ typeName(r.type) }}</el-tag>
            <span class="muted">{{ '★'.repeat(r.difficulty) }}</span>
            <span class="muted">用时 {{ r.timeSpentSec }}s</span>
            <el-tag v-if="r.slow && !r.isCorrect" size="small" type="warning" effect="plain">慢且错</el-tag>
            <el-button class="report-link" size="small" text type="info" @click="openReport(r)">
              这题有问题
            </el-button>
            <span class="pts" :class="r.pending ? '' : r.isCorrect ? 'ok' : 'bad'">
              {{ r.myScore }} / {{ r.maxScore }}
            </span>
          </div>

          <div v-if="r.material" class="material">{{ r.material }}</div>
          <div class="stem">{{ r.stem }}</div>

          <div v-if="r.options?.length" class="opts">
            <div v-for="o in r.options" :key="o.key" class="opt" :class="optClass(r, o.key)">
              <span class="opt-key">{{ o.key }}</span> {{ o.content }}
            </div>
          </div>

          <!-- 客观题：你的答案 / 正确答案 -->
          <div v-if="r.type !== 'ESSAY'" class="answer-line">
            <span class="label">你的答案：</span>
            <span class="mono">{{ myAnswerText(r) }}</span>
            <span class="label" style="margin-left: 20px">正确答案：</span>
            <span class="mono ok">{{ r.correctKeys?.length ? r.correctKeys.join('、') : (r.blanks || []).join(' / ') }}</span>
          </div>

          <!-- 简答题 -->
          <template v-else>
            <div class="essay-block">
              <div class="block-label">你的作答</div>
              <div class="essay-text" :class="{ empty: !essayText(r) }">{{ essayText(r) || '未作答' }}</div>

              <div class="block-label">参考答案</div>
              <div class="ref-text">{{ r.referenceAnswer || '（本题暂无参考答案）' }}</div>

              <template v-if="r.scorePoints?.length">
                <div class="block-label">采分点</div>
                <div v-for="(p, i) in r.scorePoints" :key="i" class="point">
                  <span class="p-score">{{ p.score }} 分</span>
                  <span>{{ p.text }}</span>
                </div>
              </template>
            </div>

            <div class="eval-box">
              <div class="eval-head">
                <span class="block-label" style="margin: 0">评分</span>
                <el-tag v-if="r.pending" size="small" type="warning" effect="plain">待评分</el-tag>
                <el-tag v-else-if="r.scoreSource === 'AI'" size="small" type="success" effect="plain">AI 参考分</el-tag>
                <el-tag v-else-if="r.scoreSource === 'SELF'" size="small" effect="plain">自评</el-tag>
                <el-tag v-else-if="r.scoreSource === 'ADMIN'" size="small" type="success" effect="dark">管理员复核</el-tag>
                <span class="muted small">满分 {{ r.maxScore }} 分</span>
              </div>

              <div class="eval-actions">
                <template v-if="r.scoreSource !== 'ADMIN'">
                  <template v-if="isAi">
                    <el-button
                      size="small"
                      type="primary"
                      :loading="grading === r.questionId"
                      @click="runAi(r)"
                    >
                      {{ r.grade ? '重新让 AI 评分' : '让 AI 评分' }}
                    </el-button>
                    <span class="muted small">AI 评分仅作辅助参考，可自行调整</span>
                  </template>
                  <template v-else>
                    <span class="muted small">对照采分点自评：</span>
                  </template>

                  <div class="self-row">
                    <span class="muted small">我的打分</span>
                    <el-input-number
                      v-model="selfScore[r.questionId]"
                      :min="0"
                      :max="Number(r.maxScore)"
                      :step="0.5"
                      :precision="1"
                      size="small"
                      controls-position="right"
                      style="width: 120px"
                    />
                    <el-button size="small" :loading="saving === r.questionId" @click="saveSelf(r)">保存自评</el-button>
                  </div>
                </template>
                <span v-else class="muted small">
                  已由管理员复核，分数以复核结果为准；如仍有异议可在下方再次申诉。
                </span>
              </div>

              <div v-if="r.scoreSource" class="appeal-line">
                <template v-if="appeals[r.questionId]">
                  <el-tag size="small" :type="appealStatusType(appeals[r.questionId].status)" effect="plain">
                    {{ appealStatusName(appeals[r.questionId].status) }}
                  </el-tag>
                  <span v-if="appeals[r.questionId].status === 'ADJUSTED'" class="muted small">
                    复核后 {{ appeals[r.questionId].scoreAfter }} 分
                  </span>
                  <span v-else-if="appeals[r.questionId].status === 'OPEN'" class="muted small">
                    已提交，等待管理员复核
                  </span>
                  <div v-if="appeals[r.questionId].adminNote" class="appeal-note">
                    复核说明：{{ appeals[r.questionId].adminNote }}
                  </div>
                  <el-button
                    v-if="appeals[r.questionId].status !== 'OPEN'"
                    size="small"
                    text
                    type="warning"
                    @click="openAppeal(r)"
                  >
                    再次申诉
                  </el-button>
                </template>
                <el-button v-else size="small" text type="warning" @click="openAppeal(r)">评分有误？</el-button>
              </div>

              <div v-if="r.grade" class="grade-card">                <div class="g-head">
                  <el-tag v-if="r.scoreSource !== 'AI'" size="small" type="info" effect="plain">上次 AI 评分</el-tag>
                  <span class="g-score">{{ r.grade.score }}</span>
                  <span class="muted">分 · 区间 {{ r.grade.scoreMin }} ~ {{ r.grade.scoreMax }}</span>
                  <el-tag size="small" effect="plain">{{ r.grade.level }}</el-tag>
                  <el-tag size="small" :type="confType(r.grade.confidence)" effect="plain">
                    置信 {{ confName(r.grade.confidence) }}
                  </el-tag>
                </div>
                <div v-if="r.grade.hitPoints?.length" class="g-line ok">
                  <b>命中：</b>{{ r.grade.hitPoints.join('；') }}
                </div>
                <div v-if="r.grade.missPoints?.length" class="g-line bad">
                  <b>遗漏：</b>{{ r.grade.missPoints.join('；') }}
                </div>
                <div v-if="r.grade.comment" class="g-comment">{{ r.grade.comment }}</div>
                <ul v-if="r.grade.suggestions?.length" class="g-sug">
                  <li v-for="(s, i) in r.grade.suggestions" :key="i">{{ s }}</li>
                </ul>
                <div class="g-note">AI 评分不代表最终成绩，也不构成专业阅卷意见。</div>
              </div>
            </div>
          </template>

          <div v-if="r.analysis" class="analysis">解析：{{ r.analysis }}</div>
        </div>
      </div>
    </div>

    <ReportDialog
      v-model="reportVisible"
      :question-id="reportTarget?.questionId"
      :session-id="route.params.id"
      :stem="reportTarget?.stem"
    />

    <el-dialog v-model="appealVisible" title="对评分有异议？" width="540px" :close-on-click-modal="false">
      <div v-if="appealTarget" class="ap-box">
        <div class="ap-meta">
          当前得分 <b>{{ appealTarget.myScore }}</b> / {{ appealTarget.maxScore }} 分
          <span class="muted">（{{ scoreSourceName(appealTarget.scoreSource) }}）</span>
        </div>
        <div class="ap-stem">{{ shorten(appealTarget.stem, 80) }}</div>
      </div>

      <el-input
        v-model="appealReason"
        type="textarea"
        :rows="4"
        maxlength="500"
        show-word-limit
        placeholder="例如：采分点 2「进程同步」我写到了，但被判为遗漏，麻烦复核"
        style="margin-top: 12px"
      />
      <div class="muted small" style="margin-top: 8px; line-height: 1.7">
        提交后由管理员复核，结果会显示在「我的反馈 → 评分申诉」。同一道题重复提交会合并为补充说明。
      </div>

      <template #footer>
        <el-button @click="appealVisible = false">取消</el-button>
        <el-button type="primary" :loading="appealing" @click="submitAppeal">提交申诉</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../api'
import { typeName, appealStatusName, appealStatusType, scoreSourceName } from '../constants'
import { useUserStore } from '../store'
import ReportDialog from '../components/ReportDialog.vue'

const route = useRoute()
const store = useUserStore()
const loading = ref(false)
const data = ref(null)
const selfScore = reactive({})
const saving = ref(null)
const grading = ref(null)
const reportVisible = ref(false)
const reportTarget = ref(null)

const appeals = reactive({})
const appealVisible = ref(false)
const appealTarget = ref(null)
const appealReason = ref('')
const appealing = ref(false)

function openAppeal(r) {
  appealTarget.value = r
  appealReason.value = ''
  appealVisible.value = true
}

async function submitAppeal() {
  const text = appealReason.value.trim()
  if (text.length < 5) {
    ElMessage.warning('请简单说明你认为哪里判错了（至少 5 个字）')
    return
  }
  appealing.value = true
  try {
    const res = await api.appealGrade({
      sessionId: route.params.id,
      questionId: appealTarget.value.questionId,
      reason: text
    })
    appeals[appealTarget.value.questionId] = {
      id: res.id,
      sessionId: route.params.id,
      questionId: appealTarget.value.questionId,
      status: 'OPEN',
      scoreBefore: appealTarget.value.myScore,
      scoreAfter: null,
      adminNote: ''
    }
    ElMessage.success(res.duplicate ? '已补充说明，管理员会一起看' : '已提交，等待管理员复核')
    appealVisible.value = false
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    appealing.value = false
  }
}

function shorten(s, n) {
  if (!s) return ''
  return s.length > n ? s.slice(0, n) + '…' : s
}

function openReport(r) {
  reportTarget.value = r
  reportVisible.value = true
}

const isAi = computed(() => store.aiReady)

function fmtDuration(sec) {
  if (!sec) return '0 分'
  const m = Math.floor(sec / 60)
  const s = sec % 60
  return m ? `${m} 分 ${s} 秒` : `${s} 秒`
}

function fmtTime(v) {
  if (!v) return '刚刚'
  return String(v).replace('T', ' ').slice(0, 16)
}

function parsedKeys(r) {
  if (!r.myAnswer) return []
  try {
    return JSON.parse(r.myAnswer).keys || []
  } catch {
    return []
  }
}

function essayText(r) {
  if (!r.myAnswer) return ''
  try {
    return JSON.parse(r.myAnswer).text || ''
  } catch {
    return ''
  }
}

function myAnswerText(r) {
  if (!r.myAnswer) return '未作答'
  try {
    const o = JSON.parse(r.myAnswer)
    if (o.keys?.length) return o.keys.join('、')
    if (o.texts?.length) return o.texts.join(' / ')
    return '未作答'
  } catch {
    return '未作答'
  }
}

function optClass(r, key) {
  const mine = parsedKeys(r).includes(key)
  const right = r.correctKeys?.includes(key)
  if (right && mine) return 'both'
  if (right) return 'right'
  if (mine) return 'wrong'
  return ''
}

const confName = (c) => ({ high: '高', medium: '中', low: '低' }[c] || '低')
const confType = (c) => ({ high: 'success', medium: 'warning', low: 'info' }[c] || 'info')

async function load() {
  loading.value = true
  try {
    const d = await api.result(route.params.id)
    data.value = d
    // 注意：必须操作 data.value.rows（响应式代理），直接改原始对象不会触发重渲染
    const rows = data.value.rows
    for (const k of Object.keys(appeals)) delete appeals[k]
    for (const r of rows) {
      if (r.type !== 'ESSAY') continue
      selfScore[r.questionId] = r.scoreSource ? Number(r.myScore) : undefined
      try {
        const g = await api.aiGradeLatest(route.params.id, r.questionId)
        if (g) r.grade = g
      } catch (e) {
        /* 没有历史评分就静默 */
      }
    }
    try {
      const list = await api.myAppeals()
      for (const a of list) {
        // 只取本场；同一题取最新一条（接口按 id 倒序）
        if (String(a.sessionId) === String(route.params.id) && !appeals[a.questionId]) {
          appeals[a.questionId] = a
        }
      }
    } catch (e) {
      /* 申诉信息加载失败不影响成绩单 */
    }
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function saveSelf(r) {
  const val = selfScore[r.questionId]
  if (val === undefined || val === null) {
    ElMessage.warning('先填一个分数')
    return
  }
  saving.value = r.questionId
  try {
    await api.selfEval(route.params.id, { questionId: r.questionId, score: val })
    ElMessage.success('已保存自评')
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = null
  }
}

async function runAi(r) {
  grading.value = r.questionId
  try {
    const g = await api.aiGrade(route.params.id, r.questionId)
    r.grade = g
    ElMessage.success('AI 评分完成')
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    grading.value = null
  }
}

onMounted(load)
</script>

<style scoped>
.summary { display: flex; align-items: center; gap: 40px; }
.review-banner {
  display: flex;
  align-items: center;
  gap: 10px;
  background: #eaf3ed;
  border-radius: 8px;
  padding: 10px 14px;
  font-size: 13px;
  color: #246b54;
  margin-bottom: 12px;
}
.ongoing-banner { background: #fbf3e7; color: #b07b3a; }
.big { text-align: center; min-width: 170px; }
.score { font-size: 44px; font-weight: 500; color: #246b54; }
.slash { font-size: 18px; color: #8c9a8e; margin-left: 4px; }
.pending-hint { font-size: 12px; color: #b07b3a; margin-top: 6px; }
.metrics { display: flex; gap: 44px; flex: 1; }
.m-val { font-size: 20px; font-weight: 500; }
.actions { display: flex; gap: 10px; }
.section-title { font-size: 15px; font-weight: 500; margin-bottom: 8px; }
.row { padding: 18px 0; border-bottom: 1px dashed #e2e9e1; }
.row:last-child { border-bottom: none; }
.row-head { display: flex; align-items: center; gap: 10px; margin-bottom: 10px; }
.no {
  width: 26px; height: 26px; border-radius: 50%;
  display: flex; align-items: center; justify-content: center;
  font-size: 12px; color: #fff;
}
.no.ok { background: #2f7d5d; }
.no.bad { background: #bf6a52; }
.no.pending { background: #a4b0a3; }
.pts { margin-left: 8px; font-weight: 500; }
.report-link { margin-left: auto; color: #8c9a8e; }
.pts.ok { color: #2f7d5d; }
.pts.bad { color: #bf6a52; }
.opts { margin: 12px 0; display: flex; flex-direction: column; gap: 9px; }
.opt {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--border);
  background: #fff;
  font-size: 14px;
  line-height: 1.7;
  color: var(--text);
}
.opt-key {
  flex: 0 0 24px;
  width: 24px;
  height: 24px;
  display: grid;
  place-items: center;
  border: 1px solid #dfe7da;
  border-radius: 7px;
  background: #fff;
  color: #8a9a8c;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12px;
  margin: 0;
}
.opt.right { border-color: #7fa891; background: #f2f8f1; }
.opt.right .opt-key { background: var(--brand); border-color: var(--brand); color: #fff; }
.opt.wrong { border-color: #d8aaa0; background: #fdf3ef; }
.opt.wrong .opt-key { background: #bf6a52; border-color: #bf6a52; color: #fff; }
.opt.both { border-color: #7fa891; background: #f2f8f1; font-weight: 500; }
.opt.both .opt-key { background: var(--brand); border-color: var(--brand); color: #fff; }
.opt.right::after, .opt.both::after {
  content: '✓';
  margin-left: auto;
  color: var(--brand);
  font-weight: 600;
}
.opt.wrong::after { content: '✕'; margin-left: auto; color: #bf6a52; font-weight: 600; }
.answer-line { font-size: 13px; margin: 10px 0; }
.label { color: #8c9a8e; }
.ok { color: #2f7d5d; }
.bad { color: #bf6a52; }
.analysis { background: #f5f7f4; padding: 12px 14px; border-radius: 8px; font-size: 13px; color: #3d4f45; line-height: 1.7; margin-top: 10px; }

/* 简答题 */
.essay-block { margin: 12px 0; }
.block-label { font-size: 12px; color: #8c9a8e; margin: 12px 0 6px; font-weight: 500; }
.essay-text {
  white-space: pre-wrap; font-size: 13px; line-height: 1.8;
  background: #f5f7f4; border-left: 3px solid #246b54;
  padding: 12px 14px; border-radius: 6px; color: #25382f;
}
.essay-text.empty { color: #a4b0a3; font-style: italic; }
.ref-text { font-size: 13px; line-height: 1.8; color: #3d4f45; }
.point { display: flex; gap: 8px; font-size: 13px; line-height: 1.9; }
.p-score { color: #246b54; font-family: ui-monospace, Consolas, monospace; flex: 0 0 44px; }

.eval-box { border: 1px solid #e2e9e1; border-radius: 10px; padding: 14px 16px; margin-top: 12px; background: #fbfdfa; }
.appeal-line { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-top: 10px; font-size: 12px; }
.appeal-note { flex: 1 0 100%; color: #6b7a6d; background: #f5f7f4; border-radius: 6px; padding: 6px 10px; line-height: 1.7; }
.ap-box { background: #f5f7f4; border-radius: 10px; padding: 12px 14px; }
.ap-meta { font-size: 13px; color: #25382f; margin-bottom: 6px; }
.ap-stem { font-size: 13px; color: #3d4f45; line-height: 1.7; }
.eval-head { display: flex; align-items: center; gap: 10px; margin-bottom: 10px; }
.eval-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.self-row { display: flex; align-items: center; gap: 8px; margin-left: auto; }

.grade-card { margin-top: 12px; padding-top: 12px; border-top: 1px dashed #e2e9e1; }
.g-head { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
.g-score { font-size: 24px; font-weight: 500; color: #246b54; }
.g-line { font-size: 13px; line-height: 1.8; }
.g-comment { font-size: 13px; line-height: 1.8; color: #25382f; margin-top: 8px; }
.g-sug { margin: 8px 0 0; padding-left: 20px; font-size: 13px; line-height: 1.9; color: #3d4f45; }
.g-note { font-size: 12px; color: #a4b0a3; margin-top: 8px; }
</style>
