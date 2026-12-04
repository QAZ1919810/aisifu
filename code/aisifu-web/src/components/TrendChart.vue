<template>
  <EChart :option="option" height="280px" />
</template>

<script setup>
import { computed } from 'vue'
import * as echarts from 'echarts/core'
import { BarChart, LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import EChart from './EChart.vue'

echarts.use([BarChart, LineChart, GridComponent, LegendComponent, TooltipComponent])

const props = defineProps({
  items: { type: Array, default: () => [] }
})

const option = computed(() => {
  const labels = props.items.map((i) => i.label || i.date)
  const questions = props.items.map((i) => i.questions || 0)
  const accuracy = props.items.map((i) => (i.accuracy == null ? null : Number(i.accuracy)))

  return {
    grid: { left: 42, right: 52, top: 46, bottom: 26 },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params) => {
        const idx = params[0]?.dataIndex ?? 0
        const it = props.items[idx] || {}
        const acc = it.accuracy == null ? '无作答' : `${Number(it.accuracy).toFixed(1)}%`
        return `<div style="font-size:12px">
          <div style="margin-bottom:4px"><b>${it.date || ''}</b></div>
          <div>作答 ${it.questions || 0} 题</div>
          <div>正确率 ${acc}</div>
        </div>`
      }
    },
    legend: {
      data: ['题量（柱）', '正确率（线）'],
      left: 0,
      top: 4,
      itemWidth: 10,
      itemHeight: 10,
      textStyle: { fontSize: 11, color: '#6b7a6d' }
    },
    xAxis: {
      type: 'category',
      data: labels,
      axisTick: { show: false },
      axisLine: { lineStyle: { color: '#e2e9e1' } },
      axisLabel: { color: '#7d8b7f', fontSize: 11 }
    },
    yAxis: [
      {
        type: 'value',
        splitLine: { lineStyle: { color: '#f1f5ee' } },
        axisLabel: { color: '#7d8b7f', fontSize: 11 }
      },
      {
        type: 'value',
        min: 0,
        max: 100,
        splitLine: { show: false },
        axisLabel: { color: '#7d8b7f', fontSize: 11, formatter: '{value}%' }
      }
    ],
    series: [
      {
        name: '题量（柱）',
        type: 'bar',
        data: questions,
        barMaxWidth: 16,
        itemStyle: { color: '#cfdff0', borderRadius: [3, 3, 0, 0] }
      },
      {
        name: '正确率（线）',
        type: 'line',
        yAxisIndex: 1,
        data: accuracy,
        smooth: true,
        connectNulls: true,
        symbolSize: 5,
        lineStyle: { color: '#246b54', width: 2 },
        itemStyle: { color: '#246b54' },
        areaStyle: { color: 'rgba(24,95,165,0.08)' }
      }
    ]
  }
})
</script>
