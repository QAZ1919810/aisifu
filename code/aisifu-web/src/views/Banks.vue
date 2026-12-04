<template>
  <div>
    <div class="head">
      <div>
        <h2 class="page-title">题库</h2>
        <p class="page-sub">题库可以增删改查；系统模板只是随站提供的初始题库，下载后就是你自己的一份。</p>
      </div>
      <el-button type="primary" @click="tab = 'import'">导入题库</el-button>
    </div>

    <el-tabs v-model="tab" class="bank-tabs">
      <el-tab-pane label="我的题库" name="banks">
    <div v-loading="loading">
      <div class="section">
        <div class="section-head">
          <span class="section-title">我的题库</span>
          <span class="count">{{ banks.mine.length }} 个</span>
          <el-button size="small" type="primary" plain style="margin-left: auto" @click="openCreate">
            + 新建题库
          </el-button>
        </div>

        <el-empty v-if="!banks.mine.length" description="还没有题库。可以从下面的模板下载一套，也可以直接导入你自己的题库。" :image-size="70">
          <el-button type="primary" plain @click="tab = 'import'">导入题库</el-button>
        </el-empty>

        <el-row :gutter="16">
          <el-col :span="8" v-for="b in banks.mine" :key="b.id">
            <div class="bank-card">
              <div class="bank-head">
                <span class="bank-name">{{ b.name }}</span>
                <el-tag v-if="b.loaded" size="small" type="success" effect="plain">已加载</el-tag>
              </div>
              <div class="bank-sub">{{ b.subject || '未分类' }} · {{ b.questionCount }} 题 · {{ b.groupCount }} 个题组</div>
              <div class="bank-desc">{{ b.description || '暂无简介' }}</div>
              <div class="bank-actions">
                <el-button size="small" @click="$router.push('/banks/' + b.id)">查看题目</el-button>
                <el-button v-if="!b.loaded" size="small" type="primary" @click="load(b)">加载到刷题区</el-button>
                <el-button v-else size="small" @click="unload(b)">移出刷题区</el-button>
                <el-button size="small" text type="danger" @click="removeBank(b)">删除</el-button>
              </div>
            </div>
          </el-col>
        </el-row>
      </div>

      <div class="section">
        <div class="section-head">
          <span class="section-title">系统模板库</span>
          <span class="count">只读，下载后成为你的副本</span>
        </div>
        <el-row :gutter="16">
          <el-col :span="8" v-for="b in banks.templates" :key="b.id">
            <div class="bank-card template">
              <div class="bank-head">
                <span class="bank-name">{{ b.name }}</span>
                <el-tag size="small" effect="plain">模板</el-tag>
              </div>
              <div class="bank-sub">{{ b.subject }} · {{ b.questionCount }} 题 · {{ b.groupCount }} 个题组</div>
              <div class="bank-desc">{{ b.description }}</div>
              <div class="bank-actions">
                <el-button size="small" type="primary" plain :loading="downloading === b.id" @click="download(b)">
                  下载到我的题库
                </el-button>
              </div>
            </div>
          </el-col>
        </el-row>
      </div>
    </div>
      </el-tab-pane>

      <el-tab-pane label="导入题库" name="import" lazy>
        <Import embedded @done="refresh" />
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="createVisible" title="新建题库" width="520px">
      <el-form label-width="80px" label-position="left">
        <el-form-item label="名称">
          <el-input v-model="createForm.name" placeholder="例如：数据结构错题集" />
        </el-form-item>
        <el-form-item label="学科">
          <el-input v-model="createForm.subject" placeholder="例如：计算机" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="createForm.description" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="createBank">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../api'
import Import from './Import.vue'

const router = useRouter()
const route = useRoute()
const tab = ref('banks')
const loading = ref(false)
const downloading = ref(null)
const creating = ref(false)
const createVisible = ref(false)
const createForm = reactive({ name: '', subject: '', description: '' })

function openCreate() {
  createForm.name = ''
  createForm.subject = ''
  createForm.description = ''
  createVisible.value = true
}

async function createBank() {
  if (!createForm.name.trim()) {
    ElMessage.warning('请填写题库名称')
    return
  }
  creating.value = true
  try {
    const r = await api.createBank({ ...createForm })
    ElMessage.success('已创建')
    createVisible.value = false
    await refresh()
    router.push('/banks/' + r.bankId)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    creating.value = false
  }
}

async function removeBank(b) {
  try {
    await ElMessageBox.confirm(
      `删除「${b.name}」会同时删除其中的题目，且无法恢复。确定吗？`,
      '删除题库',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await api.deleteBank(b.id)
    ElMessage.success('已删除')
    await refresh()
  } catch (e) {
    ElMessage.error(e.message)
  }
}
const banks = reactive({ templates: [], mine: [] })

async function refresh() {
  loading.value = true
  try {
    const data = await api.banks()
    banks.templates = data.templates
    banks.mine = data.mine
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function download(b) {
  downloading.value = b.id
  try {
    await api.downloadBank(b.id)
    ElMessage.success('已下载，题库现在归你了')
    await refresh()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    downloading.value = null
  }
}

async function load(b) {
  try {
    await api.loadBank(b.id)
    ElMessage.success('已加载到刷题区')
    await refresh()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function unload(b) {
  try {
    await api.unloadBank(b.id)
    ElMessage.success('已移出刷题区')
    await refresh()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

onMounted(async () => {
  if (route.query.tab === 'import') tab.value = 'import'
  await refresh()
})
</script>

<style scoped>
.head { display: flex; align-items: flex-start; justify-content: space-between; margin-bottom: 4px; }
.bank-tabs :deep(.el-tabs__header) { margin-bottom: 18px; }
.section { margin-bottom: 32px; }
.section-head { display: flex; align-items: baseline; gap: 10px; margin-bottom: 14px; }
.section-title { font-size: 16px; font-weight: 500; }
.count { font-size: 12px; color: #8c9a8e; }
.bank-card {
  background: #fff;
  border: 1px solid #e2e9e1;
  border-radius: 12px;
  padding: 18px;
  margin-bottom: 16px;
  min-height: 190px;
  height: 100%;
  display: flex;
  flex-direction: column;
}
.bank-actions { margin-top: auto; padding-top: 14px; }
.bank-card.template { background: #fbfcfa; }
.bank-head { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
.bank-name { font-size: 15px; font-weight: 500; }
.bank-sub { font-size: 12px; color: #6b7a6d; margin-top: 8px; }
.bank-desc {
  font-size: 12px;
  color: #8c9a8e;
  margin-top: 8px;
  line-height: 1.6;
  flex: 1;
  overflow: hidden;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
.bank-actions { margin-top: 14px; display: flex; gap: 8px; }
</style>
