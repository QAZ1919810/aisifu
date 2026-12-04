import { onBeforeUnmount, ref } from 'vue'

/**
 * 作答计时器：只管时间，不管界面。
 * - totalSec：本场有效作答秒数（暂停时不计）
 * - pauseSec：累计暂停秒数
 * - onActiveSecond：每秒有效计时时回调，用于把时间记到当前题目上
 *
 * 换位置、换样式、加"剩余时间"都不需要动这里。
 */
export function useTimer(onActiveSecond) {
  const totalSec = ref(0)
  const pauseSec = ref(0)
  const paused = ref(false)
  let handle = null

  function start() {
    if (handle) return
    handle = setInterval(() => {
      if (paused.value) {
        pauseSec.value++
        return
      }
      totalSec.value++
      if (typeof onActiveSecond === 'function') onActiveSecond()
    }, 1000)
  }

  function stop() {
    if (handle) {
      clearInterval(handle)
      handle = null
    }
  }

  function setPaused(v) {
    paused.value = !!v
  }

  function togglePause() {
    paused.value = !paused.value
    return paused.value
  }

  onBeforeUnmount(stop)

  return { totalSec, pauseSec, paused, start, stop, setPaused, togglePause }
}

export function fmtClock(sec) {
  const s = Math.max(0, Number(sec) || 0)
  const m = String(Math.floor(s / 60)).padStart(2, '0')
  return `${m}:${String(s % 60).padStart(2, '0')}`
}
