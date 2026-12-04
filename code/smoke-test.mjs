const BASE = 'http://127.0.0.1:8080/api';
let token = '';

async function call(path, opts = {}) {
  const res = await fetch(BASE + path, {
    ...opts,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: 'Bearer ' + token } : {}),
      ...(opts.headers || {})
    }
  });
  const json = await res.json();
  if (json.code !== 0) {
    throw new Error(`${path} -> [${json.code}] ${json.msg}`);
  }
  return json.data;
}

function ok(label, detail) {
  console.log(`  ✓ ${label}${detail ? ' — ' + detail : ''}`);
}

const steps = [];
async function step(name, fn) {
  try {
    const r = await fn();
    steps.push({ name, ok: true });
    return r;
  } catch (e) {
    steps.push({ name, ok: false, err: e.message });
    console.log(`  ✗ ${name} — ${e.message}`);
    throw e;
  }
}

(async () => {
  console.log('== 埃思辅 接口冒烟测试 ==');

  const login = await step('登录 demo/123456', () => call('/auth/login', {
    method: 'POST', body: JSON.stringify({ username: 'demo', password: '123456' })
  }));
  token = login.token;
  ok('登录', `用户 ${login.user.nickname}，模式 ${login.user.mode}`);

  const banks = await step('题库列表', () => call('/banks'));
  ok('模板题库', banks.templates.map(b => `${b.name}(${b.questionCount}题)`).join('、'));
  ok('我的题库', banks.mine.length ? banks.mine.map(b => b.name).join('、') : '（空）');

  let mine = banks.mine[0];
  if (!mine) {
    const dl = await step('下载模板题库', () => call('/banks/1/download', { method: 'POST' }));
    ok('下载成功', `新题库 ID=${dl.bankId}`);
    const again = await call('/banks');
    mine = again.mine[0];
  } else {
    ok('已有题库，跳过下载');
  }

  const detail = await step('题库详情', () => call(`/banks/${mine.id}`));
  ok('知识点树', `${detail.kpTree.length} 个根节点，共 ${detail.questionCount} 题`);

  await step('加载到刷题区', () => call(`/banks/${mine.id}/load`, { method: 'POST' }));
  ok('加载');

  const created = await step('组卷（目标 8 题）', () => call('/sessions', {
    method: 'POST',
    body: JSON.stringify({ bankId: mine.id, scopeType: 'ALL', targetUnit: 'QUESTION', targetCount: 8, practiceType: 'PRACTICE' })
  }));
  ok('会话创建', `ID=${created.sessionId}，目标 ${created.targetCount}，实际 ${created.actualCount}，组数 ${created.groupCount}`);
  if (created.notice) ok('整组保留提示', created.notice);

  const session = await step('拉取会话题目', () => call(`/sessions/${created.sessionId}`));
  ok('题目数', String(session.questions.length));

  const groupQuestion = session.questions.find(q => q.groupId);
  if (groupQuestion) ok('题组材料', `第 ${groupQuestion.sortNo} 题带材料：${(groupQuestion.material || '').slice(0, 20)}...`);
  else console.log('  ! 本次未抽到题组');

  let answered = 0;
  for (const q of session.questions) {
    let answer = null;
    if (q.type === 'SINGLE' || q.type === 'JUDGE' || q.type === 'MULTI') {
      answer = { keys: [q.options[0]?.key || 'A'] };
    } else if (q.type === 'BLANK') {
      answer = { texts: ['final'] };
    }
    if (!answer) continue;
    const r = await call(`/sessions/${created.sessionId}/answers`, {
      method: 'POST',
      body: JSON.stringify({ questionId: q.questionId, answer, timeSpentSec: 25, pauseSec: 0, wallSec: 30 })
    });
    answered++;
    if (answered <= 2) ok(`作答第 ${q.sortNo} 题`, `判定 ${r.isCorrect ? '正确' : '错误'}，得 ${r.score} 分`);
  }
  ok('已作答', `${answered} / ${session.questions.length} 题`);

  const sub = await step('交卷', () => call(`/sessions/${created.sessionId}/submit`, { method: 'POST' }));
  ok('成绩', `${sub.scoreGot} / ${sub.scoreTotal}，答对 ${sub.correctCount}/${sub.actualCount}，用时 ${sub.durationSec}s`);

  const result = await step('成绩单', () => call(`/sessions/${created.sessionId}/result`));
  ok('逐题明细', `${result.rows.length} 条，平均 ${result.avgSec}s/题`);

  const wrong = await step('错题本', () => call('/wrongbook'));
  ok('错题条数', String(wrong.length));
  if (wrong[0]) ok('首条错题', `${wrong[0].type} · 错 ${wrong[0].wrongCount} 次 · ${wrong[0].bankName}`);

  const stats = await step('统计概览', () => call('/stats'));
  ok('统计', `练习 ${stats.sessionCount} 次，作答 ${stats.answerCount} 题，正确率 ${stats.correctRate}%，错题 ${stats.wrongCount}`);

  console.log('\n== 全部通过 ==');
})().catch(() => {
  console.log('\n== 有步骤失败 ==');
  process.exit(1);
});
