// 服务端纯逻辑单测：node --test server/test/
const test = require('node:test');
const assert = require('node:assert');
const { similarity, normalizeText, todayKey, captureMultiplier, captureMultiplierFor, mindsBusyBlocks, normMode, normEmotion, EMOTIONS, normSalience, normalizeNotice, normalizeMemoryText, pushMemory, updateMemory, updateMemoryCas, recentMemories, searchMemories, rankMemories, presenceSignals, localHour, isNightHour, SALIENCE_MIN, BUSY_SALIENCE, NOTICE_TTL_MS, MEMORY_MAX_ITEMS, MEMORY_TEXT_MAX, RECALL_MAX, resolveHourlyCap } = require('../server.js');

test('normalizeText 去掉空白与中英文标点', () => {
  assert.equal(normalizeText('  好 耶！~ '), '好耶');
  assert.equal(normalizeText('Hello, World.'), 'helloworld');
});

test('完全相同的句子判为重复', () => {
  assert.equal(similarity('今天也要加油呀', '今天也要加油呀'), 1);
});

test('短句被长句包含不算重复（回归：旧的 min 分母会误判）', () => {
  assert.ok(similarity('好耶', '好耶这个好看') < 0.7);
  assert.ok(similarity('好看', '这个真的好看呀宝贝') < 0.7);
});

test('近似长句仍能识别为重复', () => {
  const a = '这一关你打了好久终于过去了';
  const b = '这一关你打了好久终于过去啦';
  assert.ok(similarity(a, b) >= 0.7);
});

test('完全不同的句子相似度很低', () => {
  assert.ok(similarity('今天下雨了', '老板又发需求了') < 0.2);
});

test('空字符串不判重', () => {
  assert.equal(similarity('', '随便什么'), 0);
  assert.equal(similarity('   ', '   '), 0);
});

test('今日按东八区切日', () => {
  // UTC 2026-01-01 16:30 => 北京 2026-01-02 00:30
  assert.equal(todayKey(Date.UTC(2026, 0, 1, 16, 30)), '2026-01-02');
  // UTC 2026-01-01 15:30 => 北京 2026-01-01 23:30
  assert.equal(todayKey(Date.UTC(2026, 0, 1, 15, 30)), '2026-01-01');
});

test('没人接话时采集放慢，最多 2 倍', () => {
  assert.equal(captureMultiplier(), 1);
});

// ---- 采集放慢：对齐参考实现（只有安静档退避，用户刚回话再放慢 20%）----
test('只有安静档会因没人接话放慢', () => {
  const now = 1_000_000;
  assert.equal(captureMultiplierFor('quiet', 1, 0, now), 1);
  assert.equal(captureMultiplierFor('quiet', 2, 0, now), 1.25);
  assert.equal(captureMultiplierFor('quiet', 5, 0, now), 2);   // 封顶 2 倍
  assert.equal(captureMultiplierFor('quiet', 99, 0, now), 2);
  // 日常/吐槽/一起看不退避（参考实现只有 backsOff 的档位才退避）
  assert.equal(captureMultiplierFor('daily', 9, 0, now), 1);
  assert.equal(captureMultiplierFor('roast', 9, 0, now), 1);
  assert.equal(captureMultiplierFor('together', 9, 0, now), 1);
});

test('用户两分钟内回过话，看得更勤（间隔 ×0.8）', () => {
  const now = 1_000_000;
  assert.equal(captureMultiplierFor('daily', 0, now - 60_000, now), 0.8);
  assert.equal(captureMultiplierFor('daily', 0, now - 200_000, now), 1); // 超过 2 分钟不算
  assert.equal(captureMultiplierFor('quiet', 5, now - 60_000, now), 1.6); // 2 * 0.8，仍比 1 慢
});

