// 模拟 Android ModelClient 的 SSE 解析，确认是否能从 TeleAI 流里取到 content。
const KEY = process.env.TELEAI_KEY || ''
const ENDPOINT = 'https://api-maas.teleai.com.cn/v1/chat/completions'

const res = await fetch(ENDPOINT, {
  method: 'POST',
  headers: {
    'Content-Type': 'application/json',
    Accept: 'text/event-stream',
    Authorization: `Bearer ${KEY}`,
  },
  body: JSON.stringify({
    model: 'Xing4.1-Preview',
    messages: [
      { role: 'system', content: '你是 Ray，一个知识库与笔记问答助手。只依据下面给出的资料回答。' },
      { role: 'user', content: 'What' },
    ],
    stream: true,
  }),
})

const headers = Object.fromEntries(res.headers.entries())
const reader = res.body.getReader()
const decoder = new TextDecoder()
let buffer = ''
let full = ''
let finishReason = ''
let chunks = 0
let contentChunks = 0
let reasoningChunks = 0
let firstContent = ''
let firstContentLine = ''
let breakReason = ''
while (true) {
  const { done, value } = await reader.read()
  if (done) break
  buffer += decoder.decode(value, { stream: true })
  const lines = buffer.split(/\r?\n/)
  buffer = lines.pop() ?? ''
  for (const line of lines) {
    const trimmed = line.trim()
    if (!trimmed || trimmed.startsWith(':')) continue
    if (!trimmed.startsWith('data:')) continue
    const payload = trimmed.slice(5).trim()
    if (!payload) continue
    if (payload === '[DONE]') { breakReason = '[DONE]'; continue }
    let parsed
    try { parsed = JSON.parse(payload) } catch { continue }
    chunks += 1
    const choice = parsed.choices?.[0]
    const reason = choice?.finish_reason ?? ''
    if (reason) finishReason = reason
    const delta = choice?.delta
    const content = typeof delta?.content === 'string' ? delta.content : ''
    if (content) {
      contentChunks += 1
      if (!firstContent) { firstContent = content; firstContentLine = trimmed.slice(0, 300) }
      full += content
    }
    if (typeof delta?.reasoning_content === 'string' && delta.reasoning_content) reasoningChunks += 1
    if (reason) { breakReason = `finish_reason=${reason}`; break }
  }
  if (breakReason) break
}
console.log(JSON.stringify({
  status: res.status,
  headers,
  chunks,
  contentChunks,
  reasoningChunks,
  fullLength: full.length,
  full: full.slice(0, 500),
  finishReason,
  breakReason,
  firstContent,
  firstContentLine,
}, null, 2))