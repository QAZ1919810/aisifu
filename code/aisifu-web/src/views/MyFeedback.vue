<template>
  <div v-loading="loading">
    <h2 class="page-title">我的反馈</h2>
    <p class="page-sub">题目报错与评分申诉的处理进度。同一道题/同一次作答重复提交会合并成一条。</p>

    <el-tabs v-model="tab">
      <!-- ========== 题目反馈 ========== -->
      <el-tab-pane label="题目反馈" name="report">
        <el-empty v-if="!loading && !list.length" description="还没有提交过题目反馈">
          <el-button type="primary" @click="$router.push('/practice')">去刷题</el-button>
        </el-empty>

        <div v-for="r in list" :key="r.id" class="card item">
          <div class="head">
            <el-tag size="small" effect="plain">{{ categoryName(r.category) }}</el-tag>
            <el-tag size="small" :type="reportStatusType(r.status)" effect="plain">
              {{ reportStatusName(r.status) }}
            </el-tag>
            <span class="muted">{{ r.bankName }}</span>
            <span class="muted" style="margin-left: auto">{{ fmt(r.createdAt) }}</span>
          </div>

          <div class="stem">{{ r.questionStem }}</div>
          <div v-if="r.detail" class="detail">我的说明：{{ r.detail }}</div>

          <div v-if="r.adminNote" class="reply">
            <span class="reply-label">管理员回复</span>
            {{ r.adminNote }}
          </div>
          <div v-else-if="r.status === 'OPEN'" class="muted small waiting">已收到，等待处理中</div>
        </div>
      </el-tab-pane>

      <!-- ========== 评分申诉 ========== -->
      <el-tab-pane label="评分申诉" name="appeal">
        <el-empty v-if="!loading && !appeals.length" description="还没有提交过评分申诉">
          <el-button type="primary" @click="$router.push('/history')">去成绩单看看</el-button>
        </el-empty>

        <div v-for="a in appeals" :key="a.id" class="card item">
          <div class="head">
            <el-tag size="small" :type="appealStatusType(a.status)" effect="plain">
              {{ appealStatusName(a.status) }}
            </el-tag>
            <span class="muted">{{ a.bankName }}</span>
            <span class="muted" style="margin-left: auto">{{ fmt(a.createdAt) }}</span>
          </div>

          <div class="stem">{{ a.questionStem }}</div>

          <div class="score-line">
            <span>申诉时 <b>{{ trim(a.scoreBefore) }}</b> / {{ trim(a.scoreMax) }} 分</span>
            <template v-if="a.status === 'ADJUSTED'">
              <span class="arrow">→</span>
              <span class="new-score">复核后 {{ trim(a.scoreAfter) }} 分</span>
            </template>
            <span v-else-if="a.status === 'UPHELD'" class="muted">维持原判</span>
            <span v-else-if="a.status === 'REJECTED'" class="muted">申诉驳回</span>
            <el-link
              type="primary"
              :underline="false"
              class="to-result"
              @click="$router.push('/result/' + a.sessionId)"
            >
              查看成绩单
            </el-link>
          </div>

          <div v-if="a.reason" class="detail">我的说明：{{ a.reason }}</div>

          <div v-if="a.adminNote" class="reply">
            <span class="reply-label">复核说明</span>
            {{ a.adminNote }}
          </div>
          <div v-else-if="a.status === 'OPEN'" class="muted small waiting">已提交，等待管理员复核</div>
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api'
import {
  categoryName,
  reportStatusName,
  reportStatusType,
  appealStatusName,
  appealStatusType
} from '../constants'

const loading = ref(false)
const tab = ref('report')
const list = ref([])
const appeals = ref([])

function fmt(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 16)
}

function trim(v) {
  if (v === null || v === undefined) return '0'
  return String(Number(v)).replace(/\.0$/, '')
}

onMounted(async () => {
  loading.value = true
  try {
    const [reports, appealRows] = await Promise.all([api.myReports(), api.myAppeals()])
    list.value = reports
    appeals.value = appealRows
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.item { margin-bottom: 14px; }
.head { display: flex; align-items: center; gap: 10px; margin-bottom: 10px; }
.stem { font-size: 14px; line-height: 1.8; color: #25382f; }
.detail { font-size: 13px; color: #6b7a6d; margin-top: 8px; line-height: 1.7; }
.reply {
  margin-top: 10px;
  background: #eaf3ed;
  border-left: 3px solid #246b54;
  padding: 10px 12px;
  border-radius: 6px;
  font-size: 13px;
  line-height: 1.7;
  color: #25382f;
}
.reply-label { font-weight: 500; color: #246b54; margin-right: 6px; }
.waiting { margin-top: 8px; }

.score-line {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  font-size: 13px;
  color: #3d4f45;
}
.score-line b { color: #246b54; font-weight: 500; }
.arrow { color: #a4b0a3; }
.new-score { color: #2f7d5d; font-weight: 500; }
.to-result { margin-left: auto; font-size: 12px; }
</style>