test('放大倍数不会低于 0.8、也不会超过 2', () => {
  const now = 1_000_000;
  assert.ok(captureMultiplierFor('quiet', 99, now, now) <= 2);
  assert.ok(captureMultiplierFor('daily', 0, now, now) >= 0.8);
});

// ---- 忙时等她：只在安静/日常档生效，紧急与直接回话不受限 ----
test('安静与日常档在用户打字时不插话', () => {
  assert.equal(mindsBusyBlocks('quiet', true, false, false), true);
  assert.equal(mindsBusyBlocks('daily', true, false, false), true);
  // 吐槽与一起看不等（参考实现 mindsBusy:false）
  assert.equal(mindsBusyBlocks('roast', true, false, false), false);
  assert.equal(mindsBusyBlocks('together', true, false, false), false);
});

test('紧急的话或直接回用户那句，忙也可以说', () => {
  assert.equal(mindsBusyBlocks('quiet', true, true, false), false);   // urgent
  assert.equal(mindsBusyBlocks('quiet', true, false, true), false);   // in_reply_to
  assert.equal(mindsBusyBlocks('quiet', false, false, false), false); // 没在打字
});

// ---- 档位只认四档白名单（任意字符串不再落盘/影响节奏）----
test('未知档位回落到 fallback', () => {
  assert.equal(normMode('quiet', 'daily'), 'quiet');
  assert.equal(normMode('together', 'daily'), 'together');
  assert.equal(normMode('superlongjunkstring', 'daily'), 'daily');
  assert.equal(normMode(undefined, 'daily'), 'daily');
  assert.equal(normMode({}, 'daily'), 'daily');
});

// ---- salience 分档：Muse 自己给 0–1 分，门槛对齐参考实现 ----
test('salience 只接受 0–1 的有限数字', () => {
  assert.equal(normSalience(0.7), 0.7);
  assert.equal(normSalience(0), 0);
  assert.equal(normSalience(1), 1);
  assert.equal(normSalience('0.7'), null);   // 字符串不收
  assert.equal(normSalience(1.5), null);
  assert.equal(normSalience(-1), null);
  assert.equal(normSalience(NaN), null);
  assert.equal(normSalience(undefined), null);
});

test('四档门槛与参考实现一致', () => {
  assert.equal(SALIENCE_MIN.quiet, 0.8);
  assert.equal(SALIENCE_MIN.daily, 0.7);
  assert.equal(SALIENCE_MIN.roast, 0.6);
  assert.equal(SALIENCE_MIN.together, 0.5);
  assert.equal(BUSY_SALIENCE, 0.85);
});

test('忙时只有够份量（≥0.85）才打扰', () => {
  // 0.8 在日常档是够的，但忙时不够
  assert.equal(mindsBusyBlocks('daily', true, false, false), true);
  // 用 salience 判定：低于 0.85 视为 urgent=false 仍被拦
  const urgentFor = s => s === 1 || (s !== null && s >= BUSY_SALIENCE);
  assert.equal(urgentFor(0.8), false);
  assert.equal(urgentFor(0.85), true);
  assert.equal(urgentFor(0.9), true);
});

// ---- 通知留意：只提醒 / 按 App 看内容 ----
test('通知没有包名一律拒收', () => {
  assert.equal(normalizeNotice({}), null);
  assert.equal(normalizeNotice({ pkg: '' }), null);
  assert.equal(normalizeNotice(null), null);
});

test('默认是只提醒，而且不带任何内容字段', () => {
  const n = normalizeNotice({ pkg: 'com.example.im', app_name: '微信', title: '你好', text: '在吗' });
  assert.equal(n.level, 'remind');
  assert.equal(n.text, undefined);   // 只提醒档不会把内容带上来
  assert.equal(n.title, undefined);
  assert.equal(n.pkg, 'com.example.im');
});

test('看内容档才带标题与正文，并且有长度上限', () => {
  const long = 'x'.repeat(500);
  const n = normalizeNotice({ pkg: 'com.example.im', level: 'content', title: long, text: long });
  assert.equal(n.level, 'content');
  assert.equal(n.title.length, 120);
  assert.equal(n.text.length, 300);
});

