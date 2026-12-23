// TeleAI 形状的流式 mock：复现用户截图里的真实故障场景。
//
// 关键点（与真机 bug 直接相关）：
//   1. 每个分片都带 "finish_reason": null —— OpenAI 兼容服务商的普遍写法；
//   2. Xing4.1-Preview 是推理模型，先发 delta.reasoning_content，再发 delta.content；
//   3. 最后一个分片才是 "finish_reason": "stop"，随后 [DONE]。
//
// Android 平台自带的 org.json.JSONObject.optString(name, fallback) **不会**在
// 值为 JSON null 时返回 fallback（返回字符串 "null"），于是旧代码会在第一个
// 分片就 break，正文还没到 → 「模型返回了空内容」。
// 注意：JVM 单测用的 org.json:json:20240303 会正确处理 null，所以单测复现不了
// 这个 bug，必须打真机 / 模拟器（见 androidTest 的 PlatformJsonNullHandlingTest）。
//
// 运行：MOCK_PORT=8789 node .review/mock-model-teleai.mjs
import http from 'node:http'

const PORT = Number(process.env.MOCK_PORT || 8789)
const MODEL = process.env.MOCK_MODEL || 'Xing4.1-Preview'

function readJson(req) {
  return new Promise((resolve, reject) => {
    let raw = ''
    req.on('data', (chunk) => { raw += chunk })
    req.on('end', () => {
      try { resolve(raw ? JSON.parse(raw) : {}) } catch (error) { reject(error) }
    })
    req.on('error', reject)
  })
}

function cors(res) {
  res.setHeader('Access-Control-Allow-Origin', '*')
  res.setHeader('Access-Control-Allow-Methods', 'POST, GET, OPTIONS')
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization')
}

const REASONING = '用户问的是同步冲突怎么处理，我需要先说明三方合并与 409 的语义。'
const ANSWER = '同步采用三方合并：本地、服务器快照与上次同步基线对比，双方都改时按 updatedAt 取新，冲突返回 409 由客户端带合并结果重试 [1]。'

const server = http.createServer(async (req, res) => {
  cors(res)
  if (req.method === 'OPTIONS') {
    res.writeHead(204)
    res.end()
    return
  }
  if (req.method === 'GET' && req.url?.startsWith('/v1/models')) {
    res.writeHead(200, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({ object: 'list', data: [{ id: MODEL, object: 'model' }] }))
    return
  }
  if (req.method !== 'POST' || !req.url?.includes('/chat/completions')) {
    res.writeHead(404, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({ error: { message: 'Not found' } }))
    return
  }

  const body = await readJson(req).catch(() => ({}))
  const id = `chatcmpl-teleai-mock-${Date.now()}`
  const created = Math.floor(Date.now() / 1000)

  if (!body.stream) {
    res.writeHead(200, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({
      id, object: 'chat.completion', created, model: MODEL,
      choices: [{ index: 0, message: { role: 'assistant', content: ANSWER }, finish_reason: 'stop' }],
    }))
    return
  }

  res.writeHead(200, {
    'Content-Type': 'text/event-stream; charset=utf-8',
    'Cache-Control': 'no-cache',
    Connection: 'keep-alive',
  })
  const send = (payload) => res.write(`data: ${JSON.stringify(payload)}\n\n`)
  const tick = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

  // 首块：role + 空的 reasoning/content，finish_reason 为 null
  send({ id, object: 'chat.completion.chunk', created, model: MODEL,
    choices: [{ index: 0, delta: { role: 'assistant', content: '', reasoning_content: '' }, finish_reason: null }] })
  await tick(15)

  // 推理阶段：只有 reasoning_content，content 为空，finish_reason 仍为 null
  for (const piece of REASONING.match(/[\s\S]{1,8}/g) ?? []) {
    send({ id, object: 'chat.completion.chunk', created, model: MODEL,
      choices: [{ index: 0, delta: { reasoning_content: piece, content: '' }, finish_reason: null }] })
    await tick(8)
  }

  // 正文阶段：delta.content 递增，finish_reason 仍为 null
  for (const piece of ANSWER.match(/[\s\S]{1,6}/g) ?? []) {
    send({ id, object: 'chat.completion.chunk', created, model: MODEL,
      choices: [{ index: 0, delta: { content: piece, reasoning_content: '' }, finish_reason: null }] })
    await tick(8)
  }

  // 结束块：唯一带 finish_reason 的分片
  send({ id, object: 'chat.completion.chunk', created, model: MODEL,
    choices: [{ index: 0, delta: {}, finish_reason: 'stop' }] })
  res.write('data: [DONE]\n\n')
  res.end()
})

server.listen(PORT, () => {
  console.log(`TeleAI-shaped mock listening on http://localhost:${PORT}/v1 (model=${MODEL})`)
})