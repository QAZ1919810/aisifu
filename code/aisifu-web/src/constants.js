// 全局常量：题型、抽题范围、掌握状态、题量边界
// 新增题型或调整范围只改这里，页面不要各写一份

export const QUESTION_TYPES = {
  SINGLE: '单选',
  MULTI: '多选',
  JUDGE: '判断',
  BLANK: '填空',
  ESSAY: '简答'
}

export const SCOPE_TYPES = {
  ALL: '全库随机',
  KP: '按知识点',
  FAVORITE: '收藏',
  WRONG: '错题',
  REVIEW: '错题复做'
}

// 题目报错类型：新增类型必须同步后端 FeedbackService.CATEGORIES
export const REPORT_CATEGORIES = {
  WRONG_ANSWER: '答案有误',
  STEM_ERROR: '题干或选项有误',
  WRONG_KP: '知识点标错',
  ANALYSIS_BAD: '解析不清或有误',
  DUPLICATE: '重复题目',
  OTHER: '其他问题'
}

export const REPORT_STATUS = {
  OPEN: '待处理',
  ACCEPTED: '已采纳',
  REJECTED: '不采纳',
  FIXED: '已修正'
}

export const REPORT_STATUS_TYPE = {
  OPEN: 'warning',
  ACCEPTED: 'success',
  REJECTED: 'info',
  FIXED: 'success'
}

// 评分申诉状态：与后端 AppealService 的 action 值一致
export const APPEAL_STATUS = {
  OPEN: '待复核',
  UPHELD: '维持原判',
  ADJUSTED: '已调整分数',
  REJECTED: '已驳回'
}

export const APPEAL_STATUS_TYPE = {
  OPEN: 'warning',
  UPHELD: 'info',
  ADJUSTED: 'success',
  REJECTED: 'info'
}

// score_source：AUTO 规则判分 / SELF 自评 / AI 评分 / ADMIN 管理员复核
export const SCORE_SOURCE = {
  AUTO: '自动判分',
  SELF: '自评',
  AI: 'AI 评分',
  ADMIN: '管理员复核'
}

export const MASTERY = {
  UNMASTERED: '未掌握',
  REVIEWING: '复习中',
  MASTERED: '已掌握'
}

export const LIMITS = {
  countMin: 5,
  countMax: 100,
  countDefault: 20,
  groupMin: 1,
  groupMax: 20,
  groupDefault: 3,
  // 单题停留超过该秒数视为挂机，不计入平均用时（后端同值）
  idleThresholdSec: 1800
}

export const typeName = (t) => QUESTION_TYPES[t] || t
export const scopeName = (s) => SCOPE_TYPES[s] || s
export const masteryName = (m) => MASTERY[m] || m
export const categoryName = (c) => REPORT_CATEGORIES[c] || c
export const reportStatusName = (s) => REPORT_STATUS[s] || s
export const reportStatusType = (s) => REPORT_STATUS_TYPE[s] || 'info'
export const appealStatusName = (s) => APPEAL_STATUS[s] || s
export const appealStatusType = (s) => APPEAL_STATUS_TYPE[s] || 'info'
export const scoreSourceName = (s) => SCORE_SOURCE[s] || s || '待评分'
