<template>
  <EChart :option="option" height="280px" />
</template>

<script setup>
import { computed } from 'vue'
import * as echarts from 'echarts/core'
import { BarChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import EChart from './EChart.vue'
import { typeName } from '../constants'

echarts.use([BarChart, GridComponent, TooltipComponent])

const props = defineProps({
  items: { type: Array, default: () => [] }
})

function colorOf(accuracy, graded) {
  if (!graded) return '#a4b0a3'
  if (accuracy >= 85) return '#2f7d5d'
  if (accuracy >= 60) return '#246b54'
  return '#bf6a52'
}

const option = computed(() => {
  // 倒序：ECharts 的 category 轴从下往上排，倒过来让题量最多的在最上面
  const rows = [...props.items].reverse()
  const names = rows.map((r) => typeName(r.type))
  const data = rows.map((r) => ({
    value: r.accuracy == null ? 0 : Number(r.accuracy),
    itemStyle: { color: colorOf(Number(r.accuracy || 0), r.graded), borderRadius: [0, 4, 4, 0] }
  }))

  return {
    grid: { left: 48, right: 132, top: 8, bottom: 8 },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params) => {
        const idx = params[0]?.dataIndex ?? 0
        const it = rows[idx] || {}
        const acc = it.accuracy == null ? '待评分' : `${Number(it.accuracy).toFixed(1)}%`
        return `<div style="font-size:12px">
          <div style="margin-bottom:4px"><b>${typeName(it.type)}</b></div>
          <div>作答 ${it.total || 0} 题（已评分 ${it.graded || 0}）</div>
          <div>正确率 ${acc}</div>
        </div>`
      }
    },
    xAxis: {
      type: 'value',
      min: 0,
      max: 100,
      show: false
    },
    yAxis: {
      type: 'category',
      data: names,
      axisTick: { show: false },
      axisLine: { show: false },
      axisLabel: { color: '#6b7a6d', fontSize: 12 }
    },
    series: [
      {
        type: 'bar',
        data,
        barMaxWidth: 18,
        backgroundStyle: { color: '#f4f3ee', borderRadius: [0, 4, 4, 0] },
        showBackground: true,
        label: {
          show: true,
          position: 'right',
          fontSize: 11,
          color: '#6b7a6d',
          formatter: (p) => {
            const it = rows[p.dataIndex] || {}
            if (!it.graded) return `${it.total || 0} 题 · 待评分`
            const acc = `${Number(it.accuracy).toFixed(0)}%`
            // 有未评分的题时标出"已评/总数"，避免把"9 题 100%"误读成全部答对
            return it.graded < it.total
              ? `${it.graded}/${it.total} 题 · ${acc}`
              : `${it.total || 0} 题 · ${acc}`
          }
        }
      }
    ]
  }
})
</script>
