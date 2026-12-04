const BASE = '/api'

export function getToken() {
  return localStorage.getItem('aisifu_token') || ''
}

export function setToken(token) {
  if (token) localStorage.setItem('aisifu_token', token)
  else localStorage.removeItem('aisifu_token')
}

async function request(path, options = {}) {
  const headers = { 'Content-Type': 'application/json', ...(options.headers || {}) }
  const token = getToken()
  if (token) headers.Authorization = 'Bearer ' + token

  let res
  try {
    res = await fetch(BASE + path, { ...options, headers })
  } catch (e) {
    throw new Error('网络异常，请确认后端已启动')
  }
  const json = await res.json().catch(() => ({ code: 500, msg: '返回格式错误' }))
  if (json.code === 401) {
    setToken('')
    if (!location.hash.includes('/login')) location.hash = '#/login'
    throw new Error(json.msg || '请重新登录')
  }
  if (json.code !== 0) throw new Error(json.msg || '请求失败')
  return json.data
}

export const api = {
  login: (username, password) =>
    request('/auth/login', { method: 'POST', body: JSON.stringify({ username, password }) }),
  register: (username, password, nickname, inviteCode) =>
    request('/auth/register', { method: 'POST', body: JSON.stringify({ username, password, nickname, inviteCode }) }),
  me: () => request('/auth/me'),

  banks: () => request('/banks'),
  createBank: (payload) => request('/banks', { method: 'POST', body: JSON.stringify(payload) }),
  updateBank: (id, payload) => request(`/banks/${id}`, { method: 'PUT', body: JSON.stringify(payload) }),
  deleteBank: (id) => request(`/banks/${id}`, { method: 'DELETE' }),
  createKp: (bankId, payload) => request(`/banks/${bankId}/kps`, { method: 'POST', body: JSON.stringify(payload) }),
  createQuestion: (bankId, payload) => request(`/banks/${bankId}/questions`, { method: 'POST', body: JSON.stringify(payload) }),
  getQuestion: (id) => request(`/questions/${id}`),
  updateQuestion: (id, payload) => request(`/questions/${id}`, { method: 'PUT', body: JSON.stringify(payload) }),
  deleteQuestion: (id) => request(`/questions/${id}`, { method: 'DELETE' }),
  bankDetail: (id) => request(`/banks/${id}`),
  bankQuestions: (id, kpId, page = 1, size = 20) =>
    request(`/banks/${id}/questions?page=${page}&size=${size}${kpId ? '&kpId=' + kpId : ''}`),
  downloadBank: (id) => request(`/banks/${id}/download`, { method: 'POST' }),
  loadBank: (id) => request(`/banks/${id}/load`, { method: 'POST' }),
  unloadBank: (id) => request(`/banks/${id}/load`, { method: 'DELETE' }),
  loadedBanks: () => request('/banks/loaded'),

  createSession: (payload) => request('/sessions', { method: 'POST', body: JSON.stringify(payload) }),
  history: (status = 'ALL', page = 1, size = 10) =>
    request(`/sessions?status=${status}&page=${page}&size=${size}`),
  session: (id) => request(`/sessions/${id}`),
  saveAnswer: (id, payload) => request(`/sessions/${id}/answers`, { method: 'POST', body: JSON.stringify(payload) }),
  markQuestion: (sessionId, questionId, marked) =>
    request(`/sessions/${sessionId}/questions/${questionId}/mark`, {
      method: 'PUT',
      body: JSON.stringify({ marked })
    }),
  submit: (id) => request(`/sessions/${id}/submit`, { method: 'POST' }),
  result: (id) => request(`/sessions/${id}/result`),
  selfEval: (id, payload) => request(`/sessions/${id}/self-eval`, { method: 'POST', body: JSON.stringify(payload) }),
  appealGrade: (payload) => request('/appeals', { method: 'POST', body: JSON.stringify(payload) }),
  myAppeals: () => request('/appeals/mine'),
  aiGrade: (sessionId, questionId) =>
    request('/ai/grade', { method: 'POST', body: JSON.stringify({ sessionId, questionId }) }),
  aiGenerateQuestions: (payload) =>
    request('/ai/questions/generate', { method: 'POST', body: JSON.stringify(payload) }),
  aiGradeLatest: (sessionId, questionId) =>
    request(`/ai/grade/latest?sessionId=${sessionId}&questionId=${questionId}`),

  adminOverview: () => request('/admin/overview'),
  adminUsers: (keyword, page = 1, size = 20) =>
    request(`/admin/users?page=${page}&size=${size}${keyword ? '&keyword=' + encodeURIComponent(keyword) : ''}`),
  adminSetUserStatus: (id, enabled) =>
    request(`/admin/users/${id}/status`, { method: 'PUT', body: JSON.stringify({ enabled }) }),
  adminTemplates: () => request('/admin/templates'),
  adminCreateTemplate: (payload) =>
    request('/admin/templates', { method: 'POST', body: JSON.stringify(payload) }),
  adminUpdateTemplate: (id, payload) =>
    request(`/admin/templates/${id}`, { method: 'PUT', body: JSON.stringify(payload) }),
  adminDeleteTemplate: (id) => request(`/admin/templates/${id}`, { method: 'DELETE' }),
  adminSessions: (page = 1, size = 20) => request(`/admin/sessions?page=${page}&size=${size}`),
  adminReports: (status = 'ALL', page = 1, size = 20) =>
    request(`/admin/reports?status=${status}&page=${page}&size=${size}`),
  adminHandleReport: (id, payload) =>
    request(`/admin/reports/${id}`, { method: 'PUT', body: JSON.stringify(payload) }),
  adminAppeals: (status = 'ALL', page = 1, size = 20) =>
    request(`/admin/appeals?status=${status}&page=${page}&size=${size}`),
  adminHandleAppeal: (id, payload) =>
    request(`/admin/appeals/${id}`, { method: 'PUT', body: JSON.stringify(payload) }),

  exportBundle: (bankId) =>
    request('/bundles/export', { method: 'POST', body: JSON.stringify({ bankId }) }),
  inspectBundle: async (file) => {
    const fd = new FormData()
    fd.append('file', file)
    const res = await fetch('/api/bundles/inspect', {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + getToken() },
      body: fd
    })
    const json = await res.json().catch(() => ({ code: 500, msg: '返回格式错误' }))
    if (json.code !== 0) throw new Error(json.msg || '校验失败')
    return json.data
  },
  importBundle: (importId, allowDuplicate) =>
    request('/bundles/import', { method: 'POST', body: JSON.stringify({ importId, allowDuplicate }) }),

  /** 带鉴权下载二进制文件 */
  downloadBundle: async (exportId, fileName) => {
    const res = await fetch('/api/bundles/' + exportId + '/download', {
      headers: { Authorization: 'Bearer ' + getToken() }
    })
    if (!res.ok) throw new Error('下载失败，请重新导出')
    const blob = await res.blob()
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = fileName || 'bundle.zip'
    document.body.appendChild(a)
    a.click()
    a.remove()
    URL.revokeObjectURL(url)
  },

  importHistory: () => request('/imports'),
  importPreview: (id) => request(`/imports/${id}`),
  importSaveRows: (id, rows) =>
    request(`/imports/${id}/rows`, { method: 'PUT', body: JSON.stringify({ rows }) }),
  importCommit: (id, payload) =>
    request(`/imports/${id}/commit`, { method: 'POST', body: JSON.stringify(payload) }),

  /** 上传题库文件（multipart，不能走 JSON 封装） */
  uploadImport: async (bankId, file) => {
    const fd = new FormData()
    fd.append('bankId', bankId)
    fd.append('file', file)
    const res = await fetch('/api/imports?bankId=' + bankId, {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + getToken() },
      body: fd
    })
    const json = await res.json().catch(() => ({ code: 500, msg: '返回格式错误' }))
    if (json.code !== 0) throw new Error(json.msg || '上传失败')
    return json.data
  },

  wrongBook: () => request('/wrongbook'),
  wrongSummary: () => request('/wrongbook/summary'),
  markWrongMastered: (id) => request(`/wrongbook/${id}/mastered`, { method: 'PUT' }),
  removeWrong: (id) => request(`/wrongbook/${id}`, { method: 'DELETE' }),
  reportQuestion: (payload) =>
    request('/feedback/questions', { method: 'POST', body: JSON.stringify(payload) }),
  myReports: () => request('/feedback/mine'),
  stats: () => request('/stats'),
  learningStatus: (range, bankId) =>
    request(`/learning/status?range=${range}${bankId ? '&bankId=' + bankId : ''}`),

  aiCurrent: () => request('/ai/keys/current'),
  aiSaveKey: (payload) => request('/ai/keys', { method: 'POST', body: JSON.stringify(payload) }),
  aiTestRaw: (payload) => request('/ai/keys/test-raw', { method: 'POST', body: JSON.stringify(payload) }),
  aiTestKey: () => request('/ai/keys/test', { method: 'POST' }),
  aiDeleteKey: () => request('/ai/keys', { method: 'DELETE' }),
  aiConsent: () => request('/ai/consent'),
  aiSetConsent: (allow) => request('/ai/consent', { method: 'PUT', body: JSON.stringify({ allow }) }),
  aiGenerateReport: (bankId) => request('/ai/reports/generate', { method: 'POST', body: JSON.stringify({ bankId: bankId || null }) }),
  aiReports: (page = 1, size = 10) => request(`/ai/reports?page=${page}&size=${size}`),
  aiDeleteReport: (id) => request(`/ai/reports/${id}`, { method: 'DELETE' }),
  aiReport: (id) => request(`/ai/reports/${id}`),
  aiLatestReport: () => request('/ai/reports/latest')
}
