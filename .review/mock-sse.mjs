import http from 'node:http'

const server = http.createServer((req, res) => {
  let body = ''
  req.on('data', (chunk) => { body += chunk })
  req.on('end', () => {
    console.log('REQ', req.method, req.url, body.slice(0, 400))
    if (!req.url.endsWith('/chat/completions')) {
      res.writeHead(404)
      res.end('not found')
      return
    }
    let parsed = {}
    try { parsed = JSON.parse(body || '{}') } catch { /* ignore */ }
    if (parsed.stream) {
      res.writeHead(200, {
        'Content-Type': 'text/event-stream; charset=utf-8',
        'Cache-Control': 'no-cache',
        Connection: 'keep-alive',
      })
      const chunks = [
        { choices: [{ index: 0, delta: { content: '', role: 'assistant' } }] },
        { choices: [{ index: 0, delta: { content: 'Hello' } }] },
        { choices: [{ index: 0, delta: { content: ' from mock' } }] },
        { choices: [{ index: 0, delta: {}, finish_reason: 'stop' }] },
      ]
      for (const chunk of chunks) res.write(`data: ${JSON.stringify(chunk)}\n\n`)
      res.end('data: [DONE]\n\n')
      return
    }
    res.writeHead(200, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({
      choices: [{ index: 0, message: { role: 'assistant', content: 'Hello from mock' }, finish_reason: 'stop' }],
    }))
  })
})

server.listen(8899, '0.0.0.0', () => console.log('mock SSE on 0.0.0.0:8899'))