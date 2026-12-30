import { Alert, Button, Collapse, Space, Tag, Typography, message } from 'antd'
import type { AnalyticsProvenance, AnalyticsDegradeCode, ChartSpec } from '../../api/types'
import { buildAskVerifyHint } from './askResultVerify'

export type AskTrustPayload = {
  provenance?: AnalyticsProvenance
  sql?: string
  compareSql?: string
  degradeCode?: AnalyticsDegradeCode | string
  userMessage?: string
  mandatoryFilterApplied?: boolean
  rowPoliciesApplied?: boolean
  metricCode?: string
  metricName?: string
}

function copyText(text: string) {
  if (!text) return
  void navigator.clipboard.writeText(text).then(() => message.success('已复制'))
}

export default function AskTrustPanel({
  payload,
  chart,
}: {
  payload: AskTrustPayload
  chart?: ChartSpec
}) {
  const p = payload.provenance
  const dq = p?.dqStatus ?? 'OK'
  const verify = buildAskVerifyHint(chart, payload.sql)
  return (
    <div style={{ marginTop: 8 }}>
      <Alert
        type={verify.level === 'warning' ? 'warning' : 'info'}
        showIcon
        style={{ marginBottom: 12 }}
        message={verify.title}
        description={
          <ul style={{ margin: '8px 0 0', paddingLeft: 18 }}>
            {verify.bullets.map((b) => (
              <li key={b} style={{ marginBottom: 4 }}>
                <Typography.Text style={{ fontSize: 12 }}>{b}</Typography.Text>
              </li>
            ))}
          </ul>
        }
      />
      <Typography.Text strong>查询依据</Typography.Text>
      {dq !== 'OK' ? (
        <Alert
          type={dq === 'BLOCK' ? 'error' : 'warning'}
          showIcon
          style={{ marginTop: 8 }}
          message={dq === 'BLOCK' ? '数据质量阻断' : '数据质量提示'}
          description={(p?.dqMessages ?? []).join('；') || payload.userMessage}
        />
      ) : null}
      <Space wrap style={{ marginTop: 8 }}>
        {payload.metricName || p?.metricName ? (
          <Tag color="blue">{payload.metricName ?? p?.metricName}</Tag>
        ) : null}
        {p?.datasetName ? <Tag>{p.datasetName}</Tag> : null}
        {p?.warehouseTable ? <Tag color="default">表 {p.warehouseTable}</Tag> : null}
        {p?.verifiedMatch && p.verifiedMatch !== 'none' ? (
          <Tag color="green">已验证问法 · {p.verifiedMatch}</Tag>
        ) : null}
        {payload.mandatoryFilterApplied || p?.mandatoryFilterApplied ? (
          <Tag color="orange">必加过滤已应用</Tag>
        ) : null}
        {payload.rowPoliciesApplied || p?.rowPoliciesApplied ? <Tag>行级策略</Tag> : null}
      </Space>
      {p?.termHits?.length ? (
        <Typography.Paragraph type="secondary" style={{ marginBottom: 4, marginTop: 8 }}>
          术语命中：{p.termHits.map((t) => t.term).join('、')}
        </Typography.Paragraph>
      ) : null}
      {p?.dimensions?.length ? (
        <Typography.Paragraph type="secondary" style={{ marginBottom: 4 }}>
          维度：{p.dimensions.join('、')}
        </Typography.Paragraph>
      ) : null}
      <Collapse
        size="small"
        style={{ marginTop: 8 }}
        items={[
          {
            key: 'sql',
            label: '编译 SQL（只读）',
            children: (
              <>
                <Button size="small" onClick={() => copyText(payload.sql ?? '')}>
                  复制 SQL
                </Button>
                <pre
                  className="workbench-sql"
                  style={{
                    marginTop: 8,
                    padding: 8,
                    background: '#f5f5f5',
                    borderRadius: 4,
                    fontSize: 12,
                  }}
                >
                  {payload.sql || '（无）'}
                </pre>
                {payload.compareSql ? (
                  <>
                    <Typography.Text type="secondary">对比 SQL</Typography.Text>
                    <pre
                      className="workbench-sql"
                      style={{
                        marginTop: 4,
                        padding: 8,
                        background: '#f5f5f5',
                        borderRadius: 4,
                        fontSize: 12,
                      }}
                    >
                      {payload.compareSql}
                    </pre>
                  </>
                ) : null}
              </>
            ),
          },
        ]}
      />
    </div>
  )
}