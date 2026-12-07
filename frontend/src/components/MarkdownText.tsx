import ReactMarkdown from 'react-markdown'
import remarkGfm from 'remark-gfm'

/** Renders assistant replies as markdown (GFM tables, lists, fenced code) in the print-like house style. */
export function MarkdownText({ text }: { text: string }) {
  return (
    <div
      className="space-y-3 break-words text-[15px] leading-relaxed text-ink
        [&_a]:text-accent [&_a]:underline [&_a]:underline-offset-2
        [&_blockquote]:border-l-2 [&_blockquote]:border-rule [&_blockquote]:pl-4 [&_blockquote]:text-muted
        [&_code]:bg-mist [&_code]:px-1 [&_code]:py-0.5 [&_code]:font-mono [&_code]:text-[0.85em]
        [&_h1]:text-[20px] [&_h1]:font-bold [&_h1]:tracking-[-0.02em]
        [&_h2]:text-[16px] [&_h2]:font-bold [&_h2]:tracking-[-0.01em]
        [&_h3]:text-[14px] [&_h3]:font-semibold
        [&_hr]:border-rule
        [&_li]:my-1 [&_ol]:list-decimal [&_ol]:pl-5 [&_ul]:list-disc [&_ul]:pl-5
        [&_pre]:overflow-x-auto [&_pre]:border [&_pre]:border-rule [&_pre]:bg-mist [&_pre]:p-4 [&_pre]:text-[12px] [&_pre]:leading-relaxed
        [&_pre_code]:bg-transparent [&_pre_code]:p-0
        [&_table]:w-full [&_table]:border-collapse [&_table]:text-[13px]
        [&_td]:border [&_td]:border-rule [&_td]:px-3 [&_td]:py-1.5
        [&_th]:border [&_th]:border-rule [&_th]:px-3 [&_th]:py-1.5 [&_th]:text-left [&_th]:font-semibold"
    >
      <ReactMarkdown remarkPlugins={[remarkGfm]}>{text}</ReactMarkdown>
    </div>
  )
}
