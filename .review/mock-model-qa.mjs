// WP-3 问答测试专用 mock：在原 mock 基础上补上「模型不存在」的错误分支。
// 原 mock（mock/model-server.mjs）对任何模型名都回 200，无法覆盖 b5 的错误分类；
// 本服务对未知模型名返回 404 {"error":{"message":"model not found: <model>"}}，
// 让真实 ModelClient 的 classifyHttpError 走「模型不存在」分类。
// 运行：MOCK_PORT=8788 node .review/mock-model-qa.mjs
import http from 'node:http'

const PORT = Number(process.env.MOCK_PORT || 8788)
const KNOWN_MODELS = new Set(['mock-model'])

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

const server = http.createServer(async (req, res) => {
  cors(res)
  if (req.method === 'OPTIONS') {
    res.writeHead(204)
    res.end()
    return
  }
  if (req.method === 'GET' && req.url?.startsWith('/v1/models')) {
    res.writeHead(200, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({ object: 'list', data: [{ id: 'mock-model', object: 'model' }] }))
    return
  }
  if (req.method !== 'POST' || !req.url?.includes('/chat/completions')) {
    res.writeHead(404, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({ error: { message: 'Not found' } }))
    return
  }

  const body = await readJson(req).catch(() => ({}))
  const model = String(body.model ?? '')
  if (!KNOWN_MODELS.has(model)) {
    // 未知模型：404 + OpenAI 风格 error，让客户端走 classifyHttpError 的 Model 分类
    res.writeHead(404, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({ error: { message: `model not found: ${model}`, type: 'invalid_request_error' } }))
    return
  }

  const answer = `关于你的问题，根据检索到的资料：同步引擎在推送前先读取服务器 revision，发生冲突时返回 409 并携带合并结果重试 [1]。以上内容来自知识库片段。`
  if (body.stream) {
    res.writeHead(200, {
      'Content-Type': 'text/event-stream; charset=utf-8',
      'Cache-Control': 'no-cache',
      Connection: 'keep-alive',
    })
    const id = `chatcmpl-qa-mock-${Date.now()}`
    const send = (payload) => res.write(`data: ${JSON.stringify(payload)}\n\n`)
    const chunks = answer.match(/[\s\S]{1,6}/g) ?? []
    for (const chunk of chunks) {
      send({
        id, object: 'chat.completion.chunk', created: Math.floor(Date.now() / 1000), model: 'mock-model',
        choices: [{ index: 0, delta: { content: chunk }, finish_reason: null }],
      })
      await new Promise((resolve) => setTimeout(resolve, 12))
    }
    send({
      id, object: 'chat.completion.chunk', created: Math.floor(Date.now() / 1000), model: 'mock-model',
      choices: [{ index: 0, delta: {}, finish_reason: 'stop' }],
    })
    res.write('data: [DONE]\n\n')
    res.end()
    return
  }
  res.writeHead(200, { 'Content-Type': 'application/json' })
  res.end(JSON.stringify({
    id: `chatcmpl-qa-mock-${Date.now()}`,
    object: 'chat.completion',
    created: Math.floor(Date.now() / 1000),
    model: 'mock-model',
    choices: [{ index: 0, message: { role: 'assistant', content: answer }, finish_reason: 'stop' }],
  }))
})

server.listen(PORT, () => {
  console.log(`QA mock (error-capable) listening on http://localhost:${PORT}/v1/chat/completions`)
})
