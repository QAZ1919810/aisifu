import { defineStore } from 'pinia'
import { api, setToken, getToken } from './api'

export const useUserStore = defineStore('user', {
  state: () => ({
    user: null,
    loaded: false,
    aiReady: false,
    aiMeta: null
  }),
  getters: {
    isLogin: (s) => !!s.user && !!getToken()
  },
  actions: {
    async login(username, password) {
      const data = await api.login(username, password)
      setToken(data.token)
      this.user = data.user
      this.loaded = true
      return data
    },
    async register(username, password, nickname, inviteCode) {
      const data = await api.register(username, password, nickname, inviteCode)
      setToken(data.token)
      this.user = data.user
      this.loaded = true
      return data
    },
    async fetchMe() {
      if (!getToken()) {
        this.loaded = true
        return null
      }
      this.user = await api.me()
      this.loaded = true
      return this.user
    },
    /** AI 是否可用只看有没有配 Key，不再和"模式"绑定 */
    async fetchAi() {
      try {
        const k = await api.aiCurrent()
        this.aiMeta = k
        this.aiReady = !!k?.configured
      } catch (e) {
        this.aiReady = false
      }
      return this.aiReady
    },
    logout() {
      setToken('')
      this.user = null
    }
  }
})