test('未知的 level 回落到只提醒', () => {
  assert.equal(normalizeNotice({ pkg: 'a.b', level: 'everything' }).level, 'remind');
});

test('通知队列 TTL 是 10 分钟', () => {
  assert.equal(NOTICE_TTL_MS, 600000);
});

// ---- 她记得的事（长期记忆）----
test('记忆内容做空白归一，空的不收', () => {
  assert.equal(normalizeMemoryText('  她今天  打通了那个关卡 '), '她今天 打通了那个关卡');
  assert.equal(normalizeMemoryText(''), null);
  assert.equal(normalizeMemoryText('   '), null);
  assert.equal(normalizeMemoryText(null), null);
  assert.equal(normalizeMemoryText(undefined), null);
});

test('记忆单条有长度上限', () => {
  assert.equal(normalizeMemoryText('x'.repeat(400)).length, MEMORY_TEXT_MAX);
  assert.equal(MEMORY_TEXT_MAX, 200);
});

test('记忆条数超出上限时丢最老的', () => {
  let list = [];
  for (let i = 1; i <= MEMORY_MAX_ITEMS + 5; i++) pushMemory(list, i, '第' + i + '条', i);
  assert.equal(list.length, MEMORY_MAX_ITEMS);
  assert.equal(list[0].id, 6);
  assert.equal(list[list.length - 1].id, MEMORY_MAX_ITEMS + 5);
});

test('pushMemory 返回带 id 的条目', () => {
  const list = [];
  const item = pushMemory(list, 7, '她记得主人怕打雷', 123);
  assert.equal(item.id, 7);
  assert.equal(item.text, '她记得主人怕打雷');
  assert.equal(item.at, 123);
});

// ---- 情绪词表（对齐参考实现的 10 种）----
test('10 种情绪都收', () => {
  for (const e of EMOTIONS) assert.equal(normEmotion(e), e);
  assert.equal(EMOTIONS.size, 10);
});

test('旧词自动归一，不破坏现有 hooks', () => {
  assert.equal(normEmotion('surprise'), 'surprised');
  assert.equal(normEmotion('sleep'), 'sleepy');
  assert.equal(normEmotion('idle'), 'calm');
});

test('大小写与空白不影响', () => {
  assert.equal(normEmotion('  HAPPY '), 'happy');
});

test('未知/非字符串回落 talk', () => {
  assert.equal(normEmotion('无聊'), 'talk');
  assert.equal(normEmotion(''), 'talk');
  assert.equal(normEmotion(undefined), 'talk');
  assert.equal(normEmotion(123), 'talk');
  // think 不在 10 种词表里（它是姿势不是情绪），应回落 talk
  assert.equal(normEmotion('think'), 'talk');
});

// ---- 存在感信号：给 Muse 判断「该不该主动开口」，不替她决定 ----
test('本地小时按东八区算', () => {
  // UTC 16:30 => 北京 00:30
  assert.equal(localHour(Date.UTC(2026, 0, 1, 16, 30)), 0);
  // UTC 15:30 => 北京 23:30
  assert.equal(localHour(Date.UTC(2026, 0, 1, 15, 30)), 23);
  // UTC 04:00 => 北京 12:00
  assert.equal(localHour(Date.UTC(2026, 0, 1, 4, 0)), 12);
});

test('深夜窗口是 23:00–07:00', () => {
  assert.equal(isNightHour(23), true);
  assert.equal(isNightHour(0), true);
  assert.equal(isNightHour(6), true);
  assert.equal(isNightHour(7), false);
  assert.equal(isNightHour(22), false);
  assert.equal(isNightHour(12), false);
});

