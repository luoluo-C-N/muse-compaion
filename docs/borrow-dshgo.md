# 从 dsh-Go 借鉴的清单与分期

日期：2026-12-26
依据：`companion-re.md` 架构分析 + `runtime/bridge/dsh-go-bridge/lib/companion/` 源码（state.js 等）。
原则不变：只借设计与数值，不复制代码；不接第三方「思考」模型；手机只传话。

---

## 一、已借（本轮）

### 规则式陪伴状态机（state.js）

| 项 | dsh-Go | 我们 |
|---|---|---|
| 心情 valence | 0–1，初始 0.25，半衰期 40 分钟回 0.25 | 同 |
| 精力 energy | 0–1，初始 0.75，半衰期 2 小时回 0.75 | 同 |
| 亲密度 closeness | 0–1，每 6 小时最多 +0.01 | 同 |
| 事件冷却 | 每个事件类型 30 秒 | 同 |
| visit | +0.04 | 聊一句 |
| pet | +0.06 | 摸头 |
| snack | +0.05 / 精力 +0.03，45 秒 | 喂她 |
| play | +0.08 / 精力 −0.04，90 秒 | 摇一摇 |
| rest | 15 分钟 | 预留 |
| thought | enjoy-company / snack / play / rest / take-it-easy | 映射成舞台胶囊那句中文字 |

落地：`CompanionState.java`（纯逻辑）+ `MainActivity` 的 `touchCompanion()` + `Prefs.companion_state`。
验证：独立 harness 20 条断言。

---

## 二、分期目标

### 阶段 1（本轮）：明信片内容指纹
- 明信片正文 SHA-256 取前 10 位 hex，附在口令第 6 行。
- 收的人解码时重算，对不上就拒；旧版 5 行口令仍然能收（无指纹）。
- 手账本每条显示「指纹 xxxxxxxxxx」，双方可核对。
- **不做非对称签名**：Android Ed25519 要 API 33+，我们 minSdk 30。

### 阶段 2：`/admin/context`（prompt-context lite）
- 一次拿全：pending 帧 / 记忆 / 信号 / 设备状态 / 最近对话。
- 减少 hooks 多次请求；不改变任何判定逻辑。

### 阶段 3：记忆 CAS revision
- 每条记忆带 `rev`，更新时带上旧 rev，冲突返回 409。
- 单人使用冲突概率低，所以排在后面。

### 阶段 4（可选）：门廊指纹升级
- 若将来 minSdk 提到 33，可换 Ed25519 + fishId 风格公钥指纹。

### 明确不做
- **Noise_IK 信箱 / 结契 / 串门 / 鲸屿**：需要在线互访与对外写入，之前已定不做。
- **attest-key 钉公钥**：那是验证自家服务，我们服务自己部署。
- **完整模式的桥接**：我们用 `luo-bot.cc.cd/companion` 自己的服务，不接 DSH 桥。
