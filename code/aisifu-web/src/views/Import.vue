<template>
  <div>
    <h2 v-if="!embedded" class="page-title">导入题库</h2>
    <p v-if="!embedded" class="page-sub">
      支持 Excel（xlsx / xls）、Word（docx）、CSV、纯文本（txt / md）。解析结果先进入校对台，确认后才写入题库。
    </p>

    <div class="card">
      <div class="upload-row">
        <div class="field">
          <span class="label">导入到</span>
          <el-select v-model="bankId" placeholder="选择题库" style="width: 240px" :disabled="!!task">
            <el-option v-for="b in banks" :key="b.id" :label="`${b.name}（${b.questionCount} 题）`" :value="b.id" />
          </el-select>
          <el-button text type="primary" :disabled="!!task" @click="openCreateBank">+ 新建题库</el-button>
        </div>
        <input ref="fileInput" type="file" accept=".xlsx,.xls,.docx,.csv,.txt,.md" hidden @change="onFile" />
        <el-button type="primary" :loading="uploading" :disabled="!bankId" @click="pick">
          选择文件并解析
        </el-button>
        <span class="muted small">单个文件 ≤ 10MB，单次 ≤ 500 题</span>
        <el-button v-if="task" text @click="reset">重新选择</el-button>
      </div>

      <div v-if="!banks.length" class="muted small" style="margin-top: 12px">
        <template v-if="embedded">还没有自己的题库，请先到「我的题库」新建一个，或下载一套模板。</template>
        <template v-else>
          还没有自己的题库。先去
          <el-link type="primary" @click="$router.push('/banks')">题库页</el-link>
          新建一个，或从模板下载一套。
        </template>
      </div>

      <el-collapse v-if="history.length" style="margin-top: 12px">
        <el-collapse-item title="最近的导入记录" name="h">
          <div v-for="h in history" :key="h.id" class="history-row">
            <span class="mono">#{{ h.id }}</span>
            <span class="h-name">{{ h.fileName }}</span>
            <el-tag size="small" effect="plain">{{ h.sourceType }}</el-tag>
            <span class="muted small">{{ h.count }} 题</span>
            <el-tag size="small" :type="h.status === 'COMMITTED' ? 'success' : 'info'" effect="plain">
              {{ h.status === 'COMMITTED' ? '已入库' : '待确认' }}
            </el-tag>
            <span class="muted small">{{ h.bankName }}</span>
            <el-button size="small" text type="primary" @click="openHistory(h)">查看</el-button>
          </div>
        </el-collapse-item>
      </el-collapse>
    </div>

    <template v-if="task">
      <div class="card" style="margin-top: 16px">
        <div class="summary-row">
          <span class="f-name">{{ task.fileName }}</span>
          <el-tag size="small" effect="plain">{{ task.sourceType }}</el-tag>
          <span class="muted small">共 {{ task.total }} 条</span>
          <span class="chip ok">正常 {{ task.ok }}</span>
          <span class="chip warn">待确认 {{ task.needReview }}</span>
          <span class="chip gray">重复 {{ task.dup }}</span>
          <span class="chip bad">错误 {{ task.error }}</span>
          <span v-if="task.groups" class="chip brand">题组 {{ task.groups }}</span>
          <span class="muted small" style="margin-left: auto">
            已选 {{ selected.length }} 条
          </span>
        </div>

        <el-table
          :data="rows"
          size="small"
          row-key="index"
          max-height="520"
          style="margin-top: 12px"
          @selection-change="onSelect"
          ref="tableRef"
        >
          <el-table-column type="selection" width="42" :selectable="() => true" />
          <el-table-column prop="index" label="#" width="50" />
          <el-table-column label="状态" width="96">
            <template #default="{ row }">
              <el-tooltip :content="row.issues.join('；') || '无问题'" placement="top">
                <el-tag size="small" :type="statusType(row.status)" effect="plain">
                  {{ statusName(row.status) }}
                </el-tag>
              </el-tooltip>
            </template>
          </el-table-column>
          <el-table-column label="题型" width="80">
            <template #default="{ row }">
              <span class="muted">{{ typeName(row.type) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="题干" min-width="320" show-overflow-tooltip>
            <template #default="{ row }">
              <span v-if="row.material" class="mat-flag">组</span>
              <span>{{ row.stem }}</span>
            </template>
          </el-table-column>
          <el-table-column label="答案" width="150" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="mono">{{ row.answerText || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="kpName" label="知识点" width="110" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="muted">{{ row.kpName || '未指定' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="分值" width="64">
            <template #default="{ row }">{{ row.score ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="132" fixed="right" class-name="op-cell">
            <template #default="{ row }">
              <el-button size="small" text type="primary" @click="openEdit(row)">编辑</el-button>
              <el-button size="small" text type="danger" @click="removeRow(row)">移除</el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="foot-row">
          <el-button size="small" @click="toggleAll">全选 / 反选</el-button>
          <el-button size="small" :loading="saving" @click="revalidate">重新校验</el-button>
          <el-checkbox v-model="includeDup" style="margin-left: 8px">同时导入重复题</el-checkbox>
          <span class="muted small">默认跳过与题库已有题目重复的条目</span>
          <el-button
            type="primary"
            style="margin-left: auto"
            :loading="committing"
            :disabled="!selected.length"
            @click="commit"
          >
            确认导入 {{ selected.length }} 题
          </el-button>
        </div>
      </div>
    </template>

    <el-dialog v-model="editVisible" title="编辑题目" width="720px" top="6vh">
      <el-form v-if="editing" label-width="76px" label-position="left">
        <el-form-item label="题型">
          <el-select v-model="editing.type" style="width: 160px">
            <el-option label="单选" value="SINGLE" />
            <el-option label="多选" value="MULTI" />
            <el-option label="判断" value="JUDGE" />
            <el-option label="填空" value="BLANK" />
            <el-option label="简答" value="ESSAY" />
          </el-select>
          <span class="muted small" style="margin-left: 12px">
            改题型后请同步改答案格式
          </span>
        </el-form-item>
        <el-form-item label="题干">
          <el-input v-model="editing.stem" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item v-if="editing.type === 'SINGLE' || editing.type === 'MULTI'" label="选项">
          <div class="opt-edit">
            <div v-for="o in editing.options" :key="o.key" class="opt-line">
              <span class="opt-key">{{ o.key }}</span>
              <el-input v-model="o.content" size="small" />
            </div>
            <div v-if="!editing.options.length" class="muted small">这道题还没有选项，保存前请补上</div>
          </div>
        </el-form-item>
        <el-form-item :label="answerLabel">
          <el-input
            v-model="editing.answerText"
            :type="editing.type === 'ESSAY' ? 'textarea' : 'text'"
            :rows="3"
            :placeholder="answerHint"
          />
          <div class="muted small" style="margin-top: 4px">{{ answerHint }}</div>
        </el-form-item>
        <el-form-item label="解析">
          <el-input v-model="editing.analysis" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="知识点">
          <el-input v-model="editing.kpName" placeholder="留空则不归入知识点；不存在会自动新建" style="width: 260px" />
          <span class="muted small" style="margin-left: 12px">难度</span>
          <el-input-number v-model="editing.difficulty" :min="1" :max="5" size="small" style="width: 100px; margin-left: 8px" />
          <span class="muted small" style="margin-left: 12px">分值</span>
          <el-input-number v-model="editing.score" :min="0.5" :step="0.5" size="small" style="width: 110px; margin-left: 8px" />
        </el-form-item>
        <el-form-item v-if="editing.material" label="材料">
          <el-input v-model="editing.material" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="createVisible" title="新建题库" width="460px">
      <el-form label-width="64px" label-position="left">
        <el-form-item label="名称">
          <el-input v-model="createForm.name" placeholder="例如：金监 · 计算机岗真题" @keyup.enter="doCreateBank" />
        </el-form-item>
        <el-form-item label="学科">
          <el-input v-model="createForm.subject" placeholder="例如：金融监管（可选）" />
        </el-form-item>
      </el-form>
      <div class="muted small">创建后会自动加载到刷题区，并选中它作为本次导入的目标。</div>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="doCreateBank">创建并选中</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api'
import { typeName } from '../constants'

const props = defineProps({ embedded: { type: Boolean, default: false } })
const emit = defineEmits(['done'])
const router = useRouter()
const banks = ref([])
const bankId = ref(null)
const history = ref([])
const task = ref(null)
const rows = ref([])
const selected = ref([])
const uploading = ref(false)
const saving = ref(false)
const committing = ref(false)
const includeDup = ref(false)
const fileInput = ref(null)
const tableRef = ref(null)
const createVisible = ref(false)
const creating = ref(false)
const createForm = reactive({ name: '', subject: '' })

const editVisible = ref(false)
const editing = ref(null)

const answerLabel = computed(() => (editing.value?.type === 'ESSAY' ? '参考答案' : '答案'))
const answerHint = computed(() => {
  const t = editing.value?.type
  if (t === 'SINGLE') return '填选项字母，如 A'
  if (t === 'MULTI') return '填多个字母，如 ABD'
  if (t === 'JUDGE') return '填「对」或「错」'
  if (t === 'BLANK') return '多个空用「；」分隔，同一空的多种写法用「|」，如：后进先出|LIFO；先进先出|FIFO'
  return '学生作答的参考答案，会作为采分依据'
})

function statusName(s) {
  return { OK: '正常', NEED_REVIEW: '待确认', DUP: '重复', ERROR: '错误' }[s] || s
}

function statusType(s) {
  return { OK: 'success', NEED_REVIEW: 'warning', DUP: 'info', ERROR: 'danger' }[s] || 'info'
}

function pick() {
  fileInput.value?.click()
}

async function onFile(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  uploading.value = true
  try {
    const data = await api.uploadImport(bankId.value, file)
    applyTask(data)
    ElMessage.success(`解析完成：共 ${data.total} 条`)
    await loadHistory()
  } catch (err) {
    ElMessage.error(err.message)
  } finally {
    uploading.value = false
  }
}

function applyTask(data) {
  task.value = data
  rows.value = data.rows || []
  includeDup.value = false
  preselect()
}

function preselect(keepIndexes) {
  // 有传入集合时按序号恢复用户的选择；否则默认只勾"正常"与"待确认"
  const keep = keepIndexes
    ? rows.value.filter((r) => keepIndexes.has(r.index))
    : rows.value.filter((r) => r.status === 'OK' || r.status === 'NEED_REVIEW')
  requestAnimationFrame(() => {
    if (!tableRef.value) return
    tableRef.value.clearSelection()
    keep.forEach((r) => tableRef.value.toggleRowSelection(r, true))
    selected.value = keep
  })
}

function onSelect(list) {
  selected.value = list
}

function toggleAll() {
  if (!tableRef.value) return
  const all = selected.value.length === rows.value.length
  tableRef.value.clearSelection()
  if (!all) {
    rows.value.forEach((r) => tableRef.value.toggleRowSelection(r, true))
    selected.value = [...rows.value]
  } else {
    selected.value = []
  }
}

function reset() {
  task.value = null
  rows.value = []
  selected.value = []
}

async function loadHistory() {
  try {
    history.value = await api.importHistory()
  } catch (e) {
    /* 忽略 */
  }
}

async function openHistory(h) {
  try {
    const data = await api.importPreview(h.id)
    applyTask(data)
    bankId.value = data.bankId
    if (data.status === 'COMMITTED') {
      ElMessage.info('这条记录已经入库，只能查看')
    }
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function openEdit(row) {
  editing.value = JSON.parse(JSON.stringify(row))
  if (!editing.value.options) editing.value.options = []
  if (editing.value.score == null) editing.value.score = 2
  editVisible.value = true
}

async function saveEdit() {
  const e = editing.value
  if (!e.stem?.trim()) {
    ElMessage.warning('题干不能为空')
    return
  }
  // 判断题自动补选项
  if (e.type === 'JUDGE' && (!e.options || e.options.length === 0)) {
    e.options = [
      { key: 'T', content: '正确', correct: true },
      { key: 'F', content: '错误', correct: false }
    ]
  }
  const idx = rows.value.findIndex((r) => r.index === e.index)
  if (idx >= 0) {
    e.status = 'OK'
    e.issues = []
    rows.value.splice(idx, 1, e)
  }
  editVisible.value = false
  await persist()
}

async function removeRow(row) {
  try {
    await ElMessageBox.confirm(`从本次导入中移除第 ${row.index} 条？不会影响题库。`, '移除', {
      confirmButtonText: '移除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  rows.value = rows.value.filter((r) => r.index !== row.index)
  await persist()
}

async function persist() {
  saving.value = true
  // 记录当前勾选，避免"编辑一条就把已选的全部清空"
  const keepIndexes = new Set(selected.value.map((r) => r.index))
  try {
    const data = await api.importSaveRows(task.value.taskId, rows.value)
    task.value = data
    rows.value = data.rows || []
    preselect(keepIndexes)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

async function revalidate() {
  await persist()
  ElMessage.success('已重新校验')
}

async function commit() {
  const indexes = selected.value.map((r) => r.index)
  committing.value = true
  try {
    const r = await api.importCommit(task.value.taskId, { includeDup: includeDup.value, indexes })
    const msg = `成功 ${r.created} 题` +
      (r.skippedDup ? `，跳过重复 ${r.skippedDup} 题` : '') +
      (r.failed ? `，失败 ${r.failed} 题` : '')
    if (r.failed) {
      ElMessage.warning(msg + '（失败原因见下表）')
    } else {
      ElMessage.success(msg)
    }
    task.value.status = 'COMMITTED'
    await loadHistory()
    emit('done')
    await ElMessageBox.confirm(
      `${msg}。要现在去看看导入的题目吗？`,
      '导入完成',
      { confirmButtonText: '去题库', cancelButtonText: '留在这里', type: 'success' }
    ).then(() => router.push('/banks/' + task.value.bankId)).catch(() => {})
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    committing.value = false
  }
}

function openCreateBank() {
  createForm.name = ''
  createForm.subject = ''
  createVisible.value = true
}

async function doCreateBank() {
  if (!createForm.name.trim()) {
    ElMessage.warning('请填写题库名称')
    return
  }
  creating.value = true
  try {
    const r = await api.createBank({ name: createForm.name.trim(), subject: createForm.subject.trim(), description: '' })
    const d = await api.banks()
    banks.value = d.mine || []
    bankId.value = r.bankId
    createVisible.value = false
    ElMessage.success('已创建并加载到刷题区')
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    creating.value = false
  }
}

onMounted(async () => {
  try {
    const d = await api.banks()
    banks.value = d.mine || []
    if (banks.value.length) bankId.value = banks.value[0].id
  } catch (e) {
    ElMessage.error(e.message)
  }
  await loadHistory()
})
</script>

<style scoped>
.upload-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 18px 20px;
  border: 1px dashed #cfe0d2;
  border-radius: 12px;
  background: #fbfdfa;
}
.field { display: flex; align-items: center; gap: 8px; }
.label { font-size: 13px; color: #6b7a6d; }
.summary-row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.f-name { font-weight: 500; }
.chip { font-size: 12px; padding: 2px 8px; border-radius: 10px; }
.chip.ok { background: #e9f4ec; color: #2f7d5d; }
.chip.warn { background: #fbf3e7; color: #b07b3a; }
.chip.gray { background: #f1f5ee; color: #6b7a6d; }
.chip.bad { background: #fbeeea; color: #bf6a52; }
.chip.brand { background: #eaf3ed; color: #246b54; }
.foot-row { display: flex; align-items: center; gap: 10px; margin-top: 14px; flex-wrap: wrap; }
.mat-flag {
  display: inline-block; font-size: 11px; color: #246b54;
  background: #eaf3ed; border-radius: 4px; padding: 0 4px; margin-right: 6px;
}
.history-row { display: flex; align-items: center; gap: 10px; padding: 6px 0; font-size: 13px; }
.h-name { max-width: 260px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.opt-edit { display: flex; flex-direction: column; gap: 6px; width: 100%; }
.opt-line { display: flex; align-items: center; gap: 8px; }
.opt-key { font-family: ui-monospace, Consolas, monospace; color: #246b54; width: 16px; }
:deep(.op-cell .cell) { white-space: nowrap; }
</style>
