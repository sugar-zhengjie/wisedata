import { MinusCircleOutlined, PlusOutlined } from '@ant-design/icons'
import type { ReactNode } from 'react'
import { Alert, Button, Card, Input, Radio, Select, Space, Tooltip, Typography } from 'antd'
import {
  AGG_FUNCTIONS,
  EXECUTION_MODE_OPTIONS,
  FILTER_OPERATORS,
  type FilterCondition,
  type NodeExecutionMode,
  supportsStructuredConfig,
} from './etlNodeConfig'

export type UpstreamNodeOption = { key: string; label: string }

type Props = {
  nodeType?: string
  value: Record<string, unknown>
  onChange: (next: Record<string, unknown>) => void
  upstreamNodes: UpstreamNodeOption[]
}

export default function EtlNodeConfigPanel({ nodeType, value, onChange, upstreamNodes }: Props) {
  if (!supportsStructuredConfig(nodeType)) {
    return null
  }

  const patch = (partial: Record<string, unknown>) => onChange({ ...value, ...partial })

  const mode = (value.executionMode as NodeExecutionMode) || 'STRUCTURED'
  const modeMeta = EXECUTION_MODE_OPTIONS.find((o) => o.value === mode) ?? EXECUTION_MODE_OPTIONS[0]

  const t = (nodeType ?? '').toUpperCase()

  const modeSelector = (
    <Card
      size="small"
      title={
        <Tooltip title={modeMeta.hint}>
          <span>执行依据</span>
        </Tooltip>
      }
      style={{ marginBottom: 12 }}
    >
      <Select
        style={{ width: '100%' }}
        value={mode}
        options={EXECUTION_MODE_OPTIONS.map((o) => ({
          value: o.value,
          label: o.label,
          title: o.hint,
        }))}
        onChange={(v) => patch({ executionMode: v })}
      />
    </Card>
  )

  if (t === 'UNION_ROWS') {
    if (upstreamNodes.length < 2) {
      return (
        <>
          {modeSelector}
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            需至少两条上游连线后再配置纵向合并。
          </Typography.Text>
        </>
      )
    }
    const defaultKeys = upstreamNodes.map((u) => u.key)
    const inputKeys =
      Array.isArray(value.inputKeys) && (value.inputKeys as string[]).filter(Boolean).length >= 2
        ? (value.inputKeys as string[])
        : defaultKeys
    return (
      <>
        {modeSelector}
        <Card size="small" title="纵向合并 (UNION)" style={{ marginBottom: 12, opacity: mode === 'PROMPT' ? 0.5 : 1 }}>
          <Alert
            type="info"
            showIcon
            style={{ marginBottom: 10 }}
            message="按第一路上游的列结构对齐；其余路上游缺列补空。"
          />
          <MotionRow label="参与合并的上游（顺序即第一路优先）">
            <Select
              mode="multiple"
              style={{ width: '100%' }}
              value={inputKeys}
              onChange={(keys) => patch({ inputKeys: keys })}
              options={upstreamNodes.map((u) => ({ value: u.key, label: u.label }))}
            />
          </MotionRow>
        </Card>
      </>
    )
  }

  if (t === 'JOIN') {
    if (upstreamNodes.length < 2) {
      return (
        <>
          {modeSelector}
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            需两条上游连线后再配置左右表与关联键。
          </Typography.Text>
        </>
      )
    }
    const leftKey = (value.leftInputKey as string) || upstreamNodes[0]?.key || ''
    const rightKey = (value.rightInputKey as string) || upstreamNodes[1]?.key || ''
    return (
      <>
        {modeSelector}
        <Card size="small" title="关联设置" style={{ marginBottom: 12 }}>
        <Space direction="vertical" style={{ width: '100%' }} size={10}>
          <div>
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              关联方式
            </Typography.Text>
            <Select
              style={{ width: '100%', marginTop: 4 }}
              value={(value.joinType as string) || 'LEFT'}
              onChange={(v) => patch({ joinType: v })}
              options={[
                { value: 'LEFT', label: '左连接 (LEFT)' },
                { value: 'INNER', label: '内连接 (INNER)' },
                { value: 'RIGHT', label: '右连接 (RIGHT)' },
                { value: 'FULL', label: '全连接 (FULL)' },
              ]}
            />
          </div>
          <MotionRow label="左表（上游）">
            <Select
              style={{ width: '100%' }}
              value={leftKey}
              onChange={(v) => patch({ leftInputKey: v })}
              options={upstreamNodes.map((u) => ({ value: u.key, label: u.label }))}
            />
          </MotionRow>
          <MotionRow label="左表关联字段">
            <Input
              placeholder="如 order_id"
              value={(value.leftKeyColumn as string) ?? ''}
              onChange={(e) => patch({ leftKeyColumn: e.target.value })}
            />
          </MotionRow>
          <MotionRow label="右表（上游）">
            <Select
              style={{ width: '100%' }}
              value={rightKey}
              onChange={(v) => patch({ rightInputKey: v })}
              options={upstreamNodes.map((u) => ({ value: u.key, label: u.label }))}
            />
          </MotionRow>
          <MotionRow label="右表关联字段">
            <Input
              placeholder="如 customer_id"
              value={(value.rightKeyColumn as string) ?? ''}
              onChange={(e) => patch({ rightKeyColumn: e.target.value })}
            />
          </MotionRow>
        </Space>
      </Card>
      </>
    )
  }

  if (t === 'FILTER_ROWS') {
    const conditions = (value.conditions as FilterCondition[]) ?? [{ column: '', operator: '=', value: '' }]
    return (
      <>
        {modeSelector}
        <Card size="small" title="筛选条件" style={{ marginBottom: 12, opacity: mode === 'PROMPT' ? 0.5 : 1 }}>
        <Radio.Group
          value={(value.match as string) || 'ALL'}
          onChange={(e) => patch({ match: e.target.value })}
          style={{ marginBottom: 10 }}
        >
          <Radio value="ALL">全部满足 (AND)</Radio>
          <Radio value="ANY">满足任一 (OR)</Radio>
        </Radio.Group>
        {conditions.map((c, idx) => (
          <Space key={idx} style={{ display: 'flex', marginBottom: 8 }} align="start" wrap>
            <Input
              placeholder="字段名"
              style={{ width: 120 }}
              value={c.column}
              onChange={(e) => {
                const next = [...conditions]
                next[idx] = { ...c, column: e.target.value }
                patch({ conditions: next })
              }}
            />
            <Select
              style={{ width: 110 }}
              value={c.operator || '='}
              options={FILTER_OPERATORS}
              onChange={(op) => {
                const next = [...conditions]
                next[idx] = { ...c, operator: op }
                patch({ conditions: next })
              }}
            />
            <Input
              placeholder="值"
              style={{ width: 120 }}
              disabled={c.operator === 'is_null' || c.operator === 'is_not_null'}
              value={c.value}
              onChange={(e) => {
                const next = [...conditions]
                next[idx] = { ...c, value: e.target.value }
                patch({ conditions: next })
              }}
            />
            {conditions.length > 1 ? (
              <Button
                type="text"
                danger
                icon={<MinusCircleOutlined />}
                onClick={() => patch({ conditions: conditions.filter((_, i) => i !== idx) })}
              />
            ) : null}
          </Space>
        ))}
        <Button
          type="dashed"
          block
          icon={<PlusOutlined />}
          onClick={() => patch({ conditions: [...conditions, { column: '', operator: '=', value: '' }] })}
        >
          添加条件
        </Button>
      </Card>
      </>
    )
  }

  if (t === 'SELECT_COLUMNS') {
    const columns = (value.columns as string[]) ?? ['']
    return (
      <>
        {modeSelector}
        <Card size="small" title="列选择" style={{ marginBottom: 12, opacity: mode === 'PROMPT' ? 0.5 : 1 }}>
        <Select
          style={{ width: '100%', marginBottom: 8 }}
          value={(value.mode as string) || 'keep'}
          onChange={(v) => patch({ mode: v })}
          options={[
            { value: 'keep', label: '仅保留以下列' },
            { value: 'drop', label: '丢弃以下列' },
          ]}
        />
        {columns.map((col, idx) => (
          <Space key={idx} style={{ display: 'flex', marginBottom: 8 }}>
            <Input
              placeholder="列名"
              value={col}
              onChange={(e) => {
                const next = [...columns]
                next[idx] = e.target.value
                patch({ columns: next })
              }}
            />
            {columns.length > 1 ? (
              <Button
                type="text"
                danger
                icon={<MinusCircleOutlined />}
                onClick={() => patch({ columns: columns.filter((_, i) => i !== idx) })}
              />
            ) : null}
          </Space>
        ))}
        <Button type="dashed" block icon={<PlusOutlined />} onClick={() => patch({ columns: [...columns, ''] })}>
          添加列
        </Button>
      </Card>
      </>
    )
  }

  if (t === 'DEDUPLICATE') {
    const columns = (value.columns as string[]) ?? ['']
    return (
      <>
        {modeSelector}
        <Card size="small" title="去重" style={{ marginBottom: 12, opacity: mode === 'PROMPT' ? 0.5 : 1 }}>
        <MotionRow label="保留策略">
          <Select
            style={{ width: '100%' }}
            value={(value.keep as string) || 'FIRST'}
            onChange={(v) => patch({ keep: v })}
            options={[
              { value: 'FIRST', label: '保留第一条' },
              { value: 'LAST', label: '保留最后一条' },
            ]}
          />
        </MotionRow>
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          去重键字段
        </Typography.Text>
        {columns.map((col, idx) => (
          <Space key={idx} style={{ display: 'flex', marginBottom: 8, marginTop: 4 }}>
            <Input
              value={col}
              placeholder="列名"
              onChange={(e) => {
                const next = [...columns]
                next[idx] = e.target.value
                patch({ columns: next })
              }}
            />
            {columns.length > 1 ? (
              <Button
                type="text"
                danger
                icon={<MinusCircleOutlined />}
                onClick={() => patch({ columns: columns.filter((_, i) => i !== idx) })}
              />
            ) : null}
          </Space>
        ))}
        <Button type="dashed" block icon={<PlusOutlined />} onClick={() => patch({ columns: [...columns, ''] })}>
          添加字段
        </Button>
      </Card>
      </>
    )
  }

  if (t === 'GROUP_AGGREGATE') {
    const groupBy = (value.groupBy as string[]) ?? ['']
    const aggregates =
      (value.aggregates as { column: string; fn: string; alias?: string }[]) ?? [
        { column: '', fn: 'sum', alias: '' },
      ]
    return (
      <>
        {modeSelector}
        <Card size="small" title="分组聚合" style={{ marginBottom: 12, opacity: mode === 'PROMPT' ? 0.5 : 1 }}>
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          分组字段
        </Typography.Text>
        {groupBy.map((col, idx) => (
          <Space key={`g-${idx}`} style={{ display: 'flex', marginBottom: 8, marginTop: 4 }}>
            <Input
              value={col}
              placeholder="如 region"
              onChange={(e) => {
                const next = [...groupBy]
                next[idx] = e.target.value
                patch({ groupBy: next })
              }}
            />
            {groupBy.length > 1 ? (
              <Button
                type="text"
                danger
                icon={<MinusCircleOutlined />}
                onClick={() => patch({ groupBy: groupBy.filter((_, i) => i !== idx) })}
              />
            ) : null}
          </Space>
        ))}
        <Button
          type="dashed"
          block
          size="small"
          style={{ marginBottom: 12 }}
          onClick={() => patch({ groupBy: [...groupBy, ''] })}
        >
          添加分组字段
        </Button>
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          聚合指标
        </Typography.Text>
        {aggregates.map((a, idx) => (
          <Space key={`a-${idx}`} wrap style={{ marginTop: 8 }}>
            <Select
              style={{ width: 90 }}
              value={a.fn || 'sum'}
              options={AGG_FUNCTIONS.map((f) => ({ value: f, label: f }))}
              onChange={(fn) => {
                const next = [...aggregates]
                next[idx] = { ...a, fn }
                patch({ aggregates: next })
              }}
            />
            <Input
              placeholder="列"
              style={{ width: 100 }}
              value={a.column}
              onChange={(e) => {
                const next = [...aggregates]
                next[idx] = { ...a, column: e.target.value }
                patch({ aggregates: next })
              }}
            />
            <Input
              placeholder="别名（可选）"
              style={{ width: 100 }}
              value={a.alias ?? ''}
              onChange={(e) => {
                const next = [...aggregates]
                next[idx] = { ...a, alias: e.target.value }
                patch({ aggregates: next })
              }}
            />
            {aggregates.length > 1 ? (
              <Button
                type="text"
                danger
                icon={<MinusCircleOutlined />}
                onClick={() => patch({ aggregates: aggregates.filter((_, i) => i !== idx) })}
              />
            ) : null}
          </Space>
        ))}
        <Button
          type="dashed"
          block
          icon={<PlusOutlined />}
          style={{ marginTop: 8 }}
          onClick={() => patch({ aggregates: [...aggregates, { column: '', fn: 'sum', alias: '' }] })}
        >
          添加聚合
        </Button>
      </Card>
      </>
    )
  }

  if (t === 'ROW_TO_COLUMN') {
    const rowKeys = (value.rowKeys as string[]) ?? ['']
  return (
    <>
      {modeSelector}
      <Card size="small" title="行转列" style={{ marginBottom: 12, opacity: mode === 'PROMPT' ? 0.5 : 1 }}>
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          保留的行键字段（分组标识）
        </Typography.Text>
        {rowKeys.map((col, idx) => (
          <Space key={idx} style={{ display: 'flex', marginBottom: 8, marginTop: 4 }}>
            <Input
              placeholder="如 region"
              value={col}
              onChange={(e) => {
                const next = [...rowKeys]
                next[idx] = e.target.value
                patch({ rowKeys: next })
              }}
            />
            {rowKeys.length > 1 ? (
              <Button
                type="text"
                danger
                icon={<MinusCircleOutlined />}
                onClick={() => patch({ rowKeys: rowKeys.filter((_, i) => i !== idx) })}
              />
            ) : null}
          </Space>
        ))}
        <Button
          type="dashed"
          block
          size="small"
          style={{ marginBottom: 12 }}
          onClick={() => patch({ rowKeys: [...rowKeys, ''] })}
        >
          添加行键
        </Button>
        <MotionRow label="透视列（取值变新列名）">
          <Input
            value={(value.pivotColumn as string) ?? ''}
            onChange={(e) => patch({ pivotColumn: e.target.value })}
            placeholder="如 month"
          />
        </MotionRow>
        <MotionRow label="值列">
          <Input
            value={(value.valueColumn as string) ?? ''}
            onChange={(e) => patch({ valueColumn: e.target.value })}
            placeholder="如 amount"
          />
        </MotionRow>
        <MotionRow label="聚合函数">
          <Select
            style={{ width: '100%' }}
            value={(value.aggFunc as string) || 'SUM'}
            onChange={(v) => patch({ aggFunc: v })}
            options={['SUM', 'COUNT', 'AVG', 'MAX', 'MIN', 'FIRST'].map((f) => ({ value: f, label: f }))}
          />
        </MotionRow>
      </Card>
    </>
  )
  }

  if (t === 'COLUMN_TO_ROW') {
    const idColumns = (value.idColumns as string[]) ?? ['']
    const valueColumns = (value.valueColumns as string[]) ?? ['']
    return (
      <>
        {modeSelector}
        <Card size="small" title="列转行" style={{ marginBottom: 12, opacity: mode === 'PROMPT' ? 0.5 : 1 }}>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            保留标识列
          </Typography.Text>
          {idColumns.map((col, idx) => (
            <Space key={`id-${idx}`} style={{ display: 'flex', marginBottom: 8, marginTop: 4 }}>
              <Input
                value={col}
                placeholder="如 id"
                onChange={(e) => {
                  const next = [...idColumns]
                  next[idx] = e.target.value
                  patch({ idColumns: next })
                }}
              />
              {idColumns.length > 1 ? (
                <Button
                  type="text"
                  danger
                  icon={<MinusCircleOutlined />}
                  onClick={() => patch({ idColumns: idColumns.filter((_, i) => i !== idx) })}
                />
              ) : null}
            </Space>
          ))}
          <Button
            type="dashed"
            block
            size="small"
            style={{ marginBottom: 12 }}
            onClick={() => patch({ idColumns: [...idColumns, ''] })}
          >
            添加标识列
          </Button>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            待熔化列
          </Typography.Text>
          {valueColumns.map((col, idx) => (
            <Space key={`v-${idx}`} style={{ display: 'flex', marginBottom: 8, marginTop: 4 }}>
              <Input
                value={col}
                placeholder="如 jan"
                onChange={(e) => {
                  const next = [...valueColumns]
                  next[idx] = e.target.value
                  patch({ valueColumns: next })
                }}
              />
              {valueColumns.length > 1 ? (
                <Button
                  type="text"
                  danger
                  icon={<MinusCircleOutlined />}
                  onClick={() => patch({ valueColumns: valueColumns.filter((_, i) => i !== idx) })}
                />
              ) : null}
            </Space>
          ))}
          <Button
            type="dashed"
            block
            size="small"
            style={{ marginBottom: 12 }}
            onClick={() => patch({ valueColumns: [...valueColumns, ''] })}
          >
            添加熔化列
          </Button>
          <MotionRow label="属性名列名">
            <Input
              value={(value.attributeColumn as string) ?? 'attribute'}
              onChange={(e) => patch({ attributeColumn: e.target.value })}
            />
          </MotionRow>
          <MotionRow label="值列列名">
            <Input
              value={(value.valueColumn as string) ?? 'value'}
              onChange={(e) => patch({ valueColumn: e.target.value })}
            />
          </MotionRow>
        </Card>
      </>
    )
  }

  if (t === 'SORT_ROWS') {
    const orders =
      (value.orders as { column: string; direction: string }[]) ?? [{ column: '', direction: 'ASC' }]
    return (
      <>
        {modeSelector}
        <Card size="small" title="排序" style={{ marginBottom: 12, opacity: mode === 'PROMPT' ? 0.5 : 1 }}>
          {orders.map((o, idx) => (
            <Space key={idx} wrap style={{ marginBottom: 8 }}>
              <Input
                placeholder="字段名"
                style={{ width: 120 }}
                value={o.column}
                onChange={(e) => {
                  const next = [...orders]
                  next[idx] = { ...o, column: e.target.value }
                  patch({ orders: next })
                }}
              />
              <Select
                style={{ width: 100 }}
                value={o.direction || 'ASC'}
                onChange={(d) => {
                  const next = [...orders]
                  next[idx] = { ...o, direction: d }
                  patch({ orders: next })
                }}
                options={[
                  { value: 'ASC', label: '升序' },
                  { value: 'DESC', label: '降序' },
                ]}
              />
              {orders.length > 1 ? (
                <Button
                  type="text"
                  danger
                  icon={<MinusCircleOutlined />}
                  onClick={() => patch({ orders: orders.filter((_, i) => i !== idx) })}
                />
              ) : null}
            </Space>
          ))}
          <Button
            type="dashed"
            block
            icon={<PlusOutlined />}
            onClick={() => patch({ orders: [...orders, { column: '', direction: 'ASC' }] })}
          >
            添加排序字段
          </Button>
        </Card>
      </>
    )
  }

  if (t === 'MATRIX_TRANSPOSE') {
    return (
      <>
        {modeSelector}
        <Card size="small" title="矩阵转置" style={{ marginBottom: 12, opacity: mode === 'PROMPT' ? 0.5 : 1 }}>
          <Alert
            type="info"
            showIcon
            style={{ marginBottom: 12 }}
            message="原表每个字段变为一行，原每行数据变为一列。"
          />
          <MotionRow label="动态列标题字段（可选）">
            <Input
              placeholder="留空则用 row_1、row_2…"
              value={(value.headerColumn as string) ?? ''}
              onChange={(e) => patch({ headerColumn: e.target.value })}
            />
          </MotionRow>
        </Card>
      </>
    )
  }

  if (t === 'FILL_NULL' || t === 'REPLACE_VALUES') {
    const rules =
      (value.rules as { column: string; value?: string; from?: string; to?: string }[]) ?? [
        { column: '', value: '' },
      ]
    const isFill = t === 'FILL_NULL'
    return (
      <>
        {modeSelector}
        <Card
          size="small"
          title={isFill ? '空值填充' : '值替换'}
          style={{ marginBottom: 12, opacity: mode === 'PROMPT' ? 0.5 : 1 }}
        >
        {rules.map((r, idx) => (
          <Space key={idx} wrap style={{ marginBottom: 8 }}>
            <Input
              placeholder="列名"
              style={{ width: 100 }}
              value={r.column}
              onChange={(e) => {
                const next = [...rules]
                next[idx] = { ...r, column: e.target.value }
                patch({ rules: next })
              }}
            />
            {isFill ? (
              <Input
                placeholder="填充值"
                style={{ width: 120 }}
                value={r.value ?? ''}
                onChange={(e) => {
                  const next = [...rules]
                  next[idx] = { ...r, value: e.target.value }
                  patch({ rules: next })
                }}
              />
            ) : (
              <>
                <Input
                  placeholder="原值"
                  style={{ width: 90 }}
                  value={r.from ?? ''}
                  onChange={(e) => {
                    const next = [...rules]
                    next[idx] = { ...r, from: e.target.value }
                    patch({ rules: next })
                  }}
                />
                <Input
                  placeholder="新值"
                  style={{ width: 90 }}
                  value={r.to ?? ''}
                  onChange={(e) => {
                    const next = [...rules]
                    next[idx] = { ...r, to: e.target.value }
                    patch({ rules: next })
                  }}
                />
              </>
            )}
            {rules.length > 1 ? (
              <Button
                type="text"
                danger
                icon={<MinusCircleOutlined />}
                onClick={() => patch({ rules: rules.filter((_, i) => i !== idx) })}
              />
            ) : null}
          </Space>
        ))}
        <Button
          type="dashed"
          block
          icon={<PlusOutlined />}
          onClick={() =>
            patch({
              rules: [
                ...rules,
                isFill ? { column: '', value: '' } : { column: '', from: '', to: '' },
              ],
            })
          }
        >
          添加规则
        </Button>
      </Card>
      </>
    )
  }

  return modeSelector
}

function MotionRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
        {label}
      </Typography.Text>
      <div style={{ marginTop: 4 }}>{children}</div>
    </div>
  )
}