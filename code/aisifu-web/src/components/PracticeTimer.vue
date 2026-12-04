<template>
  <div class="timer">
    <span class="t-item">本题 <b>{{ fmtClock(questionSec) }}</b></span>
    <span class="t-sep">·</span>
    <span class="t-item">总 <b>{{ fmtClock(totalSec) }}</b></span>
    <template v-if="limitSec > 0">
      <span class="t-sep">·</span>
      <span class="t-item" :class="{ urgent: remaining <= 60 }">
        剩余 <b>{{ fmtClock(remaining) }}</b>
      </span>
    </template>
    <el-tooltip v-if="!canPause" content="考试模式不支持暂停" placement="bottom">
      <el-button size="small" disabled style="margin-left: 4px">暂停</el-button>
    </el-tooltip>
    <el-button v-else size="small" style="margin-left: 4px" @click="$emit('toggle')">
      {{ paused ? '继续' : '暂停' }}
    </el-button>
    <span v-if="paused" class="paused-tag">已暂停</span>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { fmtClock } from '../composables/useTimer'

const props = defineProps({
  questionSec: { type: Number, default: 0 },
  totalSec: { type: Number, default: 0 },
  limitSec: { type: Number, default: 0 },
  paused: { type: Boolean, default: false },
  canPause: { type: Boolean, default: true }
})
defineEmits(['toggle'])

const remaining = computed(() => Math.max(0, props.limitSec - props.totalSec))
</script>

<style scoped>
.timer {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
}
.t-item b {
  font-family: ui-monospace, Consolas, monospace;
  color: var(--brand, #246b54);
  font-size: 15px;
}
.t-sep { color: var(--text-faint, #a4b0a3); }
.t-item.urgent b { color: #bf6a52; }
.paused-tag { color: var(--warn, #b07b3a); font-size: 12px; }
</style>