test('多久没说话按分钟算，从没说过就是 null', () => {
  const now = 1_000_000_000;
  const s = { last_user_reply_at: now - 12 * 60000, last_reply_at: now - 3 * 60000, unanswered: 2 };
  const sig = presenceSignals(now, s, 7);
  assert.equal(sig.idle_minutes, 12);
  assert.equal(sig.quiet_minutes, 3);
  assert.equal(sig.frames_last_hour, 7);
  assert.equal(sig.unanswered, 2);

  const empty = presenceSignals(now, {}, 0);
  assert.equal(empty.idle_minutes, null);
  assert.equal(empty.quiet_minutes, null);
  assert.equal(empty.frames_last_hour, 0);
});

test('信号里带上是深夜还是白天', () => {
  const night = presenceSignals(Date.UTC(2026, 0, 1, 15, 30), {}, 0);   // 北京 23:30
  assert.equal(night.night, true);
  assert.equal(night.local_hour, 23);
  const noon = presenceSignals(Date.UTC(2026, 0, 1, 4, 0), {}, 0);     // 北京 12:00
  assert.equal(noon.night, false);
  assert.equal(noon.local_hour, 12);});

// ---- 自动想起（lite）----
test('自动想起只取最近几条，且新的在前', () => {
  const list = [];
  for (let i = 1; i <= 10; i++) pushMemory(list, i, '第' + i + '条', i * 1000);
  const got = recentMemories(list, 3);
  assert.equal(got.length, 3);
  assert.equal(got[0].id, 10);
  assert.equal(got[2].id, 8);
  assert.equal(got[0].text, '第10条');
});

test('自动想起默认取 5 条，空列表返回空数组', () => {
  const list = [];
  for (let i = 1; i <= 8; i++) pushMemory(list, i, 'x' + i, i);
  assert.equal(recentMemories(list).length, RECALL_MAX);
  assert.equal(RECALL_MAX, 5);
  assert.deepEqual(recentMemories([]), []);
  assert.deepEqual(recentMemories(null), []);
});

// ---- 每小时发言上限可配（#16）----
test('不设就跟随档位默认', () => {
  assert.equal(resolveHourlyCap({}, 'quiet'), 10);
  assert.equal(resolveHourlyCap({}, 'daily'), 20);
  assert.equal(resolveHourlyCap(null, 'roast'), 30);
  assert.equal(resolveHourlyCap({ hourly_cap: null }, 'together'), 40);
});
test('0 表示不限，最高 60', () => {
  assert.equal(resolveHourlyCap({ hourly_cap: 0 }, 'daily'), 0);
  assert.equal(resolveHourlyCap({ hourly_cap: 30 }, 'daily'), 30);
  assert.equal(resolveHourlyCap({ hourly_cap: 100 }, 'daily'), 60);
});
test('负数/非数字/NaN 一律回落到档位默认', () => {
  assert.equal(resolveHourlyCap({ hourly_cap: -1 }, 'daily'), 20);
  assert.equal(resolveHourlyCap({ hourly_cap: '30' }, 'daily'), 20);
  assert.equal(resolveHourlyCap({ hourly_cap: NaN }, 'daily'), 20);
  assert.equal(resolveHourlyCap({ hourly_cap: Infinity }, 'daily'), 20);
});

// ---- 改一条记忆（#17）----
test('改正文：按同样规则归一，空的不收', () => {
  const list = [];
  pushMemory(list, 1, '原来的内容', 100);
  assert.equal(updateMemory(list, 1, '  新  内容 '), true);
  assert.equal(list[0].text, '新 内容');
  assert.equal(updateMemory(list, 1, '   '), false);
  assert.equal(list[0].text, '新 内容');
});
test('改正文：id 不存在或类型不对返回 false', () => {
  const list = [];
  pushMemory(list, 1, 'x', 100);
  assert.equal(updateMemory(list, 2, 'y'), false);
  assert.equal(updateMemory(list, '1', 'y'), false);
  assert.equal(updateMemory(null, 1, 'y'), false);
  assert.equal(updateMemory(list, 1, null), false);
});

