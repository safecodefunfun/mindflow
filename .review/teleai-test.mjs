// TeleAI 连通性测试：key 从环境变量读取，不写入文件。
const KEY = process.env.TELEAI_KEY || ''
const BASE = 'https://api-maas.teleai.com.cn/v1'
const MODEL = 'Xing4.1-Preview'
const ENDPOINT = `${BASE}/chat/completions`

function redact(text) {
  return String(text).replaceAll(KEY, '<redacted>')
}

async function nonStream() {
  const t0 = performance.now()
  const res = await fetch(ENDPOINT, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${KEY}`,
    },
    body: JSON.stringify({
      model: MODEL,
      messages: [
        { role: 'system', content: '你是 MindFlow 的连通性测试助手，请用中文简短回答。' },
        { role: 'user', content: '请用一句话说明你是谁，并给出 1+1 的结果。' },
      ],
      stream: false,
      max_tokens: 120,
      temperature: 0.3,
    }),
  })
  const text = await res.text()
  let body = null
  try { body = JSON.parse(text) } catch { /* keep text */ }
  return {
    status: res.status,
    contentType: res.headers.get('content-type'),
    latencyMs: Math.round(performance.now() - t0),
    model: body?.model,
    content: body?.choices?.[0]?.message?.content,
    finishReason: body?.choices?.[0]?.finish_reason,
    usage: body?.usage,
    raw: body ? undefined : redact(text).slice(0, 500),
  }
}

async function streamTest() {
  const t0 = performance.now()
  const res = await fetch(ENDPOINT, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${KEY}`,
    },
    body: JSON.stringify({
      model: MODEL,
      messages: [
        { role: 'system', content: '你是 MindFlow 的流式测试助手，请用中文回答。' },
        { role: 'user', content: '请分三点说明「思维导图」对整理知识有什么帮助，每点不超过 20 字。' },
      ],
      stream: true,
      max_tokens: 200,
      temperature: 0.3,
    }),
  })
  const contentType = res.headers.get('content-type')
  if (!res.ok) {
    return { status: res.status, contentType, body: redact(await res.text()).slice(0, 500) }
  }
  const reader = res.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let full = ''
  let chunks = 0
  let firstDelta = ''
  let finishReason = ''
  const ttf = []
  while (true) {
    const { done, value } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })
    const lines = buffer.split(/\r?\n/)
    buffer = lines.pop() ?? ''
    for (const line of lines) {
      const trimmed = line.trim()
      if (!trimmed.startsWith('data:')) continue
      const payload = trimmed.slice(5).trim()
      if (!payload || payload === '[DONE]') continue
      let parsed
      try { parsed = JSON.parse(payload) } catch { continue }
      const choice = parsed.choices?.[0]
      const delta = choice?.delta?.content
      if (delta) {
        if (!firstDelta) ttf.push(Math.round(performance.now() - t0))
        if (!firstDelta) firstDelta = delta
        full += delta
        chunks += 1
      }
      if (choice?.finish_reason) finishReason = choice.finish_reason
    }
  }
  return {
    status: res.status,
    contentType,
    latencyMs: Math.round(performance.now() - t0),
    firstTokenMs: ttf[0] ?? null,
    chunks,
    chars: full.length,
    firstDelta,
    lastDelta: full.slice(-80),
    finishReason,
    full: full.slice(0, 800),
  }
}

const out = { model: MODEL, endpoint: ENDPOINT, keyPresent: Boolean(KEY) }
try {
  out.nonStream = await nonStream()
} catch (error) {
  out.nonStreamError = redact(error?.message || String(error))
}
try {
  out.stream = await streamTest()
} catch (error) {
  out.streamError = redact(error?.message || String(error))
}
console.log(JSON.stringify(out, null, 2))