<template>
  <div v-loading="loading">
    <div class="head">
      <div>
        <h2 class="page-title">{{ bank?.name || '题库' }}</h2>
        <p class="page-sub">
          {{ bank?.subject }} · {{ detail?.questionCount || 0 }} 题 ·
          {{ bank?.groupCount || 0 }} 个题组
        </p>
      </div>
      <div>
        <el-button @click="openEditor(null)">+ 新增题目</el-button>
        <el-button v-if="!bank?.loaded && !bank?.isTemplate" type="primary" @click="load">加载到刷题区</el-button>
        <el-button v-else type="success" plain @click="$router.push('/practice')">去刷题</el-button>
      </div>
    </div>

    <el-row :gutter="16">
      <el-col :span="6">
        <div class="card">
          <div class="section-title">知识点</div>
          <el-tree
            :data="detail?.kpTree || []"
            node-key="id"
            :props="{ label: 'name', children: 'children' }"
            default-expand-all
            highlight-current
            @node-click="onKpClick"
          >
            <template #default="{ data }">
              <span class="kp">
                {{ data.name }}
                <span class="kp-count">{{ data.questionCount }}</span>
              </span>
            </template>
          </el-tree>
          <div style="margin-top: 10px; display: flex; gap: 6px; flex-wrap: wrap">
            <el-button v-if="selectedKp" size="small" text @click="clearKp">清除筛选</el-button>
            <el-button size="small" text type="primary" @click="openKp">+ 加知识点</el-button>
          </div>
        </div>
      </el-col>

      <el-col :span="18">
        <div class="card">
          <div class="list-head">
            <span class="section-title">
              {{ selectedKp ? '筛选结果' : '全部题目' }}（{{ total }}）
            </span>
            <el-tag v-for="(v, k) in detail?.typeCount || {}" :key="k" size="small" effect="plain" style="margin-left: 6px">
              {{ typeName(k) }} {{ v }}
            </el-tag>
          </div>

          <div v-for="q in rows" :key="q.id" class="q-item">
            <div class="tag-line">
              <el-tag size="small" effect="plain">{{ typeName(q.type) }}</el-tag>
              <span class="muted">难度 {{ '★'.repeat(q.difficulty) }}{{ '☆'.repeat(5 - q.difficulty) }}</span>
              <span class="muted">{{ q.score }} 分</span>
              <el-tag v-if="q.groupId" size="small" type="warning" effect="plain">题组子题</el-tag>
            </div>
            <div class="stem">{{ q.stem }}</div>
            <div v-if="q.analysis" class="analysis">解析：{{ q.analysis }}</div>
            <div class="q-actions">
              <el-button size="small" text type="primary" @click="openEditor(q)">编辑</el-button>
              <el-button size="small" text type="danger" @click="removeQuestion(q)">删除</el-button>
            </div>
          </div>

          <el-empty v-if="!rows.length" description="这里还没有题目" :image-size="70" />

          <el-pagination
            v-if="total > size"
            v-model:current-page="page"
            :page-size="size"
            :total="total"
            layout="prev, pager, next"
            style="margin-top: 16px; justify-content: center"
            @current-change="loadQuestions"
          />
        </div>
      </el-col>
    </el-row>
    <QuestionEditor
      v-model="editorVisible"
      :bank-id="route.params.id"
      :question-id="editingId"
      :kp-tree="detail?.kpTree || []"
      @saved="afterSave"
    />

    <el-dialog v-model="kpVisible" title="新增知识点" width="420px">
      <el-form label-width="80px" label-position="left">
        <el-form-item label="名称">
          <el-input v-model="kpName" placeholder="例如：第 3 章 图" />
        </el-form-item>
        <el-form-item label="上级">
          <el-tree-select
            v-model="kpParent"
            :data="detail?.kpTree || []"
            :props="{ label: 'name', children: 'children' }"
            node-key="id"
            check-strictly
            clearable
            placeholder="不选则为一级知识点"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="kpVisible = false">取消</el-button>
        <el-button type="primary" @click="saveKp">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api'
import QuestionEditor from './QuestionEditor.vue'

const route = useRoute()
const loading = ref(false)
const bank = ref(null)
const detail = ref(null)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const selectedKp = ref(null)
const editorVisible = ref(false)
const editingId = ref(null)
const kpVisible = ref(false)
const kpName = ref('')
const kpParent = ref(null)

function openEditor(q) {
  editingId.value = q ? q.id : null
  editorVisible.value = true
}

async function afterSave() {
  await refresh()
}

async function removeQuestion(q) {
  try {
    await ElMessageBox.confirm('删除后不可恢复，确定删除这道题吗？', '删除题目', {
      confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning'
    })
  } catch {
    return
  }
  try {
    await api.deleteQuestion(q.id)
    ElMessage.success('已删除')
    await refresh()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function openKp() {
  kpName.value = ''
  kpParent.value = selectedKp.value ? selectedKp.value.id : null
  kpVisible.value = true
}

async function saveKp() {
  if (!kpName.value.trim()) {
    ElMessage.warning('请填写知识点名称')
    return
  }
  try {
    await api.createKp(route.params.id, { name: kpName.value, parentId: kpParent.value || 0 })
    ElMessage.success('已添加')
    kpVisible.value = false
    await refresh()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

const TYPES = { SINGLE: '单选', MULTI: '多选', JUDGE: '判断', BLANK: '填空', ESSAY: '简答' }
const typeName = (t) => TYPES[t] || t

async function refresh() {
  loading.value = true
  try {
    detail.value = await api.bankDetail(route.params.id)
    bank.value = detail.value.bank
    await loadQuestions()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function loadQuestions() {
  try {
    const data = await api.bankQuestions(route.params.id, selectedKp.value?.id, page.value, size)
    rows.value = data.rows
    total.value = data.total
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function onKpClick(data) {
  selectedKp.value = data
  page.value = 1
  loadQuestions()
}

function clearKp() {
  selectedKp.value = null
  page.value = 1
  loadQuestions()
}

async function load() {
  try {
    await api.loadBank(route.params.id)
    ElMessage.success('已加载到刷题区')
    await refresh()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

onMounted(refresh)
</script>

<style scoped>
.head { display: flex; justify-content: space-between; align-items: flex-start; }
.section-title { font-size: 15px; font-weight: 500; }
.kp { display: flex; justify-content: space-between; width: 100%; padding-right: 8px; font-size: 13px; }
.kp-count { color: #8c9a8e; font-size: 12px; }
.list-head { display: flex; align-items: center; flex-wrap: wrap; gap: 4px; margin-bottom: 14px; }
.q-item { padding: 14px 0; border-bottom: 1px dashed #e2e9e1; }
.q-item:last-child { border-bottom: none; }
.q-actions { margin-top: 8px; display: flex; gap: 4px; }
.analysis { margin-top: 8px; font-size: 13px; color: #6b7a6d; background: #f5f7f4; padding: 10px 12px; border-radius: 8px; }
</style>
