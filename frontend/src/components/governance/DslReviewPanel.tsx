import { Alert, Typography } from 'antd'
import type { GovApprovalReviewView } from '../../api/types'

type Props = {
  review: GovApprovalReviewView | null
  loading?: boolean
}

export default function DslReviewPanel({ review, loading }: Props) {
  if (loading) {
    return <Typography.Text type="secondary">加载 DSL 预览…</Typography.Text>
  }
  if (!review) {
    return null
  }
  return (
    <div>
      {review.title ? (
        <Typography.Paragraph strong style={{ marginBottom: 8 }}>
          {review.title}
        </Typography.Paragraph>
      ) : null}
      {review.compileNote ? (
        <Alert type="info" showIcon style={{ marginBottom: 12 }} message={review.compileNote} />
      ) : null}
      {review.dslJson ? (
        <>
          <Typography.Text type="secondary">AnalyticsQuery DSL</Typography.Text>
          <pre
            style={{
              marginTop: 8,
              marginBottom: 16,
              padding: 12,
              background: '#fafafa',
              borderRadius: 8,
              fontSize: 12,
              maxHeight: 280,
              overflow: 'auto',
            }}
          >
            {review.dslJson}
          </pre>
        </>
      ) : null}
      {review.sqlPreview ? (
        <>
          <Typography.Text type="secondary">编译 SQL（只读预览，含行级/必加过滤）</Typography.Text>
          <pre
            style={{
              marginTop: 8,
              padding: 12,
              background: '#f6ffed',
              borderRadius: 8,
              fontSize: 12,
              maxHeight: 220,
              overflow: 'auto',
            }}
          >
            {review.sqlPreview}
          </pre>
        </>
      ) : null}
    </div>
  )
}