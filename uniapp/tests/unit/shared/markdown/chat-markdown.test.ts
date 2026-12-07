import { describe, expect, it } from 'vitest'
import { renderMarkdown } from '@/shared/markdown/chat-markdown'

describe('shared/markdown/chat-markdown', () => {
  it('渲染标题与段落', () => {
    const html = renderMarkdown('# 标题\n\n正文')
    expect(html).toContain('<h1')
    expect(html).toContain('标题')
    expect(html).toContain('正文')
  })

  it('渲染围栏代码块并转义 HTML', () => {
    const html = renderMarkdown('```ts\nconst a = 1 < 2\n```')
    expect(html).toContain('<pre')
    expect(html).toContain('&lt;')
  })

  it('禁用原始 HTML 注入', () => {
    const html = renderMarkdown('<script>alert(1)</script>')
    expect(html).not.toContain('<script>')
  })

  it('空内容返回空字符串', () => {
    expect(renderMarkdown('')).toBe('')
  })
})
