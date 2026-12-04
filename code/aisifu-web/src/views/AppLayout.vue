<template>
  <el-container class="layout">
    <el-aside width="212px" class="aside">
      <div class="brand">
        <div class="brand-mark">师</div>
        <div class="brand-text">
          <b>埃思辅</b>
          <span>AI 刷题</span>
        </div>
      </div>
      <el-menu :default-active="active" router class="menu">
        <el-menu-item index="/dashboard">工作台</el-menu-item>
        <el-menu-item index="/practice">开始刷题</el-menu-item>
        <el-menu-item index="/banks">题库</el-menu-item>
        <el-menu-item index="/history">练习记录</el-menu-item>
        <el-menu-item index="/transfer">学习包</el-menu-item>
        <el-menu-item index="/status">学习状况</el-menu-item>
        <el-menu-item index="/reports">学习报告</el-menu-item>
        <el-menu-item index="/wrong">错题本</el-menu-item>
        <el-menu-item index="/ai">AI 中心</el-menu-item>
        <el-menu-item v-if="isAdmin" index="/admin">管理后台</el-menu-item>
      </el-menu>
      <div class="aside-foot">
        <div class="aside-hint">一套题库 · 一套错题 · AI 按需启用</div>
      </div>
    </el-aside>

    <el-container>
      <el-header class="header">
        <div class="crumb">{{ crumb }}</div>        <div class="right">
          <el-dropdown @command="onCommand">
            <span class="user">
              {{ store.user?.nickname || '未登录' }} ▾
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="feedback">我的反馈</el-dropdown-item>
                <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>
      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../store'

const store = useUserStore()
const isAdmin = computed(() => {
  const r = String(store.user?.role || '').toUpperCase()
  return r === 'ADMIN' || r === 'SUPER_ADMIN'
})
const route = useRoute()
const router = useRouter()

const active = computed(() => '/' + (route.path.split('/')[1] || 'dashboard'))

const crumb = computed(() => {
  if (route.path.startsWith('/ai/report')) return '学习报告'
  const map = {
    dashboard: '工作台',
    banks: '题库',
    import: '导入题库',
    transfer: '学习包',
    practice: '开始刷题',
    history: '练习记录',
    status: '学习状况',
    reports: '学习报告',
    ai: 'AI 中心',
    admin: '管理后台',
    report: '学习报告',
    session: '作答中',
    result: '本次成绩',
    wrong: '错题本',
    feedback: '我的反馈'
  }
  return map[route.path.split('/')[1]] || '埃思辅'
})

onMounted(async () => {
  if (!store.user) await store.fetchMe()
  await store.fetchAi()
})

function onCommand(cmd) {
  if (cmd === 'feedback') {
    router.push('/feedback')
    return
  }
  if (cmd === 'logout') {
    store.logout()
    router.push('/login')
  }
}
</script>

<style scoped>
.layout { height: 100vh; }
.aside {
  background: #fbfcfa;
  border-right: 1px solid #e9efe6;
  display: flex;
  flex-direction: column;
  padding-top: 18px;
}
.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 18px 20px;
}
.brand-mark {
  width: 36px;
  height: 40px;
  border-radius: 12px;
  background: var(--brand);
  color: #fff;
  display: grid;
  place-items: center;
  font-size: 17px;
  font-weight: 600;
  letter-spacing: 0;
  box-shadow: 0 4px 10px rgba(36, 107, 84, 0.22);
}
.brand-text b {
  display: block;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 3px;
  color: var(--text);
  line-height: 1.3;
}
.brand-text span {
  display: block;
  font-size: 9px;
  letter-spacing: 2.4px;
  color: var(--text-faint);
  margin-top: 2px;
}
.menu { border-right: none; padding-top: 2px; }
.aside-foot { margin-top: auto; padding: 14px 18px 18px; }
.aside-hint { font-size: 10px; line-height: 1.8; color: var(--text-faint); letter-spacing: 0.2px; }
.header {
  background: #fff;
  border-bottom: 1px solid var(--border-soft);
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 62px;
  padding: 0 30px;
}
.crumb {
  font-size: 13px;
  letter-spacing: 1px;
  color: var(--text-faint);
}
.right { display: flex; align-items: center; gap: 16px; }
.user {
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  color: var(--text-body);
}
.main { padding: 28px 32px 48px; background: var(--bg); overflow-y: auto; }
</style>
