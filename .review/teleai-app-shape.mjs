// 按 MindFlow 实际请求体（不传 max_tokens）测试 TeleAI 流式输出。
const KEY = process.env.TELEAI_KEY || ''
const ENDPOINT = 'https://api-maas.teleai.com.cn/v1/chat/completions'
const MODEL = 'Xing4.1-Preview'

async function run(label, messages) {
  const t0 = performance.now()
  const res = await fetch(ENDPOINT, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${KEY}` },
    body: JSON.stringify({ model: MODEL, messages, stream: true }),
  })
  if (!res.ok) return { label, status: res.status, body: (await res.text()).slice(0, 500) }
  const reader = res.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let content = ''
  let reasoning = ''
  let firstContentMs = null
  let firstReasoningMs = null
  let finish = ''
  let usage = null
  let chunks = 0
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
      chunks += 1
      const choice = parsed.choices?.[0]
      const delta = choice?.delta
      if (delta?.content) {
        if (firstContentMs === null) firstContentMs = Math.round(performance.now() - t0)
        content += delta.content
      }
      if (delta?.reasoning_content) {
        if (firstReasoningMs === null) firstReasoningMs = Math.round(performance.now() - t0)
        reasoning += delta.reasoning_content
      }
      if (choice?.finish_reason) finish = choice.finish_reason
      if (parsed.usage) usage = parsed.usage
    }
  }
  return {
    label,
    status: res.status,
    totalMs: Math.round(performance.now() - t0),
    firstReasoningMs,
    firstContentMs,
    reasoningChars: reasoning.length,
    contentChars: content.length,
    chunks,
    finish,
    usage,
    content: content.slice(0, 600),
  }
}

const out = []
out.push(await run('simple', [
  { role: 'system', content: '你是 MindFlow 的助手，请用中文回答。' },
  { role: 'user', content: '用一句话介绍思维导图。' },
]))
out.push(await run('kb-qa-shape', [
  { role: 'system', content: '你是知识库问答助手。请依据下面的资料回答，并在句末用 [1] 标注引用。资料：[1] 思维导图通过中心主题、分支和关键词组织信息，帮助建立知识结构。' },
  { role: 'user', content: '请用三句话说明思维导图如何帮助整理知识，并标注引用。' },
]))
console.log(JSON.stringify(out, null, 2))