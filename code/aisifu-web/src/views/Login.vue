<template>
  <div class="login-wrap">
    <svg class="art" viewBox="0 0 1440 900" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
      <g fill="none" stroke="#246b54" stroke-linecap="round">
        <path d="M-80 716 C 240 556 420 776 720 656 S 1160 376 1520 426" stroke-width="1.4" opacity=".22" />
        <path d="M-80 766 C 240 606 430 826 730 706 S 1170 426 1530 476" stroke-width="1.2" opacity=".15" />
        <path d="M-80 816 C 250 656 440 876 740 756 S 1180 476 1540 526" stroke-width="1" opacity=".09" />
        <circle cx="1186" cy="168" r="118" stroke-width="1.2" opacity=".15" />
        <circle cx="1186" cy="168" r="178" stroke-width="1" opacity=".09" />
        <circle cx="1186" cy="168" r="240" stroke-width="1" opacity=".06" />
        <path d="M96 128 C 286 196 356 322 522 356" stroke-width="1" stroke-dasharray="4 9" opacity=".18" />
        <path d="M964 780 C 1072 668 1236 664 1364 552" stroke-width="1" stroke-dasharray="4 9" opacity=".14" />
        <path d="M-120 236 C 170 300 268 468 186 636" stroke-width="1" opacity=".1" />
        <path d="M-60 430 C 220 388 344 224 566 152" stroke-width="1" opacity=".07" />
      </g>
    </svg>

    <div class="brand">
      <div class="mark">师</div>
      <div class="logo">埃思辅</div>
      <p class="slogan">用刷题把知识学明白</p>
      <ul class="points">
        <li>题库可以是你自己的</li>
        <li>四种范围组卷，按题组抽题</li>
        <li>答完就知道下一步补哪里</li>
      </ul>
    </div>

    <div class="panel">
      <el-tabs v-model="tab">
        <el-tab-pane label="登录" name="login" />
        <el-tab-pane label="注册" name="register" />
      </el-tabs>

      <el-form @submit.prevent="submit" label-position="top">
        <el-form-item label="用户名">
          <el-input v-model="form.username" placeholder="请输入用户名" size="large" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password placeholder="请输入密码" size="large" />
        </el-form-item>
        <el-form-item v-if="tab === 'register'" label="昵称（可选）">
          <el-input v-model="form.nickname" placeholder="怎么称呼你" size="large" />
        </el-form-item>
        <el-form-item v-if="tab === 'register'" label="邀请码">
          <el-input v-model="form.inviteCode" placeholder="向管理员索取" size="large" />
        </el-form-item>
        <el-button type="primary" size="large" style="width: 100%" :loading="loading" @click="submit">
          {{ tab === 'login' ? '登 录' : '注 册 并 进 入' }}
        </el-button>
      </el-form>

      <div class="foot-note">
        本站为邀请制：没有账号请先向管理员索取邀请码，再切到上方「注册」创建。
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../store'

const router = useRouter()
const store = useUserStore()
const tab = ref('login')
const loading = ref(false)
const form = reactive({ username: '', password: '', nickname: '', inviteCode: '' })

async function submit() {
  if (!form.username || !form.password) {
    ElMessage.warning('请填写用户名和密码')
    return
  }
  if (tab.value === 'register' && !form.inviteCode.trim()) {
    ElMessage.warning('请填写邀请码')
    return
  }
  loading.value = true
  try {
    if (tab.value === 'login') {
      await store.login(form.username, form.password)
    } else {
      await store.register(form.username, form.password, form.nickname, form.inviteCode.trim())
    }
    ElMessage.success(tab.value === 'login' ? '欢迎回来' : '注册成功')
    router.push('/dashboard')
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-wrap {
  position: relative;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 80px;
  padding: 40px;
  background: linear-gradient(165deg, #f8fbf7 0%, #f2f7f1 55%, #e9f1e8 100%);
  overflow: hidden;
}
.art {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
  z-index: 0;
}
.brand, .panel { position: relative; z-index: 1; }
.brand { max-width: 360px; }
.mark {
  width: 44px;
  height: 48px;
  border-radius: 14px;
  background: var(--brand);
  color: #fff;
  display: grid;
  place-items: center;
  font-size: 21px;
  font-weight: 600;
  margin-bottom: 18px;
  box-shadow: 0 6px 16px rgba(36, 107, 84, 0.22);
}
.logo { font-size: 40px; font-weight: 600; letter-spacing: 2px; color: var(--brand); }
.slogan { color: #6b7a6d; font-size: 16px; margin: 8px 0 28px; }
.points { color: var(--muted); line-height: 2.1; padding-left: 20px; font-size: 14px; }
.points li::marker { color: #8fb6a1; }
.panel {
  width: 380px;
  background: #fff;
  border: 1px solid var(--border-soft);
  border-radius: 16px;
  padding: 30px 28px 26px;
  box-shadow: 0 10px 30px rgba(31, 58, 45, 0.06);
}
.foot-note {
  margin-top: 18px;
  font-size: 12px;
  line-height: 1.8;
  color: var(--text-faint);
  text-align: center;
}
@media (max-width: 860px) {
  .login-wrap { flex-direction: column; gap: 32px; }
  .brand { text-align: center; }
  .art { opacity: 0.7; }
}
</style>
