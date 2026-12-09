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

  it('拦截危险链接协议与 KaTeX 不信任命令', () => {
    const html = renderMarkdown(
      '[点击](javascript:alert(1)) [载荷](data:text/html,<script>1</script>) $\\href{javascript:alert(1)}{x}$',
    )
    const lower = html.toLowerCase()
    expect(lower).not.toContain('<a ')
    expect(lower).not.toContain('href="javascript:')
    expect(lower).not.toContain('href="data:')
    expect(lower).not.toContain('<script>')
  })

  it('保留合法 https 链接与安全外链属性', () => {
    const html = renderMarkdown('[官网](https://wushij.com)')
    expect(html).toContain('href="https://wushij.com"')
    expect(html).toContain('rel="noopener noreferrer"')
  })

  it('空内容返回空字符串', () => {
    expect(renderMarkdown('')).toBe('')
  })

  it('超过 20KB 的超长代码块跳过 hljs 高亮并转义危险标签防 ReDoS', () => {
    const hugeCode = `${'const x = 1;\n'.repeat(2000)}<script>alert(1)</script>`
    expect(hugeCode.length).toBeGreaterThan(20_000)
    const html = renderMarkdown(`\`\`\`ts\n${hugeCode}\n\`\`\``)
    expect(html).toContain('<pre><code class="hljs">')
    expect(html).not.toContain('hljs-keyword')
    expect(html).toContain('&lt;script&gt;')
    expect(html).not.toContain('<script>')
  })
})
