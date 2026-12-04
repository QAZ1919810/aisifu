<template>
  <div>
    <h2 class="page-title">开始刷题</h2>
    <p class="page-sub">选范围、定题量，系统按题组抽题；抽到材料题时会整组保留，实际题数可能略多于目标。</p>

    <div class="card form-card" v-loading="loading">
      <el-empty v-if="!banks.length" description="刷题区还没有题库，先去题库页加载一套">
        <el-button type="primary" @click="$router.push('/banks')">去题库</el-button>
      </el-empty>

      <template v-else>
        <el-form label-width="90px" label-position="left">
          <el-form-item label="题库">
            <el-select v-model="form.bankId" style="width: 320px" @change="onBankChange">
              <el-option v-for="b in banks" :key="b.id" :label="`${b.name}（${b.questionCount} 题）`" :value="b.id" />
            </el-select>
          </el-form-item>

          <el-form-item label="抽题范围">
            <el-radio-group v-model="form.scopeType">
              <el-radio-button value="ALL">全库随机</el-radio-button>
              <el-radio-button value="KP">按知识点</el-radio-button>
              <el-radio-button value="FAVORITE">收藏</el-radio-button>
              <el-radio-button value="WRONG">错题</el-radio-button>
            </el-radio-group>
          </el-form-item>

          <el-form-item v-if="form.scopeType === 'KP'" label="知识点">
            <el-tree
              ref="treeRef"
              :data="kpTree"
              show-checkbox
              node-key="id"
              :props="{ label: 'name', children: 'children' }"
              default-expand-all
              style="max-height: 240px; overflow: auto; border: 1px solid #e2e9e1; border-radius: 8px; padding: 8px; width: 100%"
            />
          </el-form-item>

          <el-form-item label="题量">
            <el-radio-group v-model="form.targetUnit" style="margin-right: 16px">
              <el-radio-button value="QUESTION">按题数</el-radio-button>
              <el-radio-button value="GROUP">按题组</el-radio-button>
            </el-radio-group>
            <el-input-number
              v-model="form.targetCount"
              :min="form.targetUnit === 'GROUP' ? LIMITS.groupMin : LIMITS.countMin"
              :max="form.targetUnit === 'GROUP' ? LIMITS.groupMax : LIMITS.countMax"
            />
            <span class="muted" style="margin-left: 10px">
              {{ form.targetUnit === 'GROUP' ? '组' : '题' }}
            </span>
          </el-form-item>

          <el-form-item label="答题方式">
            <el-radio-group v-model="form.practiceType">
              <el-radio value="PRACTICE">练习（答完可看解析）</el-radio>
              <el-radio value="EXAM">考试（交卷统一看）</el-radio>
            </el-radio-group>
          </el-form-item>

          <el-form-item v-if="form.practiceType === 'EXAM'" label="限时">
            <el-input-number v-model="form.timeLimitMin" :min="0" :max="300" :step="10" />
            <span class="muted" style="margin-left: 10px">分钟，0 为不限时；到时自动交卷</span>
          </el-form-item>
        </el-form>

        <div class="actions">
          <el-button type="primary" size="large" :loading="creating" @click="start">开始刷题</el-button>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../api'
import { LIMITS } from '../constants'

const router = useRouter()
const route = useRoute()
const loading = ref(false)
const creating = ref(false)
const banks = ref([])
const kpTree = ref([])
const treeRef = ref(null)

const form = reactive({
  bankId: null,
  scopeType: 'ALL',
  targetUnit: 'QUESTION',
  targetCount: LIMITS.countDefault,
  practiceType: 'PRACTICE',
  timeLimitMin: 0
})

async function onBankChange(id) {
  try {
    const d = await api.bankDetail(id)
    kpTree.value = d.kpTree || []
    await nextTick()
    applyPresetKps()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

// 从报告页跳过来时，按名字勾选建议的知识点
function applyPresetKps() {
  const names = (route.query.kps || '').split(',').map((x) => x.trim()).filter(Boolean)
  if (!names.length || !treeRef.value) return
  const ids = []
  const walk = (nodes) => {
    for (const n of nodes) {
      if (names.includes(n.name)) ids.push(n.id)
      if (n.children?.length) walk(n.children)
    }
  }
  walk(kpTree.value)
  if (ids.length) {
    treeRef.value.setCheckedKeys(ids)
    ElMessage.info(`已按报告建议预选 ${ids.length} 个知识点，可自行调整`)
  }
}

async function start() {
  if (!form.bankId) {
    ElMessage.warning('请先选择题库')
    return
  }
  const payload = { ...form }
  payload.timeLimitSec = form.practiceType === 'EXAM' && form.timeLimitMin > 0
    ? form.timeLimitMin * 60
    : null
  if (form.scopeType === 'KP') {
    const ids = treeRef.value?.getCheckedKeys(true) || []
    if (!ids.length) {
      ElMessage.warning('请至少勾选一个知识点')
      return
    }
    payload.kpIds = ids
  }
  creating.value = true
  try {
    const data = await api.createSession(payload)
    if (data.notice) ElMessage.info(data.notice)
    router.push('/session/' + data.sessionId)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    creating.value = false
  }
}

onMounted(async () => {
  loading.value = true
  try {
    banks.value = await api.loadedBanks()
    const presetBank = Number(route.query.bankId || 0)
    if (presetBank && !banks.value.some((b) => b.id === presetBank)) {
      try {
        await api.loadBank(presetBank)
        banks.value = await api.loadedBanks()
        ElMessage.info('已自动把报告对应的题库加载到刷题区')
      } catch (e) {
        console.warn('自动加载题库失败', e.message)
      }
    }
    if (presetBank && banks.value.some((b) => b.id === presetBank)) {
      form.bankId = presetBank
      if (route.query.count) form.targetCount = Number(route.query.count)
      if (route.query.scope === 'KP') form.scopeType = 'KP'
      await onBankChange(presetBank)
      return
    }
    if (banks.value.length) {
      form.bankId = banks.value[0].id
      if (route.query.count) form.targetCount = Number(route.query.count)
      if (route.query.scope === 'KP') form.scopeType = 'KP'
      await onBankChange(form.bankId)
    }
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.form-card { max-width: 820px; }
.actions { margin-top: 8px; padding-left: 90px; }
</style>
