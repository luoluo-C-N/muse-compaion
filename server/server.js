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
function save() {
  const tmp = STATE_FILE + '.tmp';
  fs.writeFileSync(tmp, JSON.stringify(state), { mode: 0o600 });
  fs.renameSync(tmp, STATE_FILE);
}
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
function authed(req) {
  const t = (req.headers.authorization || '').replace(/^Bearer\s+/i, '');
  return t && state.tokens[crypto.createHash('sha256').update(t).digest('hex')];
}
function isLocal(req) {
  const a = req.socket.remoteAddress || '';
  return a === '127.0.0.1' || a === '::1' || a === '::ffff:127.0.0.1';
}
// 经 Tunnel 进来的请求 remoteAddress 也是本机，靠 X-Forwarded-For 区分：
// cloudflared 会带 cf-connecting-ip / x-forwarded-for，本地直连没有。
function isAdmin(req) {
  return isLocal(req) && !req.headers['cf-connecting-ip'] && !req.headers['x-forwarded-for'];
}

// ---- 长期配对码（只存加盐哈希，不记日志）----
function hashLongterm(code, salt) { return crypto.scryptSync(code, salt, 32).toString('hex'); }
function setLongterm(code) {
  const salt = crypto.randomBytes(16).toString('hex');
  state.longterm = { salt, hash: hashLongterm(code, salt), updated: Date.now() };
  save();
}
function validLongtermCode(code) {
  return typeof code === 'string' && code.length >= 8 && code.length <= 64
    && /[A-Za-z]/.test(code) && /[0-9]/.test(code);
}
function checkLongterm(code) {
  if (!state.longterm || typeof code !== 'string') return false;
  const h = Buffer.from(hashLongterm(code, state.longterm.salt), 'hex');
  const want = Buffer.from(state.longterm.hash, 'hex');
  return h.length === want.length && crypto.timingSafeEqual(h, want);
}
const ltFails = new Map(); // ip -> {fails, locked_until}
function clientIp(req) {
  return String(req.headers['cf-connecting-ip'] || (req.headers['x-forwarded-for'] || '').split(',')[0] || req.socket.remoteAddress || '').trim();
}


// ---- 发言节流（借鉴 DSH Go 节奏设计，服务端强制）----
const SPEAK_GAP_MS = { quiet: 180000, daily: 60000, roast: 30000, together: 12000 };
const HOURLY_CAP = { quiet: 10, daily: 20, roast: 30, together: 40 };
const FRAME_TTL_MS = 120000;
function todayKey(now){ const d=new Date(now); return d.getFullYear()+'-'+(d.getMonth()+1)+'-'+d.getDate(); }
function bumpStat(now, key){ const k=todayKey(now); state.stats[k]=state.stats[k]||{frames:0,replies:0}; state.stats[k][key]++; 
  const keys=Object.keys(state.stats).sort(); while(keys.length>14) delete state.stats[keys.shift()]; }
