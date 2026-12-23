// 抓取 TeleAI 流式原始 SSE，确认字段格式（key 从环境变量读取）。
const KEY = process.env.TELEAI_KEY || ''
const ENDPOINT = 'https://api-maas.teleai.com.cn/v1/chat/completions'
const MODEL = 'Xing4.1-Preview'

const res = await fetch(ENDPOINT, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${KEY}` },
  body: JSON.stringify({
    model: MODEL,
    messages: [
      { role: 'system', content: '你是 MindFlow 的流式测试助手，请用中文回答。' },
      { role: 'user', content: '请分三点说明「思维导图」对整理知识有什么帮助，每点不超过 20 字。' },
    ],
    stream: true,
    max_tokens: 4000,
    temperature: 0.3,
  }),
})

const out = {
  status: res.status,
  contentType: res.headers.get('content-type'),
  rawLines: [],
  chunks: 0,
  contentChars: 0,
  reasoningChars: 0,
  otherDeltaKeys: new Set(),
  finishReasons: [],
  usage: null,
  firstContent: '',
  full: '',
}

if (!res.ok) {
  out.body = (await res.text()).slice(0, 1000)
  console.log(JSON.stringify(out, null, 2))
  process.exit(0)
}

const reader = res.body.getReader()
const decoder = new TextDecoder()
let buffer = ''
let lineCount = 0
while (true) {
  const { done, value } = await reader.read()
  if (done) break
  buffer += decoder.decode(value, { stream: true })
  const lines = buffer.split(/\r?\n/)
  buffer = lines.pop() ?? ''
  for (const line of lines) {
    const trimmed = line.trim()
    if (!trimmed) continue
    lineCount += 1
    if (out.rawLines.length < 18) out.rawLines.push(trimmed.slice(0, 300))
    if (!trimmed.startsWith('data:')) continue
    const payload = trimmed.slice(5).trim()
    if (!payload || payload === '[DONE]') continue
    let parsed
    try { parsed = JSON.parse(payload) } catch { continue }
    out.chunks += 1
    const choice = parsed.choices?.[0]
    const delta = choice?.delta
    if (delta) {
      for (const key of Object.keys(delta)) out.otherDeltaKeys.add(key)
      if (typeof delta.content === 'string') {
        out.contentChars += delta.content.length
        out.full += delta.content
        if (!out.firstContent) out.firstContent = delta.content
      }
      if (typeof delta.reasoning_content === 'string') out.reasoningChars += delta.reasoning_content.length
      if (typeof delta.reasoning === 'string') out.reasoningChars += delta.reasoning.length
    }
    if (choice?.finish_reason) out.finishReasons.push(choice.finish_reason)
    if (parsed.usage) out.usage = parsed.usage
  }
}
out.otherDeltaKeys = [...out.otherDeltaKeys]
out.full = out.full.slice(0, 1000)
console.log(JSON.stringify(out, null, 2))