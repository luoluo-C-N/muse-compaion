// 邪王真眼陪看 — Muse 端私有接收服务
// 手机只递画面；Muse 本人看图决定回复。不接第三方模型。
const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const PORT = process.env.PORT || 3101;
const DATA = path.join(__dirname, '..', 'data');
fs.mkdirSync(DATA, { recursive: true });
const STATE_FILE = path.join(DATA, 'state.json');

let state = { longterm: null, seq: 0, events: [], pending: [], pairs: {}, tokens: {}, device: null, history: [], last_reply_at: 0, last_user_reply_at: 0, last_frame_at: 0, unanswered: 0, stats: {} };
try { state = { ...state, ...JSON.parse(fs.readFileSync(STATE_FILE, 'utf8')) }; } catch {}
// 可选管理令牌：不写进 state.json（避免随状态快照一起落盘/外泄），只在内存里比对。
let ADMIN_TOKEN = null;
try {
  const t = fs.readFileSync(path.join(DATA, 'admin.token'), 'utf8').trim();
  if (t.length >= 16) ADMIN_TOKEN = t;
} catch {}
if (!Array.isArray(state.notes)) state.notes = [];           // 用户快速回复队列（与截图分开）
if (!Array.isArray(state.used_replies)) state.used_replies = []; // 已被用过的用户回复 seq
if (!Array.isArray(state.memories)) state.memories = [];        // 她记得的事（长期，随状态落盘）
if (typeof state.memory_seq !== 'number') state.memory_seq = 0;
function save() {
  const tmp = STATE_FILE + '.tmp';
  fs.writeFileSync(tmp, JSON.stringify(state), { mode: 0o600 });
  fs.renameSync(tmp, STATE_FILE);
}
// 截图是高频事件，每次都整份写盘会放大 IO；合并成最多每秒一次落盘。
let saveTimer = null;
function scheduleSave() {
  if (saveTimer) return;
  saveTimer = setTimeout(() => { saveTimer = null; try { save(); } catch {} }, 1000);
}
process.on('exit', () => { if (saveTimer) { clearTimeout(saveTimer); try { save(); } catch {} } });
function nextSeq() { return ++state.seq; }
function logHistory(entry){ state.history.push(entry); state.history = state.history.slice(-500); }
function json(res, code, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(code, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
  res.end(body);
}
function readBody(req, limit = 3 * 1024 * 1024) {
  return new Promise((resolve, reject) => {
    const chunks = []; let size = 0;
    req.on('data', c => { size += c.length; if (size > limit) { reject(new Error('too large')); req.destroy(); } else chunks.push(c); });
    req.on('end', () => resolve(Buffer.concat(chunks)));
    req.on('error', reject);
  });
}
async function readJson(req) {
  const b = await readBody(req, 64 * 1024);
  try { return JSON.parse(b.toString('utf8') || '{}'); } catch { return {}; }
}
const TOKEN_TTL_MS = 180 * 24 * 3600 * 1000; // 180 天后要求重新配对
function authed(req) {
  const t = (req.headers.authorization || '').replace(/^Bearer\s+/i, '');
  if (!t) return false;
  const h = crypto.createHash('sha256').update(t).digest('hex');
  const rec = state.tokens[h];
  if (!rec) return false;
  if (rec.expires && rec.expires < Date.now()) { delete state.tokens[h]; scheduleSave(); return false; }
  return rec;
}
function isLocal(req) {
  const a = req.socket.remoteAddress || '';
  return a === '127.0.0.1' || a === '::1' || a === '::ffff:127.0.0.1';
}
// 任何反代都会带上其中至少一个头；换代理（nginx / caddy / frp 等）时也不会漏判。
const PROXY_HEADERS = [
  'cf-connecting-ip', 'cf-ray', 'cf-ipcountry', 'x-forwarded-for', 'x-forwarded-host',
  'x-real-ip', 'forwarded', 'true-client-ip', 'x-client-ip', 'x-cluster-client-ip',
  'via', 'x-proxyuser-ip', 'x-original-forwarded-for',
];
// 经 Tunnel 进来的请求 remoteAddress 也是本机，靠 X-Forwarded-For 区分：
// cloudflared 会带 cf-connecting-ip / x-forwarded-for，本地直连没有。
function isAdmin(req) {
  if (!isLocal(req)) return false;
  for (const h of PROXY_HEADERS) if (req.headers[h]) return false;
  // 可选的管理令牌（data/admin.token 存在时启用）：即使将来换了不带代理头的转发方式，
  // 公网请求也拿不到管理员身份。Muse 的 hooks 带上 X-Muse-Admin 头即可。
  const t = ADMIN_TOKEN;
  if (!t) return true;
  const got = String(req.headers['x-muse-admin'] || '');
  const a = Buffer.from(got, 'utf8'), b = Buffer.from(t, 'utf8');
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

// ---- 长期配对码（只存加盐哈希，不记日志）----
// 用异步 scrypt：同步版会把整个 Node 进程卡住，攻击者连续试码就能拖垮服务。
function hashLongterm(code, salt) {
  return new Promise((resolve, reject) => {
    crypto.scrypt(code, salt, 32, (err, key) => err ? reject(err) : resolve(key.toString('hex')));
  });
}
async function setLongterm(code) {
  const salt = crypto.randomBytes(16).toString('hex');
  state.longterm = { salt, hash: await hashLongterm(code, salt), updated: Date.now() };
  save();
}
function validLongtermCode(code) {
  return typeof code === 'string' && code.length >= 8 && code.length <= 64
    && /[A-Za-z]/.test(code) && /[0-9]/.test(code);
}
async function checkLongterm(code) {
  if (!state.longterm || typeof code !== 'string') return false;
  const h = Buffer.from(await hashLongterm(code, state.longterm.salt), 'hex');
  const want = Buffer.from(state.longterm.hash, 'hex');
  return h.length === want.length && crypto.timingSafeEqual(h, want);
}
const ltFails = new Map(); // ip -> {fails, locked_until}
const pairReqs = new Map(); // ip -> [时间戳...]，未登录配对请求限流
// 换 IP 就能绕过按 IP 的锁，再补一层全局失败上限。
let ltGlobalFails = 0, ltGlobalLockedUntil = 0;
function clientIp(req) {
  return String(req.headers['cf-connecting-ip'] || (req.headers['x-forwarded-for'] || '').split(',')[0] || req.socket.remoteAddress || '').trim();
}


// ---- 发言节流（借鉴 DSH Go 节奏设计，服务端强制）----
const SPEAK_GAP_MS = { quiet: 180000, daily: 60000, roast: 30000, together: 12000 };
const HOURLY_CAP = { quiet: 10, daily: 20, roast: 30, together: 40 };
// 主人可以自己定「每小时最多说几句」：0 = 不限，最高 60；不传/不合法就跟随档位默认。
function resolveHourlyCap(device, mode){
  const raw = device && device.hourly_cap;
  if (typeof raw === 'number' && Number.isFinite(raw)) {
    const n = Math.floor(raw);
    if (n >= 0) return Math.min(60, n);
  }
  return HOURLY_CAP[mode] || 20;
}
const FRAME_TTL_MS = 120000;
// 固定按主人所在的东八区切日，避免服务器在 UTC 时“今日”在北京时间早上 8 点跳变。
const DAY_FMT = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit' });
function todayKey(now){ return DAY_FMT.format(new Date(now)); }
function bumpStat(now, key){ const k=todayKey(now); state.stats[k]=state.stats[k]||{frames:0,replies:0}; state.stats[k][key]++; 
  const keys=Object.keys(state.stats).sort(); while(keys.length>14) delete state.stats[keys.shift()]; }
function statsToday(now){ return state.stats[todayKey(now)]||{frames:0,replies:0}; }
function repliesLastHour(now){ return state.history.filter(h=>h.type==='muse'&&now-h.at<3600000).length; }
function normalizeText(t){ return String(t).toLowerCase().replace(/[\s，。！？、,.!?~～…·:：;；"'“”‘’（）()【】\[\]]/g,''); }
// 用 Jaccard（交集/并集）而不是“交集/较短一句”。原来的写法只要短句被长句包含
// 就一定判重（“好耶” vs “好耶这个好看”），会误伤正常的短回应。
function similarity(a,b){
  a=normalizeText(a); b=normalizeText(b);
  if(!a||!b) return 0;
  if(a===b) return 1;
  // 极短句（<4 字）不做模糊判重，只认完全相同
  if(a.length<4 || b.length<4) return 0;
  const grams=t=>{const s=new Set(); for(let i=0;i<t.length-1;i++) s.add(t.slice(i,i+2)); return s;};
  const ga=grams(a), gb=grams(b);
  if(!ga.size||!gb.size) return 0;
  let inter=0; for(const g of ga) if(gb.has(g)) inter++;
  return inter/(ga.size+gb.size-inter);
}
// 对齐参考实现：倍率乘在“看屏间隔”上，大于 1 = 看得更慢。
// 只有安静档会因为“没人接话”退避：每次没人应答 +1/4，最多 2 倍；
// 而用户刚回过话（2 分钟内）倍率 ×0.8 = 看得更勤一点，她在等主人下一句。
function captureMultiplierFor(mode, unanswered, lastUserReplyAt, now){
  let factor = 1;
  if (mode === 'quiet') factor = Math.min(2, 1 + Math.max(0, (unanswered || 0) - 1) * 0.25);
  // 用户刚说过话 → 间隔 ×0.8，看得勤一点（参考实现 _factor 里的 replied=0.8）
  if (lastUserReplyAt && now - lastUserReplyAt <= 120000) factor *= 0.8;
  return Math.round(Math.min(2, Math.max(0.8, factor)) * 100) / 100;
}
function captureMultiplier(){
  const dev = state.device || {};
  const mode = dev.effective_mode || dev.mode || 'daily';
  return captureMultiplierFor(mode, state.unanswered, state.last_user_reply_at, Date.now());
}
// salience：Muse 本人看画面后自己给的 0–1 关注度（对应参考实现模型输出的 salience）。
// 门槛就是参考那套：安静 .8 / 日常 .7 / 吐槽 .6 / 一起看 .5；
// 忙时门槛更高（.85），也就是“她不忙时随便聊，忙的时候别拿废话打扰”。
const SALIENCE_MIN = { quiet: .8, daily: .7, roast: .6, together: .5 };
const BUSY_SALIENCE = .85;
function normSalience(v){
  return (typeof v === 'number' && Number.isFinite(v) && v >= 0 && v <= 1) ? v : null;
}
function mindsBusyBlocks(mode, busy, urgent, inReplyTo){
  return !!busy && MINDS_BUSY_MODES.has(mode) && !urgent && !inReplyTo;
}
// 最近一小时的看屏帧时间，只在内存里，用来判断「深夜还在刷手机」。不落盘。
let frameTimes = [];
const FRAME_WINDOW_MS = 60 * 60000;
function noteFrameTime(now){
  frameTimes.push(now);
  const cut = now - FRAME_WINDOW_MS;
  while (frameTimes.length && frameTimes[0] < cut) frameTimes.shift();
  if (frameTimes.length > 500) frameTimes = frameTimes.slice(-500);
}
function framesLastHour(now){
  const cut = now - FRAME_WINDOW_MS;
  return frameTimes.filter(t => t >= cut).length;
}

// 存在感信号：给 Muse 判断「该不该主动开口」用的几个数，不替她决定。
// 深夜窗口沿用夜间安静的 23:00–07:00，按东八区算。
const NIGHT_START_HOUR = 23, NIGHT_END_HOUR = 7;
const HOUR_FMT = new Intl.DateTimeFormat('en-GB', { timeZone: 'Asia/Shanghai', hour: '2-digit', hour12: false });
function localHour(now){ return Number(HOUR_FMT.format(new Date(now))); }
function isNightHour(hour){ return hour >= NIGHT_START_HOUR || hour < NIGHT_END_HOUR; }
function presenceSignals(now, st, frames){
  const hour = localHour(now);
  return {
    local_hour: hour,
    night: isNightHour(hour),
    idle_minutes: st.last_user_reply_at ? Math.floor((now - st.last_user_reply_at) / 60000) : null,
    quiet_minutes: st.last_reply_at ? Math.floor((now - st.last_reply_at) / 60000) : null,
    frames_last_hour: frames,
    unanswered: st.unanswered || 0,
  };
}

// ---- 她记得的事（长期记忆）----
// 由 Muse 自己写成一句叙事（不是聊天记录复述）；手机端可看、可单条删、可清空。
const MEMORY_MAX_ITEMS = 200;
const MEMORY_TEXT_MAX = 200;
function normalizeMemoryText(v){
  const t = String(v == null ? '' : v).replace(/\s+/g, ' ').trim();
  if (!t) return null;
  return t.length > MEMORY_TEXT_MAX ? t.slice(0, MEMORY_TEXT_MAX) : t;
}
// 自动想起（lite）：把最近几条「她记得的事」随 pending 一起给 Muse，
// 让她接得上旧梗。只给最近的几条，不做 embedding 检索、不猜相关性。
const RECALL_MAX = 5;
// 记忆检索（lite）：子串命中 + 字符二元组相似度排序，不做向量、不引入模型。
function searchMemories(list, q){
  const key = String(q == null ? '' : q).trim().toLowerCase();
  if (!key || !Array.isArray(list)) return Array.isArray(list) ? list : [];
  return list.filter(m => String(m.text || '').toLowerCase().includes(key));
}
function rankMemories(list, q, limit){
  if (!Array.isArray(list)) return [];
  const raw = String(q == null ? '' : q).trim().toLowerCase();
  if (!raw) return [];
  const scored = [];
  for (const m of list) {
    const text = String(m.text || '');
    const hit = text.toLowerCase().includes(raw);
    const score = hit ? Math.max(0.5, similarity(text, q)) : similarity(text, q);
    if (score > 0.15) scored.push({ m, score });
  }
  scored.sort((a, b) => b.score - a.score);
  return scored.slice(0, limit || 5).map(x => x.m);
}
function recentMemories(list, max){
  if (!Array.isArray(list)) return [];
  return list.slice(-(max || RECALL_MAX)).reverse().map(m => ({ id: m.id, text: m.text, at: m.at }));
}
// 改一条记忆的正文；id 必须存在，正文按同样规则归一，空的不收。
function updateMemory(list, id, text){
  if (!Array.isArray(list) || typeof id !== 'number') return false;
  const t = normalizeMemoryText(text);
  if (!t) return false;
  for (const m of list) if (m.id === id) { m.text = t; return true; }
  return false;
}
// 带版本号的更新（CAS）：rev 对不上就冲突，不覆盖别人的改动。
function updateMemoryCas(list, id, text, rev){
  if (!Array.isArray(list) || typeof id !== 'number') return { ok: false, error: 'bad_id' };
  const t = normalizeMemoryText(text);
  if (!t) return { ok: false, error: 'empty' };
  const m = list.find(x => x.id === id);
  if (!m) return { ok: false, error: 'not_found' };
  if (typeof rev === 'number' && Number.isFinite(rev) && (m.rev || 0) !== rev) {
    return { ok: false, error: 'conflict', current_rev: m.rev || 0 };
  }
  m.text = t;
  m.rev = (m.rev || 0) + 1;
  return { ok: true, rev: m.rev };
}
function pushMemory(list, id, text, at){
  const item = { id, text, at, rev: 1 };
  list.push(item);
  while (list.length > MEMORY_MAX_ITEMS) list.shift();
  return item;
}

// 截图帧和用户快速回复分两个队列：回复不能被新截图挤掉。
const NOTE_TTL_MS = 10 * 60000;
function purgeExpiredFrames(now){
  const before=state.pending.length+state.notes.length;
  state.pending=state.pending.filter(x=>{ if(x.file && now-x.at>FRAME_TTL_MS){ try{fs.unlinkSync(path.join(DATA,x.file));}catch{} return false;} return true; });
  state.notes=state.notes.filter(x=>now-x.at<=NOTE_TTL_MS);
  return before-state.pending.length-state.notes.length; }
function pendingItems(){ purgeNotices(Date.now()); return [...state.pending, ...state.notes, ...notices].sort((a,b)=>a.seq-b.seq); }
// 通知留意：只放内存，进程重启就没了——通知内容不落库、不写 history、不进记忆。
const NOTICE_TTL_MS = 10 * 60000;
const NOTICE_MAX = 20;
let notices = [];
function purgeNotices(now){ notices = notices.filter(n => now - n.at <= NOTICE_TTL_MS); }
// 手机端只会把用户逐个 App 授权过的通知送上来；这里再兜一层长度与类型校验。
function normalizeNotice(body){
  const pkg = String((body && body.pkg) || '').slice(0, 128);
  if (!pkg) return null;
  const level = body.level === 'content' ? 'content' : 'remind';
  const out = { pkg, app_name: String(body.app_name || '').slice(0, 64), level };
  if (level === 'content') {
    out.title = String(body.title || '').slice(0, 120);
    out.text = String(body.text || '').slice(0, 300);
  }
  return out;
}
// 档位对应关系：quiet=安静 daily=日常 roast=吐槽 together=一起看
// 安静/日常档“忙时等她”：用户在打字就不插话，跟参考实现的 mindsBusy 一致；
// 紧急的（urgent）或她直接回用户那句话（in_reply_to）不受此限。
const MINDS_BUSY_MODES = new Set(['quiet', 'daily']);
const MODES = new Set(['quiet', 'daily', 'roast', 'together']);
function normMode(v, fallback){ return MODES.has(v) ? v : fallback; }
// 情绪词表对齐参考实现的 10 种；旧值 surprise/sleep/idle 归一成新词，未知一律回落 talk。
const EMOTIONS = new Set(['calm','happy','shy','sad','angry','surprised','confused','smug','sleepy','worried']);
const LEGACY_EMOTIONS = { surprise: 'surprised', sleep: 'sleepy', idle: 'calm' };
function normEmotion(v){
  if (typeof v !== 'string') return 'talk';
  let e = v.trim().toLowerCase();
  if (!e) return 'talk';
  if (LEGACY_EMOTIONS[e]) e = LEGACY_EMOTIONS[e];
  return EMOTIONS.has(e) ? e : 'talk';
}
const BUSY_FRESH_MS = 120000;
function throttleCheck(now, text, force, opts){
  if(force) return null;
  opts = opts || {};
  const dev=state.device||{}; const mode=dev.effective_mode||dev.mode||'daily';
  if(dev.paused) return {reason:'paused',retry_after_ms:0};
  if(dev.record_only) return {reason:'record_only',retry_after_ms:0};
  if(dev.muted_until && dev.muted_until>now) return {reason:'muted',retry_after_ms:dev.muted_until-now};
  const busy = !!dev.busy && now-(dev.busy_at||0)<BUSY_FRESH_MS;
  const salience = normSalience(opts.salience);
  // 给了分数就按分数走；没给分数时退回原来的 urgent 布尔
  const urgent = !!opts.urgent || salience === 1;
  // 忙时：只有够份量的才打扰（urgent / salience ≥ .85 / 回她那一句）
  if(mindsBusyBlocks(mode, busy, urgent || (salience !== null && salience >= BUSY_SALIENCE), opts.inReplyTo))
    return {reason:'user_busy',retry_after_ms:0,mode,busy_salience:BUSY_SALIENCE};
  // 平常主动搭话也要过本档位的关注度门槛
  if(!opts.inReplyTo && salience !== null && salience < (SALIENCE_MIN[mode] || .7))
    return {reason:'low_salience',retry_after_ms:0,mode,salience,salience_min:(SALIENCE_MIN[mode]||.7)};
  if(state.last_user_reply_at && now-state.last_user_reply_at<3000) return {reason:'user_just_spoke',retry_after_ms:3000-(now-state.last_user_reply_at)};
  const gap=SPEAK_GAP_MS[mode]||60000;
  if(state.last_reply_at && now-state.last_reply_at<gap) return {reason:'speak_gap',retry_after_ms:gap-(now-state.last_reply_at),mode};
  const cap=resolveHourlyCap(dev, mode);
  if(cap > 0 && repliesLastHour(now)>=cap) return {reason:'hourly_cap',retry_after_ms:3600000,cap};
  const recent=state.history.filter(h=>h.type==='muse'&&now-h.at<30*60000);
  for(const h of recent) if(similarity(h.text,text)>=0.7) return {reason:'duplicate_30min',retry_after_ms:30*60000-(now-h.at)};
  return null;
}

const server = http.createServer(async (req, res) => {
  try {
    const url = new URL(req.url, 'http://x');
    const p = url.pathname.replace(/^\/companion/, '') || '/';
    const now = Date.now();

    if (p === '/health') return json(res, 200, { ok: true, service: 'muse-companion', time: new Date().toISOString() });

    // ---- 配对 ----
    if (p === '/pair/request' && req.method === 'POST') {
      const body = await readJson(req);
      // 清理过期配对
      for (const [id, pr] of Object.entries(state.pairs)) if (pr.expires < now) delete state.pairs[id];
      // 未登录接口，必须限流：否则任何人可以刷爆待批准列表并让 state.json 反复写盘
      const ip = clientIp(req);
      const hits = (pairReqs.get(ip) || []).filter(t => now - t < 10 * 60 * 1000);
      if (hits.length >= 5) return json(res, 429, { error: 'too_many_requests', retry_after_ms: hits[0] + 600000 - now });
      hits.push(now); pairReqs.set(ip, hits);
      if (Object.keys(state.pairs).length >= 8) return json(res, 409, { error: 'too_many_pending', hint: '先让主人批准或等过期' });
      const request_id = crypto.randomUUID();
      const code = String(crypto.randomInt(100000, 1000000));
      state.pairs[request_id] = { code, device_name: String(body.device_name || 'Android').slice(0, 64), expires: now + 10 * 60 * 1000, approved: false, token: null };
      save();
      return json(res, 200, { request_id, code, expires_in: 600 });
    }
    if (p === '/pair/status' && req.method === 'GET') {
      const id = url.searchParams.get('request_id');
      const pr = state.pairs[id];
      if (!pr || pr.expires < now) { if (pr) { delete state.pairs[id]; save(); } return json(res, 200, { status: 'expired' }); }
      if (!pr.approved) return json(res, 200, { status: 'pending' });
      const token = pr.token;
      delete state.pairs[id]; save();
      return json(res, 200, { status: 'approved', token });
    }

    if (p === '/pair/longterm' && req.method === 'POST') {
      const ip = clientIp(req);
      const rec = ltFails.get(ip);
      if (rec && rec.locked_until > now) return json(res, 429, { error: 'locked', retry_after_ms: rec.locked_until - now });
      if (ltGlobalLockedUntil > now) return json(res, 429, { error: 'locked', retry_after_ms: ltGlobalLockedUntil - now });
      if (!state.longterm) return json(res, 404, { error: 'not_set' });
      const body = await readJson(req);
      if (!(await checkLongterm(String(body.code || '')))) {
        // 原写法 rec.locked_until <= now 在 locked_until=0 时恒真，每次失败都把计数清零，
        // 导致这个按 IP 的锁从来没真正生效过。只有“锁过期”才重置。
        let r = rec || { fails: 0, locked_until: 0 };
        if (r.locked_until && r.locked_until <= now) r = { fails: 0, locked_until: 0 };
        r.fails++;
        if (r.fails >= 5) { r.locked_until = now + 10 * 60 * 1000; r.fails = 0; }
        ltFails.set(ip, r);
        ltGlobalFails++;
        if (ltGlobalFails >= 20) { ltGlobalLockedUntil = now + 10 * 60 * 1000; ltGlobalFails = 0; }
        return json(res, 401, { error: 'bad_code' });
      }
      ltFails.delete(ip);
      ltGlobalFails = 0;
      const token = crypto.randomBytes(32).toString('hex');
      state.tokens[crypto.createHash('sha256').update(token).digest('hex')] =
        { device_name: String(body.device_name || 'Android').slice(0, 64), created: now, expires: now + TOKEN_TTL_MS, via: 'longterm' };
      save();
      return json(res, 200, { ok: true, token });
    }
    if (p === '/pair/longterm/set' && req.method === 'POST') {
      if (!authed(req)) return json(res, 401, { error: 'unauthorized' });
      const body = await readJson(req);
      const code = String(body.code || '');
      if (!validLongtermCode(code)) return json(res, 400, { error: 'weak_code', hint: '至少8位，字母+数字混合' });
      await setLongterm(code);
      return json(res, 200, { ok: true, set: true });
    }
    if (p === '/pair/longterm/status' && req.method === 'GET') {
      if (!authed(req)) return json(res, 401, { error: 'unauthorized' });
      return json(res, 200, { set: !!state.longterm, updated: state.longterm ? state.longterm.updated : 0 });
    }

    // ---- 管理（仅本机直连，Muse 自己用）----
    if (p.startsWith('/admin/')) {
      if (!isAdmin(req)) return json(res, 403, { error: 'forbidden' });
      if (p === '/admin/pending' && req.method === 'GET') {
        if (purgeExpiredFrames(now)) save();
        return json(res, 200, {
          pairs: Object.values(state.pairs).filter(x => x.expires > now).map(x => ({ code: x.code, device_name: x.device_name, approved: x.approved })),
          frames: pendingItems(),
          notes: state.notes,
          notices,
          device: state.device,
          events: state.events.slice(-20),
          last_reply_at: state.last_reply_at || 0,
          speak_gap_ms: SPEAK_GAP_MS, hourly_cap: HOURLY_CAP,
          hourly_cap_effective: resolveHourlyCap(state.device, (state.device||{}).effective_mode || (state.device||{}).mode || 'daily'),
          replies_last_hour: repliesLastHour(now),
          last_frame_at: state.last_frame_at||0, last_user_reply_at: state.last_user_reply_at||0,
          unanswered: state.unanswered||0, capture_multiplier: captureMultiplier(), stats_today: statsToday(now),
          signals: presenceSignals(now, state, framesLastHour(now)),
          memories: (state.device && state.device.memory_enabled && state.device.recall_enabled !== false)
            ? recentMemories(state.memories, RECALL_MAX) : [],
          mood: (state.device && state.device.mood) || null,
          // 回复方向：最近 10 条对话（她说的/主人说的），让回复接得上话、不复读
          history: state.history.slice(-10),
          last_replies: state.history.filter(h => h.type === 'muse').slice(-3).map(h => h.text),
        });
      }
      // prompt-context lite：hooks 一次拿全（帧/记忆/信号/状态/最近对话），不用拼多次请求
      if (p === '/admin/context' && req.method === 'GET') {
        if (purgeExpiredFrames(now)) save();
        const dev = state.device || {};
        const mode = dev.effective_mode || dev.mode || 'daily';
        return json(res, 200, {
          at: now,
          device: state.device,
          frames: pendingItems(),
          notes: state.notes,
          notices,
          memories: (dev.memory_enabled && dev.recall_enabled !== false)
            ? recentMemories(state.memories, RECALL_MAX) : [],
          signals: presenceSignals(now, state, framesLastHour(now)),
          mood: dev.mood || null,
          history: state.history.slice(-10),
          last_reply_at: state.last_reply_at || 0,
          last_frame_at: state.last_frame_at || 0,
          last_user_reply_at: state.last_user_reply_at || 0,
          unanswered: state.unanswered || 0,
          capture_multiplier: captureMultiplier(),
          stats_today: statsToday(now),
          replies_last_hour: repliesLastHour(now),
          hourly_cap_effective: resolveHourlyCap(dev, mode),
          speak_gap_ms: SPEAK_GAP_MS,
        });
      }
      if (p === '/admin/approve' && req.method === 'POST') {
        const body = await readJson(req);
        const pr = Object.values(state.pairs).find(x => x.code === String(body.code) && x.expires > now);
        if (!pr) return json(res, 404, { error: 'code not found' });
        const token = crypto.randomBytes(32).toString('hex');
        state.tokens[crypto.createHash('sha256').update(token).digest('hex')] = { device_name: pr.device_name, created: now, expires: now + TOKEN_TTL_MS };
        pr.approved = true; pr.token = token; pr.expires = now + 5 * 60 * 1000;
        save();
        return json(res, 200, { ok: true, device_name: pr.device_name });
      }
      if (p === '/admin/reply' && req.method === 'POST') {
        const body = await readJson(req);
        const text = String(body.text || '').trim().slice(0, 500);
        if (!text) return json(res, 400, { error: 'empty' });
        // in_reply_to 必须是最近 10 分钟内真实存在、且没用过的用户回复 seq；
        // 否则随便填一个值就能绕过全部发言节流。
        let replyTo = null;
        if (body.in_reply_to !== undefined && body.in_reply_to !== null) {
          const s = typeof body.in_reply_to === 'number' ? body.in_reply_to : NaN;
          const hit = state.history.find(h => h.seq === s && h.type === 'user' && now - h.at < 10 * 60 * 1000);
          if (!hit || state.used_replies.includes(s)) {
            return json(res, 400, { error: 'bad_in_reply_to', hint: '必须是最近10分钟内未回过的用户消息 seq' });
          }
          replyTo = s;
        }
        const throttled = throttleCheck(now, text, !!body.force || replyTo !== null,
          { urgent: !!body.urgent, salience: body.salience, inReplyTo: replyTo !== null });
        if (throttled) return json(res, 429, { ok: false, throttled: true, ...throttled });
        const emotion = normEmotion(body.emotion);
        const ev = { seq: nextSeq(), type: 'reply', text, emotion, at: now };
        state.events.push(ev); state.events = state.events.slice(-100); logHistory({seq:ev.seq,type:'muse',text,emotion,at:now}); state.last_reply_at = now; bumpStat(now,'replies');
        if (replyTo !== null) { state.used_replies.push(replyTo); state.used_replies = state.used_replies.slice(-200); }
        else state.unanswered=(state.unanswered||0)+1;
        save();
        return json(res, 200, { ok: true, seq: ev.seq });
      }
      if (p === '/admin/history' && req.method === 'GET') {
        return json(res, 200, { history: state.history, device: state.device, paired: Object.keys(state.tokens).length>0, last_reply_at: state.last_reply_at || 0, last_frame_at: state.last_frame_at||0, stats_today: statsToday(now), replies_last_hour: repliesLastHour(now), unanswered: state.unanswered||0, capture_multiplier: captureMultiplier() });
      }
      if (p === '/admin/control' && req.method === 'POST') {
        const body = await readJson(req);
        const ev = { seq: nextSeq(), type: 'control', at: now };
        if (body.mode) ev.mode = String(body.mode);
        if (body.muted_until !== undefined) ev.muted_until = (typeof body.muted_until === 'number' && body.muted_until > 0) ? body.muted_until : 0;
        if (body.paused !== undefined) ev.paused = !!body.paused;
        if (body.record_only !== undefined) ev.record_only = !!body.record_only;
        state.events.push(ev); state.events = state.events.slice(-100);
        const parts = [];
        if (ev.mode) parts.push('档位→' + ev.mode);
        if (ev.paused !== undefined) parts.push(ev.paused ? '暂停陪看' : '继续陪看');
        if (ev.muted_until !== undefined) parts.push(ev.muted_until > now ? '静音中' : '取消静音');
        if (ev.record_only !== undefined) parts.push(ev.record_only ? '只记不说' : '关闭只记不说');
        if (parts.length) logHistory({seq:ev.seq,type:'system',text:parts.join(' · '),at:now});
        save();
        return json(res, 200, { ok: true, seq: ev.seq });
      }
      if (p === '/admin/memory' && req.method === 'POST') {
        const body = await readJson(req);
        const text = normalizeMemoryText(body.text);
        if (!text) return json(res, 400, { error: 'empty' });
        const dev = state.device || {};
        if (!dev.memory_enabled) {
          // 开关是主人的硬边界，不留 force 绕过
          return json(res, 409, { error: 'memory_disabled', hint: '主人关了陪看记忆，先别写' });
        }
        state.memory_seq = (state.memory_seq || 0) + 1;
        const item = pushMemory(state.memories, state.memory_seq, text, now);
        save();
        return json(res, 200, { ok: true, id: item.id });
      }
      if (p === '/admin/memory' && req.method === 'GET') {
        const limit = Math.min(MEMORY_MAX_ITEMS, Math.max(1, Number(url.searchParams.get('limit') || 50)));
        const q = String(url.searchParams.get('q') || '').trim();
        if (q) {
          const ranked = rankMemories(state.memories, q, limit);
          return json(res, 200, { memories: ranked, total: ranked.length, query: q });
        }
        return json(res, 200, { memories: state.memories.slice(-limit), total: state.memories.length });
      }
      if (p === '/admin/memory/update' && req.method === 'POST') {
        const body = await readJson(req);
        const r = updateMemoryCas(state.memories, body.id, body.text, body.rev);
        if (!r.ok) {
          if (r.error === 'conflict') return json(res, 409, { error: 'conflict', current_rev: r.current_rev });
          return json(res, 400, { error: 'bad_update', hint: 'id 不存在，或者正文为空' });
        }
        save();
        return json(res, 200, { ok: true, rev: r.rev });
      }
      if (p === '/admin/memory/delete' && req.method === 'POST') {
        const body = await readJson(req);
        if (body.clear) { state.memories = []; save(); return json(res, 200, { ok: true, cleared: true }); }
        const id = typeof body.id === 'number' ? body.id : NaN;
        const before = state.memories.length;
        state.memories = state.memories.filter(m => m.id !== id);
        save();
        return json(res, 200, { ok: true, removed: before - state.memories.length });
      }
      if (p === '/admin/ack' && req.method === 'POST') {
        const body = await readJson(req);
        const seq = typeof body.seq === 'number' ? body.seq : NaN;
        const item = state.pending.find(x => x.seq === seq) || state.notes.find(x => x.seq === seq);
        if (item && item.file) { try { fs.unlinkSync(path.join(DATA, item.file)); } catch {} }
        state.pending = state.pending.filter(x => x.seq !== seq);
        state.notes = state.notes.filter(x => x.seq !== seq);
        notices = notices.filter(x => x.seq !== seq);
        save();
        return json(res, 200, { ok: true });
      }
      if (p === '/admin/longterm-code/status' && req.method === 'GET') {
        return json(res, 200, { set: !!state.longterm, updated: state.longterm ? state.longterm.updated : 0 });
      }
      if (p === '/admin/longterm-code' && req.method === 'POST') {
        const body = await readJson(req);
        if (body.clear) { state.longterm = null; save(); return json(res, 200, { ok: true, set: false }); }
        const code = String(body.code || '');
        if (!validLongtermCode(code)) return json(res, 400, { error: 'weak_code', hint: '至少8位，字母+数字混合' });
        await setLongterm(code);
        return json(res, 200, { ok: true, set: true });
      }
      if (p === '/admin/revoke' && req.method === 'POST') {
        const body = await readJson(req);
        // 带 token 或 device_name 时只吊销这一台，不带才清空全部
        const target = String(body.token || '');
        const devName = String(body.device_name || '');
        if (target || devName) {
          let removed = 0;
          for (const [h, rec] of Object.entries(state.tokens)) {
            if ((target && h === crypto.createHash('sha256').update(target).digest('hex'))
                || (devName && rec.device_name === devName)) { delete state.tokens[h]; removed++; }
          }
          save();
          return json(res, 200, { ok: true, removed });
        }
        state.tokens = {}; save();
        return json(res, 200, { ok: true });
      }
      return json(res, 404, { error: 'not found' });
    }

    // ---- 设备接口 ----
    if (!authed(req)) return json(res, 401, { error: 'unauthorized' });

    if (p === '/frame' && req.method === 'POST') {
      const buf = await readBody(req);
      if (buf.length < 1000 || buf[0] !== 0xff || buf[1] !== 0xd8) return json(res, 400, { error: 'not jpeg' });
      const seq = nextSeq();
      const file = `frame-${seq}.jpg`;
      fs.writeFileSync(path.join(DATA, file), buf, { mode: 0o600 });
      // 只保留最新 3 张待处理，旧的删掉
      let appName = ''; try { appName = decodeURIComponent(String(req.headers['x-app-name'] || '')); } catch {}
      const changeLevel = ['subtle','normal','dramatic'].includes(String(req.headers['x-change-level'] || '')) ? String(req.headers['x-change-level']) : 'normal';
      state.pending.push({ seq, file, mode: String(req.headers['x-mode'] || '').slice(0,128), app: String(req.headers['x-app'] || '').slice(0,128), app_name: appName.slice(0,128), change_level: changeLevel, taken_at: Number(req.headers['x-taken-at']) || now, at: now, bytes: buf.length });
      while (state.pending.length > 3) {
        const old = state.pending.shift();
        try { fs.unlinkSync(path.join(DATA, old.file)); } catch {}
      }
      state.last_frame_at = now; bumpStat(now,'frames'); purgeExpiredFrames(now); noteFrameTime(now);
      scheduleSave();
      return json(res, 200, { ok: true, seq });
    }
    if (p === '/events' && req.method === 'GET') {
      const since = Number(url.searchParams.get('since') || 0);
      return json(res, 200, { events: state.events.filter(e => e.seq > since && (e.type === 'reply' || e.type === 'control')), server_time: now, capture_multiplier: captureMultiplier() });
    }
    if (p === '/user-reply' && req.method === 'POST') {
      const body = await readJson(req);
      const text = String(body.text || '').trim().slice(0, 1000);
      if (!text) return json(res, 400, { error: 'empty' });
      const ev = { seq: nextSeq(), type: 'user_reply', text, at: now };
      state.events.push(ev); state.events = state.events.slice(-100);
      const command = String(body.command || '').trim().slice(0, 200);
      state.notes.push({ seq: ev.seq, file: null, kind: 'user_reply', text, command: command || undefined, at: now });
      while (state.notes.length > 20) state.notes.shift();
      logHistory({seq:ev.seq,type:'user',text,at:now});
      if (command) logHistory({seq:ev.seq,type:'system',text:command,at:now});
      state.last_user_reply_at = now; state.unanswered = 0;
      save();
      return json(res, 200, { ok: true, seq: ev.seq });
    }
    if (p === '/notice' && req.method === 'POST') {
      const body = await readJson(req);
      if (body.level === 'content' && !body.text && !body.title) return json(res, 400, { error: 'empty_notice' });
      const n = normalizeNotice(body);
      if (!n) return json(res, 400, { error: 'bad_notice' });
      const seq = nextSeq();
      purgeNotices(now);
      notices.push({ seq, ...n, at: now });
      while (notices.length > NOTICE_MAX) notices.shift();
      save();   // 只把 seq 计数落盘，通知内容留在内存
      return json(res, 200, { ok: true, seq });
    }
    if (p === '/memory' && req.method === 'GET') {
      const limit = Math.min(MEMORY_MAX_ITEMS, Math.max(1, Number(url.searchParams.get('limit') || 100)));
      return json(res, 200, { memories: state.memories.slice(-limit), total: state.memories.length,
        enabled: !!(state.device || {}).memory_enabled });
    }
    if (p === '/memory/update' && req.method === 'POST') {
      const body = await readJson(req);
      const r = updateMemoryCas(state.memories, body.id, body.text, body.rev);
      if (!r.ok) {
        if (r.error === 'conflict') return json(res, 409, { error: 'conflict', current_rev: r.current_rev });
        return json(res, 400, { error: 'bad_update', hint: 'id 不存在，或者正文为空' });
      }
      save();
      return json(res, 200, { ok: true, rev: r.rev });
    }
    if (p === '/memory/delete' && req.method === 'POST') {
      const body = await readJson(req);
      if (body.clear) { state.memories = []; save(); return json(res, 200, { ok: true, cleared: true }); }
      const id = typeof body.id === 'number' ? body.id : NaN;
      const before = state.memories.length;
      state.memories = state.memories.filter(m => m.id !== id);
      save();
      return json(res, 200, { ok: true, removed: before - state.memories.length });
    }
    if (p === '/history' && req.method === 'GET') {
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 50)));
      return json(res, 200, { history: state.history.slice(-limit) });
    }
    if (p === '/history/clear' && req.method === 'POST') {
      state.history = []; save();
      return json(res, 200, { ok: true });
    }
    if (p === '/stats' && req.method === 'GET') {
      return json(res, 200, { last_frame_at: state.last_frame_at||0, last_reply_at: state.last_reply_at||0,
        stats_today: statsToday(now), replies_last_hour: repliesLastHour(now),
        unanswered: state.unanswered||0, capture_multiplier: captureMultiplier(), device: state.device });
    }
    if (p === '/state' && req.method === 'POST') {
      const body = await readJson(req);
      const busy = !!body.busy;
      state.device = { watching: !!body.watching, mode: normMode(body.mode, 'daily'), effective_mode: normMode(body.effective_mode, normMode(body.mode, 'daily')), muted_until: Number(body.muted_until) || 0, paused: !!body.paused, record_only: !!body.record_only, night_quiet: body.night_quiet !== false, memory_enabled: !!body.memory_enabled, recall_enabled: body.recall_enabled !== false, busy, busy_at: busy ? now : 0,
        hourly_cap: (typeof body.hourly_cap === 'number' && Number.isFinite(body.hourly_cap) && body.hourly_cap >= 0)
          ? Math.min(60, Math.floor(body.hourly_cap)) : null,
        mood: (typeof body.mood_valence === 'number' && Number.isFinite(body.mood_valence) || typeof body.mood_energy === 'number' && Number.isFinite(body.mood_energy))
          ? {
              valence: Math.max(0, Math.min(1, Number(body.mood_valence) || 0)),
              energy: Math.max(0, Math.min(1, Number(body.mood_energy) || 0)),
              closeness: Math.max(0, Math.min(1, Number(body.mood_closeness) || 0)),
              thought: String(body.mood_thought || '').slice(0, 32),
              activity: String(body.mood_activity || '').slice(0, 16),
              at: now,
            }
          : null,
        at: now };
      save();
      return json(res, 200, { ok: true });
    }
    return json(res, 404, { error: 'not found' });
  } catch (e) {
    console.error('[muse-companion]', e && e.message);
    return json(res, 500, { error: 'internal' });
  }
});
if (require.main === module) {
  server.listen(PORT, '127.0.0.1', () => console.log('muse-companion listening on 127.0.0.1:' + PORT));
}

// 只导出纯函数，便于单测；不导出 state，避免外部改动运行中实例。
module.exports = { normalizeText, similarity, todayKey, throttleCheck, captureMultiplier, captureMultiplierFor, mindsBusyBlocks, normMode, normEmotion, normSalience, normalizeNotice, normalizeMemoryText, pushMemory, updateMemory, updateMemoryCas, recentMemories, searchMemories, rankMemories, presenceSignals, localHour, isNightHour, EMOTIONS, LEGACY_EMOTIONS, SALIENCE_MIN, BUSY_SALIENCE, NOTICE_TTL_MS, MEMORY_MAX_ITEMS, MEMORY_TEXT_MAX, RECALL_MAX, SPEAK_GAP_MS, HOURLY_CAP, resolveHourlyCap, MINDS_BUSY_MODES, BUSY_FRESH_MS };