function statsToday(now){ return state.stats[todayKey(now)]||{frames:0,replies:0}; }
function repliesLastHour(now){ return state.history.filter(h=>h.type==='muse'&&now-h.at<3600000).length; }
function normalizeText(t){ return String(t).toLowerCase().replace(/[\s，。！？、,.!?~～…·:：;；"'“”‘’（）()【】\[\]]/g,''); }
function similarity(a,b){ a=normalizeText(a); b=normalizeText(b); if(!a||!b) return 0; if(a===b) return 1;
  const grams=t=>{const s=new Set(); for(let i=0;i<t.length-1;i++) s.add(t.slice(i,i+2)); return s;};
  const ga=grams(a), gb=grams(b); if(!ga.size||!gb.size) return a===b?1:0;
  let inter=0; for(const g of ga) if(gb.has(g)) inter++;
  return inter/Math.min(ga.size,gb.size); }
function captureMultiplier(){ return state.unanswered>=6?2:state.unanswered>=3?1.5:1; }
function purgeExpiredFrames(now){ const before=state.pending.length;
  state.pending=state.pending.filter(x=>{ if(x.file && now-x.at>FRAME_TTL_MS){ try{fs.unlinkSync(path.join(DATA,x.file));}catch{} return false;} return true; });
  return before-state.pending.length; }
function throttleCheck(now, text, force){
  if(force) return null;
  const dev=state.device||{}; const mode=dev.effective_mode||dev.mode||'daily';
  if(dev.paused) return {reason:'paused',retry_after_ms:0};
  if(dev.record_only) return {reason:'record_only',retry_after_ms:0};
  if(dev.muted_until && dev.muted_until>now) return {reason:'muted',retry_after_ms:dev.muted_until-now};
  if(state.last_user_reply_at && now-state.last_user_reply_at<3000) return {reason:'user_just_spoke',retry_after_ms:3000-(now-state.last_user_reply_at)};
  const gap=SPEAK_GAP_MS[mode]||60000;
  if(state.last_reply_at && now-state.last_reply_at<gap) return {reason:'speak_gap',retry_after_ms:gap-(now-state.last_reply_at),mode};
  const cap=HOURLY_CAP[mode]||20;
  if(repliesLastHour(now)>=cap) return {reason:'hourly_cap',retry_after_ms:3600000,cap};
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
      if (!state.longterm) return json(res, 404, { error: 'not_set' });
      const body = await readJson(req);
      if (!checkLongterm(String(body.code || ''))) {
        const r = rec && rec.locked_until <= now ? { fails: 0, locked_until: 0 } : (rec || { fails: 0, locked_until: 0 });
        r.fails++;
        if (r.fails >= 5) { r.locked_until = now + 10 * 60 * 1000; r.fails = 0; }
        ltFails.set(ip, r);
        return json(res, 401, { error: 'bad_code' });
      }
      ltFails.delete(ip);
      const token = crypto.randomBytes(32).toString('hex');
      state.tokens[crypto.createHash('sha256').update(token).digest('hex')] =
        { device_name: String(body.device_name || 'Android').slice(0, 64), created: now, via: 'longterm' };
      save();
      return json(res, 200, { ok: true, token });
    }
    if (p === '/pair/longterm/set' && req.method === 'POST') {
      if (!authed(req)) return json(res, 401, { error: 'unauthorized' });
      const body = await readJson(req);
      const code = String(body.code || '');
      if (!validLongtermCode(code)) return json(res, 400, { error: 'weak_code', hint: '至少8位，字母+数字混合' });
      setLongterm(code);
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
          frames: state.pending,
          device: state.device,
          events: state.events.slice(-20),
          last_reply_at: state.last_reply_at || 0,
          speak_gap_ms: SPEAK_GAP_MS, hourly_cap: HOURLY_CAP, replies_last_hour: repliesLastHour(now),
          last_frame_at: state.last_frame_at||0, last_user_reply_at: state.last_user_reply_at||0,
          unanswered: state.unanswered||0, capture_multiplier: captureMultiplier(), stats_today: statsToday(now),
        });
      }
      if (p === '/admin/approve' && req.method === 'POST') {
        const body = await readJson(req);
        const pr = Object.values(state.pairs).find(x => x.code === String(body.code) && x.expires > now);
        if (!pr) return json(res, 404, { error: 'code not found' });
        const token = crypto.randomBytes(32).toString('hex');
        state.tokens[crypto.createHash('sha256').update(token).digest('hex')] = { device_name: pr.device_name, created: now };
        pr.approved = true; pr.token = token; pr.expires = now + 5 * 60 * 1000;
        save();
        return json(res, 200, { ok: true, device_name: pr.device_name });
      }
      if (p === '/admin/reply' && req.method === 'POST') {
        const body = await readJson(req);
        const text = String(body.text || '').trim().slice(0, 500);
        if (!text) return json(res, 400, { error: 'empty' });
        const throttled = throttleCheck(now, text, !!body.force || !!body.in_reply_to);
        if (throttled) return json(res, 429, { ok: false, throttled: true, ...throttled });
        const emotion = ['idle','talk','think','surprise','happy','sleep'].includes(body.emotion) ? body.emotion : 'talk';
        const ev = { seq: nextSeq(), type: 'reply', text, emotion, at: now };
        state.events.push(ev); state.events = state.events.slice(-100); logHistory({seq:ev.seq,type:'muse',text,emotion,at:now}); state.last_reply_at = now; bumpStat(now,'replies'); if(!body.in_reply_to) state.unanswered=(state.unanswered||0)+1; save();
        return json(res, 200, { ok: true, seq: ev.seq });
      }
      if (p === '/admin/history' && req.method === 'GET') {
        return json(res, 200, { history: state.history, device: state.device, paired: Object.keys(state.tokens).length>0, last_reply_at: state.last_reply_at || 0, last_frame_at: state.last_frame_at||0, stats_today: statsToday(now), replies_last_hour: repliesLastHour(now), unanswered: state.unanswered||0, capture_multiplier: captureMultiplier() });
      }
      if (p === '/admin/control' && req.method === 'POST') {
        const body = await readJson(req);
        const ev = { seq: nextSeq(), type: 'control', at: now };
        if (body.mode) ev.mode = String(body.mode);
        if (body.muted_until !== undefined) ev.muted_until = Number(body.muted_until) || 0;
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
      if (p === '/admin/ack' && req.method === 'POST') {
        const body = await readJson(req);
        const seq = Number(body.seq);
        const item = state.pending.find(x => x.seq === seq);
        if (item) { try { fs.unlinkSync(path.join(DATA, item.file)); } catch {} }
        state.pending = state.pending.filter(x => x.seq !== seq);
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
        setLongterm(code);
        return json(res, 200, { ok: true, set: true });
      }
      if (p === '/admin/revoke' && req.method === 'POST') {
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
      state.pending.push({ seq, file, mode: String(req.headers['x-mode'] || ''), app: String(req.headers['x-app'] || ''), app_name: appName, taken_at: Number(req.headers['x-taken-at']) || now, at: now, bytes: buf.length });
      while (state.pending.length > 3) {
        const old = state.pending.shift();
        try { fs.unlinkSync(path.join(DATA, old.file)); } catch {}
      }
      state.last_frame_at = now; bumpStat(now,'frames'); purgeExpiredFrames(now);
      save();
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
      state.pending.push({ seq: ev.seq, file: null, kind: 'user_reply', text, command: command || undefined, at: now });
      logHistory({seq:ev.seq,type:'user',text,at:now});
      if (command) logHistory({seq:ev.seq,type:'system',text:command,at:now});
      state.last_user_reply_at = now; state.unanswered = 0;
      save();
      return json(res, 200, { ok: true, seq: ev.seq });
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
      state.device = { watching: !!body.watching, mode: String(body.mode || ''), effective_mode: String(body.effective_mode || body.mode || ''), muted_until: Number(body.muted_until) || 0, paused: !!body.paused, record_only: !!body.record_only, night_quiet: body.night_quiet !== false, memory_enabled: !!body.memory_enabled, at: now };
      save();
      return json(res, 200, { ok: true });
    }
    return json(res, 404, { error: 'not found' });
  } catch (e) {
    return json(res, 500, { error: String(e.message || e) });
  }
});
server.listen(PORT, '127.0.0.1', () => console.log('muse-companion listening on 127.0.0.1:' + PORT));
