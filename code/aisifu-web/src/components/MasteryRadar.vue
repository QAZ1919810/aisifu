<template>
  <div class="radar-wrap">
    <div v-show="items.length >= 3" ref="chartEl" class="chart" />

    <div v-if="items.length < 3" class="fallback">
      <div class="muted small">
        有数据的知识点只有 {{ items.length }} 个，画雷达图意义不大（至少要 3 个）。先多刷几道不同的知识点。
      </div>
      <div v-for="it in items" :key="it.name" class="fb-row">
        <span class="fb-name">{{ it.name }}</span>
        <div class="fb-bar"><div class="fb-fill" :style="{ width: Math.max(2, it.p) + '%' }" /></div>
        <span class="fb-val">{{ Number(it.p).toFixed(1) }}%</span>
      </div>
    </div>

    <div v-if="items.length >= 3" class="radar-foot">
      <span class="muted small">
        轴上限 100 分；只画"有数据"的知识点
        <template v-if="untestedCount">，另有 {{ untestedCount }} 个未测</template>
        <template v-if="hidden">；已省略 {{ hidden }} 个（显示最薄弱的 {{ items.length }} 个）</template>
      </span>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
import { RadarChart } from 'echarts/charts'
import { TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([RadarChart, TooltipComponent, CanvasRenderer])

const props = defineProps({
  items: { type: Array, default: () => [] },
  hidden: { type: Number, default: 0 },
  untestedCount: { type: Number, default: 0 }
})

const chartEl = ref(null)
let chart = null

function short(name, max = 8) {
  if (!name) return ''
  const s = String(name)
  return s.length > max ? s.slice(0, max) + '…' : s
}

function render() {
  if (!chartEl.value || props.items.length < 3) return
  if (!chart) {
    chart = echarts.init(chartEl.value, null, { devicePixelRatio: 2 })
  }
  const names = props.items.map((i) => short(i.name))
  chart.setOption(
    {
      tooltip: {
        trigger: 'item',
        formatter: () => {
          const rows = props.items
            .map(
              (i) =>
                `<div style="display:flex;justify-content:space-between;gap:16px">
                   <span>${i.name}</span>
                   <b>${Number(i.p).toFixed(1)}%</b>
                 </div>
                 <div style="color:#7d8b7f;font-size:11px">${i.answered || 0} 题</div>`
            )
            .join('')
          return `<div style="font-size:12px">${rows}</div>`
        }
      },
      radar: {
        center: ['50%', '52%'],
        radius: '72%',
        splitNumber: 4,
        axisName: { color: '#6b7a6d', fontSize: 12 },
        splitLine: { lineStyle: { color: '#e4ebe2' } },
        splitArea: { areaStyle: { color: ['#fbfdfa', '#f5f7f4'] } },
        axisLine: { lineStyle: { color: '#e4ebe2' } },
        indicator: names.map((n) => ({ name: n, max: 100 }))
      },
      series: [
        {
          type: 'radar',
          symbolSize: 5,
          lineStyle: { color: '#246b54', width: 2 },
          itemStyle: { color: '#246b54' },
          areaStyle: { color: 'rgba(24,95,165,0.16)' },
          data: [
            {
              value: props.items.map((i) => Number(Number(i.p).toFixed(1))),
              name: '掌握度'
            }
          ]
        }
      ]
    },
    true
  )
}

function onResize() {
  chart?.resize()
}

onMounted(async () => {
  await nextTick()
  render()
  window.addEventListener('resize', onResize)
})

watch(
  () => props.items,
  async () => {
    await nextTick()
    render()
  },
  { deep: true }
)

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  chart?.dispose()
  chart = null
})
</script>

<style scoped>
.radar-wrap { width: 100%; }
.chart { width: 100%; height: 320px; }
.radar-foot { margin-top: 4px; }
.fallback { padding: 8px 0; }
.fb-row { display: flex; align-items: center; gap: 10px; margin-top: 10px; }
.fb-name { width: 120px; font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.fb-bar { flex: 1; height: 8px; background: #f1f5ee; border-radius: 4px; overflow: hidden; }
.fb-fill { height: 100%; background: #246b54; border-radius: 4px; }
.fb-val { width: 56px; text-align: right; font-size: 13px; color: #246b54; }
</style>