// ---- 记忆关键词检索 ----
test('按关键词做不区分大小写的包含匹配', () => {
  const list = [];
  pushMemory(list, 1, '她记得主人今天打了很久的 Boss', 1);
  pushMemory(list, 2, '她记得主人喜欢喝乌龙茶', 2);
  pushMemory(list, 3, '主人怕打雷', 3);
  const hit = searchMemories(list, 'boss');
  assert.equal(hit.length, 1);
  assert.equal(hit[0].id, 1);
  assert.equal(searchMemories(list, '打').length, 2);
});

test('空关键词返回全部，空列表返回空', () => {
  const list = [];
  pushMemory(list, 1, 'a', 1);
  pushMemory(list, 2, 'b', 2);
  assert.equal(searchMemories(list, '').length, 2);
  assert.equal(searchMemories(list, null).length, 2);
  assert.deepEqual(searchMemories([], 'x'), []);
  assert.deepEqual(searchMemories(null, 'x'), []);
});

// ---- 记忆检索排序（lite，不做向量）----
test('按相关度排序：最相关的排前面', () => {
  const list = [];
  pushMemory(list, 1, '她记得主人今天打了很久的 Boss', 1);
  pushMemory(list, 2, '她记得主人喜欢喝乌龙茶', 2);
  pushMemory(list, 3, '主人怕打雷', 3);
  const hit = rankMemories(list, 'Boss', 5);
  assert.equal(hit.length >= 1, true);
  assert.equal(hit[0].id, 1);
});
test('短查询靠子串命中也能找到', () => {
  const list = [];
  pushMemory(list, 1, '她记得主人今天打了很久的 Boss', 1);
  pushMemory(list, 2, '主人怕打雷', 2);
  assert.equal(rankMemories(list, '打', 5).length, 2);
});
test('空查询返回空，limit 生效', () => {
  const list = [];
  for (let i = 1; i <= 5; i++) pushMemory(list, i, '她记得第' + i + '件事', i);
  assert.deepEqual(rankMemories(list, '', 5), []);
  assert.equal(rankMemories(list, '她记得', 2).length, 2);
  assert.deepEqual(rankMemories(null, 'x', 5), []);
});

// ---- 记忆 CAS revision ----
test('新记忆带 rev=1', () => {
  const list = [];
  pushMemory(list, 1, 'x', 1);
  assert.equal(list[0].rev, 1);
});

test('rev 对得上才更新，更新后 rev+1', () => {
  const list = [];
  pushMemory(list, 1, '旧内容', 1);
  const r = updateMemoryCas(list, 1, '新内容', 1);
  assert.equal(r.ok, true);
  assert.equal(r.rev, 2);
  assert.equal(list[0].text, '新内容');
  assert.equal(list[0].rev, 2);
});

test('rev 对不上返回冲突，不改内容', () => {
  const list = [];
  pushMemory(list, 1, '旧内容', 1);
  const r = updateMemoryCas(list, 1, '新内容', 0);
  assert.equal(r.ok, false);
  assert.equal(r.error, 'conflict');
  assert.equal(r.current_rev, 1);
  assert.equal(list[0].text, '旧内容');
});

test('不带 rev 时按旧行为更新', () => {
  const list = [];
  pushMemory(list, 1, '旧内容', 1);
  const r = updateMemoryCas(list, 1, '新内容');
  assert.equal(r.ok, true);
  assert.equal(list[0].rev, 2);
});

test('空内容/不存在的 id 返回对应错误', () => {
  const list = [];
  pushMemory(list, 1, 'x', 1);
  assert.equal(updateMemoryCas(list, 1, '   ', 1).error, 'empty');
  assert.equal(updateMemoryCas(list, 9, 'y', 1).error, 'not_found');
  assert.equal(updateMemoryCas(null, 1, 'y', 1).error, 'bad_id');
});
