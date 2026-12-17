import http from 'node:http'

/**
 * 本地 OpenAI 兼容 mock 服务（仅用于开发联调）
 * 运行：npm run mock:model
 * 默认地址：http://localhost:8787/v1/chat/completions
 */
const PORT = Number(process.env.MOCK_PORT || 8787)

function readJson(req) {
  return new Promise((resolve, reject) => {
    let raw = ''
    req.on('data', (chunk) => {
      raw += chunk
    })
    req.on('end', () => {
      try {
        resolve(raw ? JSON.parse(raw) : {})
      } catch (error) {
        reject(error)
      }
    })
    req.on('error', reject)
  })
}

function cors(res) {
  res.setHeader('Access-Control-Allow-Origin', '*')
  res.setHeader('Access-Control-Allow-Methods', 'POST, GET, OPTIONS')
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization')
}

/** 从 system 消息里解析 [n] 资料块，让回答带上可点击引用 */
function extractContext(system) {
  const blocks = []
  const pattern = /^\[(\d+)\][^\n]*\n([\s\S]*?)(?=\n\[\d+\][^\n]*\n|$)/gm
  let match
  while ((match = pattern.exec(system))) {
    blocks.push({ n: Number(match[1]), text: match[2].trim() })
  }
  return blocks
}

function buildAnswer(body) {
  const messages = Array.isArray(body.messages) ? body.messages : []
  const system = messages.find((message) => message.role === 'system')?.content ?? ''
  const question =
    [...messages].reverse().find((message) => message.role === 'user')?.content ?? '你的问题'
  const blocks = extractContext(system)
  if (!blocks.length) {
    return `没有在当前知识库范围检索到与「${question}」相关的资料。可以补充资料后重试，或换一个关键词提问。`
  }
  const parts = [`关于「${question}」，根据检索到的资料：`]
  blocks.slice(0, 3).forEach((block) => {
    const summary = block.text.replace(/\s+/g, ' ').slice(0, 90)
    parts.push(`${summary} [${block.n}]`)
  })
  parts.push('以上内容来自知识库片段，点击引用编号可定位原文。')
  return parts.join('\n\n')
}

async function streamAnswer(res, answer) {
  res.writeHead(200, {
    ...Object.fromEntries(Object.entries(res.getHeaders())),
    'Content-Type': 'text/event-stream; charset=utf-8',
    'Cache-Control': 'no-cache',
    Connection: 'keep-alive',
  })
  const id = `chatcmpl-mock-${Date.now()}`
  const send = (payload) => res.write(`data: ${JSON.stringify(payload)}\n\n`)
  send({
    id,
    object: 'chat.completion.chunk',
    created: Math.floor(Date.now() / 1000),
    model: 'mock-model',
    choices: [{ index: 0, delta: { role: 'assistant', content: '' }, finish_reason: null }],
  })
  const chunks = answer.match(/[\s\S]{1,6}/g) ?? []
  for (const chunk of chunks) {
    send({
      id,
      object: 'chat.completion.chunk',
      created: Math.floor(Date.now() / 1000),
      model: 'mock-model',
      choices: [{ index: 0, delta: { content: chunk }, finish_reason: null }],
    })
    await new Promise((resolve) => setTimeout(resolve, 12))
  }
  send({
    id,
    object: 'chat.completion.chunk',
    created: Math.floor(Date.now() / 1000),
    model: 'mock-model',
    choices: [{ index: 0, delta: {}, finish_reason: 'stop' }],
  })
  res.write('data: [DONE]\n\n')
  res.end()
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

  const authorization = req.headers.authorization ?? ''
  if (/^Bearer\s+bad/i.test(authorization)) {
    res.writeHead(401, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({ error: { message: 'Invalid API key (mock)' } }))
    return
  }

  let body
  try {
    body = await readJson(req)
  } catch {
    res.writeHead(400, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({ error: { message: 'Invalid JSON body' } }))
    return
  }

  const answer = buildAnswer(body)
  if (body.stream) {
    await streamAnswer(res, answer)
    return
  }
  res.writeHead(200, { 'Content-Type': 'application/json' })
  res.end(
    JSON.stringify({
      id: `chatcmpl-mock-${Date.now()}`,
      object: 'chat.completion',
      created: Math.floor(Date.now() / 1000),
      model: body.model ?? 'mock-model',
      choices: [{ index: 0, message: { role: 'assistant', content: answer }, finish_reason: 'stop' }],
      usage: { prompt_tokens: 10, completion_tokens: 20, total_tokens: 30 },
    }),
  )
})

server.listen(PORT, () => {
  console.log(`OpenAI-compatible mock listening on http://localhost:${PORT}/v1/chat/completions`)
})
