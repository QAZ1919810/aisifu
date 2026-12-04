<template>
  <el-dialog
    v-model="open"
    title="这道题有问题？"
    width="540px"
    :close-on-click-modal="false"
    @closed="reset"
  >
    <div v-if="stem" class="quote">{{ shorten(stem, 90) }}</div>

    <el-form label-width="76px" label-position="left" style="margin-top: 14px">
      <el-form-item label="问题类型">
        <el-select v-model="form.category" style="width: 100%">
          <el-option
            v-for="(label, key) in REPORT_CATEGORIES"
            :key="key"
            :label="label"
            :value="key"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="具体说明">
        <el-input
          v-model="form.detail"
          type="textarea"
          :rows="4"
          maxlength="500"
          show-word-limit
          :placeholder="placeholder"
        />
      </el-form-item>
    </el-form>

    <div class="tip">
      提交后会进入管理员待处理列表；处理结果可在「我的反馈」查看。同一道题重复提交会合并为补充说明。
    </div>

    <template #footer>
      <el-button @click="open = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">提交报错</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api'
import { REPORT_CATEGORIES } from '../constants'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  questionId: { type: [Number, String], default: null },
  sessionId: { type: [Number, String], default: null },
  stem: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue', 'submitted'])

const open = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

const form = reactive({ category: 'WRONG_ANSWER', detail: '' })
const saving = ref(false)

const placeholder = computed(() =>
  form.category === 'WRONG_ANSWER'
    ? '例如：正确答案应该是 B，解析里写成了 C'
    : form.category === 'STEM_ERROR'
      ? '例如：选项 C 少了一个「不」字，题意变了'
      : '简单描述你发现的问题即可'
)

function shorten(s, n) {
  return s.length > n ? s.slice(0, n) + '…' : s
}

function reset() {
  form.category = 'WRONG_ANSWER'
  form.detail = ''
}

async function submit() {
  if (!props.questionId) {
    ElMessage.warning('没有定位到题目，请刷新后重试')
    return
  }
  if (form.category === 'OTHER' && !form.detail.trim()) {
    ElMessage.warning('选「其他问题」时请补一句说明')
    return
  }
  saving.value = true
  try {
    const r = await api.reportQuestion({
      questionId: props.questionId,
      sessionId: props.sessionId || undefined,
      category: form.category,
      detail: form.detail.trim()
    })
    ElMessage.success(r.duplicate ? '已补充说明，管理员会一起处理' : '已提交，谢谢你的反馈')
    emit('submitted', r)
    open.value = false
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.quote {
  background: #f5f7f4;
  border-left: 3px solid #a4b0a3;
  padding: 10px 12px;
  border-radius: 6px;
  font-size: 13px;
  line-height: 1.7;
  color: #3d4f45;
}
.tip { font-size: 12px; color: #8c9a8e; line-height: 1.7; margin-top: 4px; }
</style>
