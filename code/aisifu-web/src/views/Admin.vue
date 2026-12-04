<template>
  <div v-loading="loading">
    <h2 class="page-title">管理后台</h2>
    <p class="page-sub">模板题库维护、用户管理、答题记录查询。仅管理员可见。</p>

    <el-tabs v-model="tab" @tab-change="onTab">
      <!-- ============ 概览 ============ -->
      <el-tab-pane label="概览" name="overview">
        <div class="stat-grid">
          <div v-for="c in cards" :key="c.label" class="card stat">
            <div class="s-val">{{ c.value }}</div>
            <div class="muted small">{{ c.label }}</div>
          </div>
        </div>
        <div class="card" style="margin-top: 16px">
          <div class="section-title">最近的练习</div>
          <el-table :data="sessions.rows" size="small" style="margin-top: 8px">
            <el-table-column prop="id" label="#" width="60" />
            <el-table-column label="用户" width="140">
              <template #default="{ row }">{{ row.nickname || row.username }}</template>
            </el-table-column>
            <el-table-column prop="bankName" label="题库" min-width="140" show-overflow-tooltip />
            <el-table-column prop="actualCount" label="题数" width="70" />
            <el-table-column label="得分" width="100">
              <template #default="{ row }">{{ row.scoreGot }} / {{ row.scoreTotal }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag size="small" effect="plain" :type="row.status === 'GRADED' ? 'success' : 'info'">
                  {{ row.status === 'GRADED' ? '已交卷' : '进行中' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="时间" width="170">
              <template #default="{ row }">{{ fmt(row.submittedAt || row.startedAt) }}</template>
            </el-table-column>
            <el-table-column prop="mode" label="模式" width="90" />
          </el-table>
        </div>
      </el-tab-pane>

      <!-- ============ 用户 ============ -->
      <el-tab-pane label="用户" name="users">
        <div class="card">
          <div class="toolbar">
            <el-input
              v-model="keyword"
              placeholder="搜索用户名或昵称"
              clearable
              style="width: 260px"
              @keyup.enter="loadUsers(1)"
              @clear="loadUsers(1)"
            />
            <el-button type="primary" plain @click="loadUsers(1)">搜索</el-button>
            <span class="muted small" style="margin-left: auto">共 {{ users.total }} 个账号</span>
          </div>

          <el-table :data="users.rows" size="small" style="margin-top: 12px">
            <el-table-column prop="id" label="#" width="60" />
            <el-table-column prop="username" label="用户名" width="150" />
            <el-table-column prop="nickname" label="昵称" width="150" />
            <el-table-column label="角色" width="120">
              <template #default="{ row }">
                <el-tag size="small" :type="isAdmin(row.role) ? 'warning' : 'info'" effect="plain">
                  {{ isAdmin(row.role) ? '管理员' : '学员' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <span :class="row.status === 1 ? 'ok' : 'bad'">{{ row.status === 1 ? '正常' : '已禁用' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="mode" label="模式" width="100" />
            <el-table-column label="最近登录" width="170">
              <template #default="{ row }">{{ fmt(row.lastLoginAt) }}</template>
            </el-table-column>
            <el-table-column label="注册时间" width="170">
              <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="110" fixed="right">
              <template #default="{ row }">
                <el-tooltip
                  :disabled="canToggle(row)"
                  content="不能禁用管理员或自己的账号"
                  placement="top"
                >
                  <span>
                    <el-button
                      size="small"
                      text
                      :type="row.status === 1 ? 'danger' : 'primary'"
                      :disabled="!canToggle(row)"
                      @click="toggleUser(row)"
                    >
                      {{ row.status === 1 ? '禁用' : '启用' }}
                    </el-button>
                  </span>
                </el-tooltip>
              </template>
            </el-table-column>
          </el-table>

          <el-pagination
            v-if="users.total > users.size"
            layout="prev, pager, next"
            :total="users.total"
            :page-size="users.size"
            :current-page="users.page"
            style="margin-top: 12px"
            @current-change="loadUsers"
          />
        </div>
      </el-tab-pane>

      <!-- ============ 模板题库 ============ -->
      <el-tab-pane label="模板题库" name="templates">
        <div class="card">
          <div class="toolbar">
            <span class="muted small">用户从「题库市场」下载的就是这里的内容。改动只影响新下载的副本。</span>
            <el-button type="primary" style="margin-left: auto" @click="openTpl(null)">+ 新建模板</el-button>
          </div>

          <el-table :data="templates" size="small" style="margin-top: 12px">
            <el-table-column prop="id" label="#" width="60" />
            <el-table-column prop="name" label="名称" min-width="160" />
            <el-table-column prop="subject" label="学科" width="120" />
            <el-table-column prop="questionCount" label="题数" width="80" />
            <el-table-column prop="groupCount" label="题组" width="80" />
            <el-table-column label="状态" width="110">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 'PUBLISHED' ? 'success' : 'info'" effect="plain">
                  {{ row.status === 'PUBLISHED' ? '已上架' : '已下架' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="220" fixed="right" class-name="op-cell">
              <template #default="{ row }">
                <el-button size="small" text type="primary" @click="$router.push('/banks/' + row.id)">
                  题目维护
                </el-button>
                <el-button size="small" text @click="openTpl(row)">编辑</el-button>
                <el-button size="small" text type="danger" @click="removeTpl(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- ============ 题目报错 ============ -->
      <el-tab-pane label="题目报错" name="reports">
        <div class="card">
          <div class="toolbar">
            <el-radio-group v-model="reportStatus" size="small" @change="loadReports(1)">
              <el-radio-button value="OPEN">待处理</el-radio-button>
              <el-radio-button value="ACCEPTED">已采纳</el-radio-button>
              <el-radio-button value="FIXED">已修正</el-radio-button>
              <el-radio-button value="REJECTED">不采纳</el-radio-button>
              <el-radio-button value="ALL">全部</el-radio-button>
            </el-radio-group>
            <span class="muted small" style="margin-left: auto">共 {{ reports.total }} 条</span>
          </div>

          <el-table :data="reports.rows" size="small" style="margin-top: 12px">
            <el-table-column prop="id" label="#" width="50" />
            <el-table-column prop="bankName" label="题库" width="110" show-overflow-tooltip />
            <el-table-column label="题目" min-width="250">
              <template #default="{ row }">
                <div class="stem-cell">{{ row.questionStem }}</div>
                <el-tag v-if="row.questionOrigin === 'AI'" size="small" type="warning" effect="plain">AI 生成</el-tag>
                <el-tag v-if="row.questionStatus === 'OFFLINE'" size="small" type="info" effect="plain">已下架</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="categoryName" label="问题类型" width="100" />
            <el-table-column prop="detail" label="说明" min-width="150" show-overflow-tooltip />
            <el-table-column prop="reporter" label="提交人" width="80" show-overflow-tooltip />
            <el-table-column label="时间" width="130">
              <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag size="small" :type="reportStatusType(row.status)" effect="plain">
                  {{ reportStatusName(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="76" fixed="right">
              <template #default="{ row }">
                <el-button size="small" text type="primary" @click="openHandle(row)">处理</el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-pagination
            v-if="reports.total > reports.size"
            layout="prev, pager, next"
            :total="reports.total"
            :page-size="reports.size"
            :current-page="reports.page"
            style="margin-top: 12px"
            @current-change="loadReports"
          />
        </div>
      </el-tab-pane>

      <!-- ============ 评分申诉 ============ -->
      <el-tab-pane label="评分申诉" name="appeals">
        <div class="card">
          <div class="toolbar">
            <el-radio-group v-model="appealStatus" size="small" @change="loadAppeals(1)">
              <el-radio-button value="OPEN">待复核</el-radio-button>
              <el-radio-button value="ADJUSTED">已改分</el-radio-button>
              <el-radio-button value="UPHELD">维持原判</el-radio-button>
              <el-radio-button value="REJECTED">已驳回</el-radio-button>
              <el-radio-button value="ALL">全部</el-radio-button>
            </el-radio-group>
            <span class="muted small" style="margin-left: auto">共 {{ appeals.total }} 条</span>
          </div>

          <el-table :data="appeals.rows" size="small" style="margin-top: 12px">
            <el-table-column prop="id" label="#" width="50" />
            <el-table-column prop="bankName" label="题库" width="110" show-overflow-tooltip />
            <el-table-column label="题目" min-width="220">
              <template #default="{ row }">
                <div class="stem-cell">{{ row.questionStem }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="reporter" label="学员" width="80" show-overflow-tooltip />
            <el-table-column label="申诉时分数" width="100">
              <template #default="{ row }">{{ row.scoreBefore }} / {{ row.scoreMax }}</template>
            </el-table-column>
            <el-table-column prop="reason" label="诉求" min-width="160" show-overflow-tooltip />
            <el-table-column label="状态" width="110">
              <template #default="{ row }">
                <el-tag size="small" :type="appealStatusType(row.status)" effect="plain">
                  {{ appealStatusName(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="时间" width="130">
              <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="76" fixed="right">
              <template #default="{ row }">
                <el-button size="small" text type="primary" @click="openAppeal(row)">
                  {{ row.status === 'OPEN' ? '复核' : '查看' }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-pagination
            v-if="appeals.total > appeals.size"
            layout="prev, pager, next"
            :total="appeals.total"
            :page-size="appeals.size"
            :current-page="appeals.page"
            style="margin-top: 12px"
            @current-change="loadAppeals"
          />
        </div>
      </el-tab-pane>

      <!-- ============ 答题记录 ============ -->
      <el-tab-pane label="答题记录" name="sessions">
        <div class="card">
          <div class="toolbar">
            <span class="muted small">共 {{ sessions.total }} 场练习，按时间倒序</span>
          </div>
          <el-table :data="sessions.rows" size="small" style="margin-top: 12px">
            <el-table-column prop="id" label="#" width="60" />
            <el-table-column label="用户" width="140">
              <template #default="{ row }">{{ row.nickname || row.username }}</template>
            </el-table-column>
            <el-table-column prop="bankName" label="题库" min-width="140" show-overflow-tooltip />
            <el-table-column prop="practiceType" label="类型" width="100" />
            <el-table-column prop="actualCount" label="题数" width="70" />
            <el-table-column label="得分" width="100">
              <template #default="{ row }">{{ row.scoreGot }} / {{ row.scoreTotal }}</template>
            </el-table-column>
            <el-table-column prop="correctCount" label="答对" width="70" />
            <el-table-column label="用时" width="90">
              <template #default="{ row }">{{ Math.round((row.durationSec || 0) / 60) }} 分</template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag size="small" effect="plain" :type="row.status === 'GRADED' ? 'success' : 'info'">
                  {{ row.status === 'GRADED' ? '已交卷' : '进行中' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="开始时间" width="170">
              <template #default="{ row }">{{ fmt(row.startedAt) }}</template>
            </el-table-column>
            <el-table-column prop="mode" label="模式" width="90" />
          </el-table>
          <el-pagination
            v-if="sessions.total > sessions.size"
            layout="prev, pager, next"
            :total="sessions.total"
            :page-size="sessions.size"
            :current-page="sessions.page"
            style="margin-top: 12px"
            @current-change="loadSessions"
          />
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 模板库编辑 -->
    <el-dialog v-model="tplVisible" :title="tplForm.id ? '编辑模板题库' : '新建模板题库'" width="520px">
      <el-form label-width="80px" label-position="left">
        <el-form-item label="名称">
          <el-input v-model="tplForm.name" placeholder="例如：计算机网络基础" />
        </el-form-item>
        <el-form-item label="学科">
          <el-input v-model="tplForm.subject" placeholder="例如：计算机" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="tplForm.description" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item v-if="tplForm.id" label="状态">
          <el-radio-group v-model="tplForm.status">
            <el-radio value="PUBLISHED">已上架</el-radio>
            <el-radio value="OFFLINE">已下架</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="tplVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveTpl">保存</el-button>
      </template>
    </el-dialog>

    <!-- 题目报错处理 -->
    <el-dialog v-model="handleVisible" title="处理题目反馈" width="600px">
      <div v-if="handleTarget" class="feed-box">
        <div class="feed-meta">
          <el-tag size="small" effect="plain">{{ handleTarget.categoryName }}</el-tag>
          <span class="muted">{{ handleTarget.bankName }}</span>
          <span class="muted">#{{ handleTarget.questionId }}</span>
        </div>
        <div class="feed-stem">{{ handleTarget.questionStem }}</div>
        <div v-if="handleTarget.detail" class="feed-detail">用户说明：{{ handleTarget.detail }}</div>
      </div>

      <el-form label-width="84px" label-position="left" style="margin-top: 16px">
        <el-form-item label="处理结果">
          <el-radio-group v-model="handleForm.status">
            <el-radio value="ACCEPTED">采纳</el-radio>
            <el-radio value="FIXED">已修正</el-radio>
            <el-radio value="REJECTED">不采纳</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="回复用户">
          <el-input
            v-model="handleForm.note"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="会显示在用户的「我的反馈」里"
          />
        </el-form-item>
        <el-form-item label="题目下架">
          <div>
            <el-checkbox v-model="handleForm.offline" :disabled="handleForm.status === 'REJECTED'">
              同时把这道题下架（不再被抽到）
            </el-checkbox>
            <div class="muted small">AI 生成题建议确认有问题后直接下架，避免继续被抽中。</div>
          </div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="handleVisible = false">取消</el-button>
        <el-button type="primary" :loading="handling" @click="submitHandle">保存处理</el-button>
      </template>
    </el-dialog>

    <!-- 评分申诉复核 -->
    <el-dialog
      v-model="appealVisible"
      :title="appealTarget?.status === 'OPEN' ? '复核评分申诉' : '评分申诉详情'"
      width="720px"
    >
      <div v-if="appealTarget && appealTarget.status !== 'OPEN'" class="ap-result">
        <el-tag size="small" :type="appealStatusType(appealTarget.status)" effect="plain">
          {{ appealStatusName(appealTarget.status) }}
        </el-tag>
        <span class="muted small">
          申诉时 {{ appealTarget.scoreBefore }} 分 → 复核后 {{ appealTarget.scoreAfter ?? appealTarget.scoreBefore }} 分
        </span>
        <span v-if="appealTarget.adminNote" class="muted small">说明：{{ appealTarget.adminNote }}</span>
      </div>

      <div v-if="appealTarget" class="ap-panel">
        <div class="ap-meta">
          <el-tag size="small" effect="plain">{{ appealTarget.bankName }}</el-tag>
          <span class="muted">学员：{{ appealTarget.reporter }}</span>
          <span class="muted">{{ fmt(appealTarget.createdAt) }}</span>
          <span class="muted">申诉时 {{ appealTarget.scoreBefore }} / {{ appealTarget.scoreMax }} 分</span>
        </div>
        <div class="ap-stem">{{ appealTarget.questionStem }}</div>

        <div class="ap-grid">
          <div class="ap-block">
            <div class="ap-label">学员作答</div>
            <div class="ap-text">{{ appealTarget.myAnswer || '（未作答）' }}</div>
          </div>
          <div class="ap-block">
            <div class="ap-label">参考答案</div>
            <div class="ap-text">{{ appealTarget.referenceAnswer || '（本题暂无参考答案）' }}</div>
          </div>
        </div>

        <div v-if="appealTarget.scorePoints?.length" class="ap-block">
          <div class="ap-label">采分点</div>
          <div v-for="(p, i) in appealTarget.scorePoints" :key="i" class="ap-point">
            <span class="p-score">{{ p.score }} 分</span>{{ p.text }}
          </div>
        </div>

        <div v-if="appealTarget.aiGrade" class="ap-block">
          <div class="ap-label">
            AI 评分 {{ appealTarget.aiGrade.score }} 分
            <span class="muted small">
              区间 {{ appealTarget.aiGrade.scoreMin }}~{{ appealTarget.aiGrade.scoreMax }}
              · 置信 {{ appealTarget.aiGrade.confidence }}
            </span>
          </div>
          <div class="ap-text">{{ appealTarget.aiGrade.comment }}</div>
          <div v-if="appealTarget.aiGrade.hitPoints?.length" class="ap-line ok">
            命中：{{ appealTarget.aiGrade.hitPoints.join('；') }}
          </div>
          <div v-if="appealTarget.aiGrade.missPoints?.length" class="ap-line bad">
            遗漏：{{ appealTarget.aiGrade.missPoints.join('；') }}
          </div>
        </div>

        <div class="ap-block">
          <div class="ap-label">学员申诉</div>
          <div class="ap-text">{{ appealTarget.reason }}</div>
        </div>
      </div>

      <el-form label-width="84px" label-position="left" style="margin-top: 16px">
        <el-form-item label="处理结果">
          <el-radio-group v-model="appealForm.action" :disabled="appealTarget?.status !== 'OPEN'">
            <el-radio value="UPHELD">维持原判</el-radio>
            <el-radio value="ADJUSTED">调整分数</el-radio>
            <el-radio value="REJECTED">驳回申诉</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="appealForm.action === 'ADJUSTED'" label="复核分数">
          <el-input-number
            v-model="appealForm.score"
            :min="0"
            :max="Number(appealTarget?.scoreMax || 0)"
            :step="0.5"
            :precision="1"
          />
          <span class="muted small" style="margin-left: 8px">
            满分 {{ appealTarget?.scoreMax }} 分，得分率 ≥60% 视为通过
          </span>
        </el-form-item>
        <el-form-item label="复核说明">
          <el-input
            v-model="appealForm.note"
            type="textarea"
            :rows="3"
            maxlength="300"
            show-word-limit
            placeholder="会显示在学员的「我的反馈 → 评分申诉」里"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="appealVisible = false">关闭</el-button>
        <el-button
          v-if="appealTarget?.status === 'OPEN'"
          type="primary"
          :loading="appealing"
          @click="submitAppeal"
        >
          保存复核
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useRouter } from 'vue-router'
import { api } from '../api'
import { reportStatusName, reportStatusType, appealStatusName, appealStatusType } from '../constants'
import { useUserStore } from '../store'

const store = useUserStore()
const router = useRouter()
const loading = ref(false)
const tab = ref('overview')

const overview = ref({})
const users = reactive({ rows: [], total: 0, page: 1, size: 20 })
const templates = ref([])
const sessions = reactive({ rows: [], total: 0, page: 1, size: 20 })
const reports = reactive({ rows: [], total: 0, page: 1, size: 20 })
const reportStatus = ref('OPEN')
const handleVisible = ref(false)
const handleTarget = ref(null)
const handling = ref(false)
const handleForm = reactive({ status: 'FIXED', note: '', offline: false })

const appeals = reactive({ rows: [], total: 0, page: 1, size: 20 })
const appealStatus = ref('OPEN')
const appealVisible = ref(false)
const appealTarget = ref(null)
const appealing = ref(false)
const appealForm = reactive({ action: 'UPHELD', score: 0, note: '' })

const keyword = ref('')
const tplVisible = ref(false)
const saving = ref(false)
const tplForm = reactive({ id: null, name: '', subject: '', description: '', status: 'PUBLISHED' })

const cards = computed(() => [
  { label: '账号总数', value: overview.value.users ?? '—' },
  { label: '正常账号', value: overview.value.activeUsers ?? '—' },
  { label: '题目总数', value: overview.value.questions ?? '—' },
  { label: '模板题库', value: overview.value.templateBanks ?? '—' },
  { label: '练习场次', value: overview.value.sessions ?? '—' },
  { label: '今日作答', value: overview.value.todayAnswers ?? '—' },
  { label: '待处理报错', value: overview.value.openReports ?? '—' },
  { label: '待复核申诉', value: overview.value.openAppeals ?? '—' }
])

function isAdmin(role) {
  const r = String(role || '').toUpperCase()
  return r === 'ADMIN' || r === 'SUPER_ADMIN'
}

function canToggle(row) {
  return row.status === 0 || (!isAdmin(row.role) && row.id !== store.user?.id)
}

function fmt(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 16)
}

async function loadOverview() {
  overview.value = await api.adminOverview()
}

async function loadUsers(page = 1) {
  const d = await api.adminUsers(keyword.value, page, users.size)
  users.rows = d.rows
  users.total = d.total
  users.page = d.page
}

async function loadTemplates() {
  templates.value = await api.adminTemplates()
}

async function loadSessions(page = 1) {
  const d = await api.adminSessions(page, sessions.size)
  sessions.rows = d.rows
  sessions.total = d.total
  sessions.page = d.page
}

async function loadReports(page = 1) {
  const d = await api.adminReports(reportStatus.value, page, reports.size)
  reports.rows = d.rows
  reports.total = d.total
  reports.page = d.page
}

async function loadAppeals(page = 1) {
  const d = await api.adminAppeals(appealStatus.value, page, appeals.size)
  appeals.rows = d.rows
  appeals.total = d.total
  appeals.page = d.page
}

function openAppeal(row) {
  appealTarget.value = row
  appealForm.action = 'UPHELD'
  appealForm.score = Number(row.scoreBefore) || 0
  appealForm.note = ''
  appealVisible.value = true
}

async function submitAppeal() {
  if (!appealTarget.value) return
  if (appealForm.action === 'ADJUSTED') {
    if (appealForm.score === null || appealForm.score === undefined) {
      ElMessage.warning('请填写复核分数')
      return
    }
  }
  appealing.value = true
  try {
    await api.adminHandleAppeal(appealTarget.value.id, { ...appealForm })
    ElMessage.success('复核结果已保存')
    appealVisible.value = false
    await loadAppeals(appeals.page)
    await loadOverview()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    appealing.value = false
  }
}

function openHandle(row) {
  handleTarget.value = row
  handleForm.status = row.status === 'OPEN' ? 'FIXED' : row.status
  handleForm.note = row.adminNote || ''
  handleForm.offline = false
  handleVisible.value = true
}

async function submitHandle() {
  if (!handleTarget.value) return
  handling.value = true
  try {
    await api.adminHandleReport(handleTarget.value.id, { ...handleForm })
    ElMessage.success('已保存处理结果')
    handleVisible.value = false
    await loadReports(reports.page)
    await loadOverview()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    handling.value = false
  }
}

async function onTab(name) {
  loading.value = true
  try {
    if (name === 'overview') {
      await loadOverview()
      await loadSessions(1)
    } else if (name === 'users') {
      await loadUsers(1)
    } else if (name === 'templates') {
      await loadTemplates()
    } else if (name === 'sessions') {
      await loadSessions(1)
    } else if (name === 'reports') {
      await loadReports(1)
    } else if (name === 'appeals') {
      await loadAppeals(1)
    }
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function toggleUser(row) {
  const enable = row.status !== 1
  try {
    await ElMessageBox.confirm(
      enable
        ? `恢复「${row.nickname || row.username}」的访问权限？`
        : `禁用后「${row.nickname || row.username}」将立即无法登录和作答，确定吗？`,
      enable ? '启用账号' : '禁用账号',
      { confirmButtonText: enable ? '启用' : '禁用', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await api.adminSetUserStatus(row.id, enable)
    ElMessage.success(enable ? '已启用' : '已禁用')
    await loadUsers(users.page)
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function openTpl(row) {
  tplForm.id = row ? row.id : null
  tplForm.name = row ? row.name : ''
  tplForm.subject = row ? row.subject : ''
  tplForm.description = row ? row.description : ''
  tplForm.status = row ? row.status : 'PUBLISHED'
  tplVisible.value = true
}

async function saveTpl() {
  if (!tplForm.name.trim()) {
    ElMessage.warning('请填写名称')
    return
  }
  saving.value = true
  try {
    if (tplForm.id) {
      await api.adminUpdateTemplate(tplForm.id, { ...tplForm })
      ElMessage.success('已保存')
    } else {
      const r = await api.adminCreateTemplate({ ...tplForm })
      ElMessage.success('已创建，去添加题目吧')
      tplVisible.value = false
      await loadTemplates()
      return
    }
    tplVisible.value = false
    await loadTemplates()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

async function removeTpl(row) {
  try {
    await ElMessageBox.confirm(
      `删除「${row.name}」会同时删除其中 ${row.questionCount} 道题，已下载的副本不受影响。确定吗？`,
      '删除模板题库',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await api.adminDeleteTemplate(row.id)
    ElMessage.success('已删除')
    await loadTemplates()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

onMounted(async () => {
  if (!isAdmin(store.user?.role)) {
    ElMessage.warning('需要管理员权限')
    router.replace('/dashboard')
    return
  }
  loading.value = true
  try {
    await loadOverview()
    await loadSessions(1)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.stat-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; }
.stat { padding: 16px 18px; }
.s-val { font-size: 26px; font-weight: 500; color: #246b54; line-height: 1.2; }
.toolbar { display: flex; align-items: center; gap: 10px; }
.ok { color: #2f7d5d; }
.bad { color: #bf6a52; }
.stem-cell {
  font-size: 13px;
  line-height: 1.6;
  margin-bottom: 4px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.feed-box { background: #f5f7f4; border-radius: 10px; padding: 12px 14px; }
.feed-meta { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; font-size: 12px; }
.feed-stem { font-size: 13px; line-height: 1.7; color: #25382f; }
.feed-detail { font-size: 13px; line-height: 1.7; color: #6b7a6d; margin-top: 8px; }

/* 评分申诉复核 */
.ap-panel { background: #f5f7f4; border-radius: 10px; padding: 14px 16px; }
.ap-result {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  background: #e9f4ec;
  border-radius: 8px;
  padding: 8px 12px;
  margin-bottom: 10px;
}
.ap-meta { display: flex; align-items: center; gap: 12px; font-size: 12px; margin-bottom: 10px; }
.ap-stem { font-size: 14px; line-height: 1.8; color: #25382f; margin-bottom: 10px; }
.ap-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
.ap-block { background: #fff; border: 1px solid #e9efe6; border-radius: 8px; padding: 10px 12px; margin-top: 8px; }
.ap-label { font-size: 12px; color: #8c9a8e; margin-bottom: 6px; }
.ap-text { font-size: 13px; line-height: 1.8; color: #25382f; white-space: pre-wrap; }
.ap-point { font-size: 13px; line-height: 1.9; color: #3d4f45; }
.p-score { color: #246b54; font-family: ui-monospace, Consolas, monospace; margin-right: 8px; }
.ap-line { font-size: 12px; line-height: 1.8; margin-top: 4px; }
.ap-line.ok { color: #2f7d5d; }
.ap-line.bad { color: #bf6a52; }
:deep(.op-cell .cell) { white-space: nowrap; }
@media (max-width: 1100px) {
  .stat-grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
