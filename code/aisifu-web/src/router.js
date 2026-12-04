import { createRouter, createWebHashHistory } from 'vue-router'
import { getToken } from './api'

const routes = [
  { path: '/login', component: () => import('./views/Login.vue'), meta: { public: true } },
  {
    path: '/',
    component: () => import('./views/AppLayout.vue'),
    children: [
      { path: '', redirect: '/dashboard' },
      { path: 'dashboard', component: () => import('./views/Dashboard.vue') },
      { path: 'banks', component: () => import('./views/Banks.vue') },
      { path: 'import', redirect: '/banks?tab=import' },
      { path: 'transfer', component: () => import('./views/Transfer.vue') },
      { path: 'admin', component: () => import('./views/Admin.vue') },
      { path: 'banks/:id', component: () => import('./views/BankDetail.vue') },
      { path: 'practice', component: () => import('./views/PracticeSetup.vue') },
      { path: 'history', component: () => import('./views/History.vue') },
      { path: 'status', component: () => import('./views/LearningStatus.vue') },
      { path: 'ai', component: () => import('./views/AiCenter.vue') },
      { path: 'reports', component: () => import('./views/Reports.vue') },
      { path: 'ai/report/:id', component: () => import('./views/Report.vue') },
      { path: 'session/:id', component: () => import('./views/Session.vue') },
      { path: 'result/:id', component: () => import('./views/Result.vue') },
      { path: 'wrong', component: () => import('./views/Wrong.vue') },
      { path: 'feedback', component: () => import('./views/MyFeedback.vue') }
    ]
  }
]

const router = createRouter({ history: createWebHashHistory(), routes })

router.beforeEach((to) => {
  if (!to.meta.public && !getToken()) return '/login'
  if (to.path === '/login' && getToken()) return '/dashboard'
  return true
})

export default router
