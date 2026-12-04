<template>
  <el-dialog v-model="visible" :title="questionId ? '编辑题目' : '新增题目'" width="760px" @closed="reset">
    <el-form label-width="80px" label-position="left" v-loading="loading">
      <el-form-item label="题型">
        <el-radio-group v-model="form.type" :disabled="!!questionId">
          <el-radio-button value="SINGLE">单选</el-radio-button>
          <el-radio-button value="MULTI">多选</el-radio-button>
          <el-radio-button value="JUDGE">判断</el-radio-button>
          <el-radio-button value="BLANK">填空</el-radio-button>
          <el-radio-button value="ESSAY">简答</el-radio-button>
        </el-radio-group>
      </el-form-item>

      <el-form-item label="题干">
        <el-input v-model="form.stem" type="textarea" :rows="3" placeholder="支持换行；公式可用 $...$" />
      </el-form-item>

      <!-- 选择题选项 -->
      <el-form-item v-if="isChoice" label="选项">
        <div class="options">
          <div v-for="(o, i) in form.options" :key="i" class="opt-row">
            <el-input v-model="o.key" style="width: 60px" disabled />
            <el-input v-model="o.content" placeholder="选项内容" />
            <el-checkbox v-model="o.correct" :disabled="form.type === 'SINGLE'" @change="onCorrectChange(o)">
              正确
            </el-checkbox>
            <el-button text type="danger" :disabled="form.options.length <= 2" @click="removeOption(i)">删除</el-button>
          </div>
          <el-button text type="primary" :disabled="form.options.length >= 8" @click="addOption">+ 添加选项</el-button>
          <div class="hint" v-if="form.type === 'SINGLE'">单选题只能有一个正确答案</div>
        </div>
      </el-form-item>

      <!-- 判断题 -->
      <el-form-item v-if="form.type === 'JUDGE'" label="正确答案">
        <el-radio-group v-model="form.judgeAnswer">
          <el-radio value="T">正确</el-radio>
          <el-radio value="F">错误</el-radio>
        </el-radio-group>
      </el-form-item>

      <!-- 填空题 -->
      <el-form-item v-if="form.type === 'BLANK'" label="答案">
        <div class="blanks">
          <div v-for="(b, i) in form.blanks" :key="i" class="opt-row">
            <span class="muted">第 {{ i + 1 }} 空</span>
            <el-input v-model="form.blanks[i]" placeholder="多个等价答案用 | 分隔" />
            <el-button text type="danger" :disabled="form.blanks.length <= 1" @click="form.blanks.splice(i, 1)">删除</el-button>
          </div>
          <el-button text type="primary" @click="form.blanks.push('')">+ 添加空</el-button>
        </div>
      </el-form-item>

      <!-- 简答题 -->
      <el-form-item v-if="form.type === 'ESSAY'" label="参考答案">
        <el-input v-model="form.reference" type="textarea" :rows="3" placeholder="用于自评对照与 AI 评分依据" />
      </el-form-item>

      <el-form-item label="解析">
        <el-input v-model="form.analysis" type="textarea" :rows="2" placeholder="提交后展示给用户" />
      </el-form-item>

      <el-row :gutter="16">
        <el-col :span="12">
          <el-form-item label="难度">
            <el-rate v-model="form.difficulty" :max="5" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="分值">
            <el-input-number v-model="form.score" :min="0.5" :max="50" :step="0.5" />
          </el-form-item>
        </el-col>
      </el-row>

      <el-form-item label="知识点">
        <el-tree-select
          v-model="form.kpIds"
          :data="kpTree"
          :props="{ label: 'name', children: 'children' }"
          node-key="id"
          multiple
          show-checkbox
          check-strictly
          placeholder="选择归属知识点（建议必选）"
          style="width: 100%"
        />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api'

const props = defineProps({
  modelValue: Boolean,
  bankId: [Number, String],
  questionId: [Number, String],
  kpTree: { type: Array, default: () => [] }
})
const emit = defineEmits(['update:modelValue', 'saved'])

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

const loading = ref(false)
const saving = ref(false)
const form = reactive({
  type: 'SINGLE',
  stem: '',
  options: [
    { key: 'A', content: '', correct: true },
    { key: 'B', content: '', correct: false },
    { key: 'C', content: '', correct: false },
    { key: 'D', content: '', correct: false }
  ],
  judgeAnswer: 'T',
  blanks: [''],
  reference: '',
  analysis: '',
  difficulty: 3,
  score: 2,
  kpIds: []
})

