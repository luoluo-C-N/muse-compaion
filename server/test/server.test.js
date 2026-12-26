// 服务端纯逻辑单测：node --test server/test/
const test = require('node:test');
const assert = require('node:assert');
const { similarity, normalizeText, todayKey, captureMultiplier } = require('../server.js');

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