const isChoice = computed(() => form.type === 'SINGLE' || form.type === 'MULTI')

const LETTERS = ['A', 'B', 'C', 'D', 'E', 'F', 'G', 'H']

function addOption() {
  if (form.options.length >= 8) return
  form.options.push({ key: LETTERS[form.options.length], content: '', correct: false })
}

function removeOption(i) {
  form.options.splice(i, 1)
  form.options.forEach((o, idx) => (o.key = LETTERS[idx]))
}

function onCorrectChange(target) {
  if (form.type === 'SINGLE') {
    form.options.forEach((o) => (o.correct = o === target))
  }
}

function reset() {
  form.type = 'SINGLE'
  form.stem = ''
  form.options = [
    { key: 'A', content: '', correct: true },
    { key: 'B', content: '', correct: false },
    { key: 'C', content: '', correct: false },
    { key: 'D', content: '', correct: false }
  ]
  form.judgeAnswer = 'T'
  form.blanks = ['']
  form.reference = ''
  form.analysis = ''
  form.difficulty = 3
  form.score = 2
  form.kpIds = []
}

async function loadQuestion() {
  loading.value = true
  try {
    const q = await api.getQuestion(props.questionId)
    form.type = q.type
    form.stem = q.stem
    form.analysis = q.analysis || ''
    form.difficulty = q.difficulty || 3
    form.score = Number(q.score) || 2
    form.kpIds = q.kpIds || []
    const opts = q.options || []
    if (q.type === 'SINGLE' || q.type === 'MULTI') {
      form.options = opts.map((o) => ({ key: o.key, content: o.content, correct: !!o.correct }))
    }
    if (q.type === 'JUDGE') {
      form.judgeAnswer = (q.answer?.keys || ['T'])[0] || 'T'
    }
    if (q.type === 'BLANK') {
      const blanks = q.answer?.blanks || []
      form.blanks = blanks.length ? blanks.map((b) => (Array.isArray(b) ? b.join('|') : String(b))) : ['']
    }
    if (q.type === 'ESSAY') {
      form.reference = q.answer?.reference || ''
    }
  } catch (e) {
    ElMessage.error(e.message)
    visible.value = false
  } finally {
    loading.value = false
  }
}

function buildPayload() {
  if (!form.stem.trim()) throw new Error('题干不能为空')
  if (isChoice.value) {
    if (form.options.some((o) => !o.content.trim())) throw new Error('选项内容不能为空')
    const correct = form.options.filter((o) => o.correct).length
    if (form.type === 'SINGLE' && correct !== 1) throw new Error('单选题必须有一个正确答案')
    if (form.type === 'MULTI' && correct < 2) throw new Error('多选题至少两个正确答案')
  }
  if (form.type === 'BLANK' && form.blanks.some((b) => !b.trim())) throw new Error('填空答案不能为空')
  if (form.type === 'ESSAY' && !form.reference.trim()) throw new Error('简答题需要参考答案')

  const payload = {
    type: form.type,
    stem: form.stem,
    analysis: form.analysis,
    difficulty: form.difficulty,
    score: form.score,
    kpIds: form.kpIds
  }
  if (isChoice.value) {
    payload.options = form.options.map((o) => ({ key: o.key, content: o.content, correct: !!o.correct }))
    payload.answer = { keys: form.options.filter((o) => o.correct).map((o) => o.key) }
  } else if (form.type === 'JUDGE') {
    payload.answer = { keys: [form.judgeAnswer] }
  } else if (form.type === 'BLANK') {
    payload.answer = { blanks: form.blanks.map((b) => b.split('|').map((x) => x.trim()).filter(Boolean)) }
  } else {
    payload.answer = { reference: form.reference }
  }
  return payload
}

async function submit() {
  let payload
  try {
    payload = buildPayload()
  } catch (e) {
    ElMessage.warning(e.message)
    return
  }
  saving.value = true
  try {
    if (props.questionId) {
      await api.updateQuestion(props.questionId, payload)
      ElMessage.success('已保存')
    } else {
      await api.createQuestion(props.bankId, payload)
      ElMessage.success('已添加')
    }
    visible.value = false
    emit('saved')
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

watch(
  () => [props.modelValue, props.questionId],
  ([open, id]) => {
    if (open) {
      if (id) loadQuestion()
      else reset()
    }
  },
  { immediate: true }
)
</script>

<style scoped>
.options, .blanks { width: 100%; }
.opt-row { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; }
.hint { font-size: 12px; color: #8c9a8e; }
</style>
