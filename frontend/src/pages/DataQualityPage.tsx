import {
  Alert,
  Button,
  Card,
  Form,
  Input,
  InputNumber,
  Modal,
  Radio,
  Select,
  Space,
  Steps,
  Table,
  Tabs,
  Tag,
  message,
} from 'antd'
import { useEffect, useMemo, useState } from 'react'
import { datasetApi, etlApi, qualityApi } from '../api'
import QualityOverview from './QualityOverview'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'
import type {
  DqAlertSubscription,
  DqCheck,
  DqCheckView,
  DqMonitor,
  DqTemplate,
  DsDataset,
  DsDatasetColumn,
  EtlFlow,
} from '../api/types'

const ROLE_LABEL: Record<string, string> = {
  TABLE_OWNER: '表负责人',
  TASK_OWNER: '产出任务负责人',
  CUSTOM: '自定义',
}
const CHANNEL_LABEL: Record<string, string> = {
  IN_APP: '站内记录',
  EMAIL: '邮件',
  WECOM: '企业微信',
  WEBHOOK: 'Webhook',
}

const RATE_LABEL: Record<string, { label: string; extra: string }> = {
  NULL_RATE: { label: '缺失占比上限（%）', extra: '0 表示不允许空值或空白' },
  UNIQUENESS: { label: '不重复占比下限（%）', extra: '100 表示每个值只能出现一次' },
  NUMERIC: { label: '非数字占比上限（%）', extra: '0 表示非空值都必须是数字' },
  ROW_DUPLICATE: { label: '整行重复占比上限（%）', extra: '0 表示不允许两条完全相同的记录' },
  STALE_SHARE: { label: '过期占比上限（%）', extra: '0 表示不能有早于设定时间的记录' },
}

export default function DataQualityPage() {
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [columns, setColumns] = useState<DsDatasetColumn[]>([])
  const [flows, setFlows] = useState<EtlFlow[]>([])
  const [templates, setTemplates] = useState<DqTemplate[]>([])
  const [tab, setTab] = useState('overview')
  const [datasetId, setDatasetId] = useState<number>()
  const [monitors, setMonitors] = useState<DqMonitor[]>([])
  const [monitorId, setMonitorId] = useState<number>()
  const {
    records: checks,
    loading: checksLoading,
    pagination: checksPagination,
    reload: reloadChecks,
  } = usePagedList(
    (page, size) =>
      monitorId == null
        ? Promise.resolve({ total: 0, page: 1, size, records: [] as DqCheckView[] })
        : qualityApi.pageChecks(monitorId, { page, size }),
    [monitorId],
  )
  const {
    records: subs,
    loading: subsLoading,
    pagination: subsPagination,
    reload: reloadSubs,
  } = usePagedList(
    (page, size) =>
      monitorId == null
        ? Promise.resolve({ total: 0, page: 1, size, records: [] as DqAlertSubscription[] })
        : qualityApi.pageSubscriptions(monitorId, { page, size }),
    [monitorId],
  )
  const [ruleOpen, setRuleOpen] = useState(false)
  const [aiOpen, setAiOpen] = useState(false)
  const [aiText, setAiText] = useState('')
  const [aiLoading, setAiLoading] = useState(false)
  const [ruleType, setRuleType] = useState('NULL_RATE')
  const [monitorForm] = Form.useForm()
  const [ruleForm] = Form.useForm()
  const [subForm] = Form.useForm()

  const { rowSelection: checksRowSelection, batchDeleteToolbar: checksBatchDelete } =
    useListBatchDelete<DqCheckView>({
      onDeleteOne: (id) => qualityApi.deleteCheck(id),
      onAfter: reloadChecks,
      resetDeps: [monitorId],
    })
  const { rowSelection: subsRowSelection, batchDeleteToolbar: subsBatchDelete } =
    useListBatchDelete<DqAlertSubscription>({
      onDeleteOne: (id) => qualityApi.deleteSubscription(id),
      onAfter: reloadSubs,
      resetDeps: [monitorId],
    })

  const monitor = monitors.find((m) => m.id === monitorId)
  const template = templates.find((t) => t.type === ruleType)
  const step = !datasetId ? 0 : !monitorId ? 1 : checks.length === 0 ? 2 : 3

  const loadMonitors = async (id: number) => {
    const list = await qualityApi.monitors(id)
    setMonitors(list)
    setMonitorId((current) => (list.some((m) => m.id === current) ? current : list[0]?.id))
  }

  useEffect(() => {
    datasetApi.listWarehouse().then(setDatasets).catch((e) => message.error(String(e)))
    etlApi.listFlows().then(setFlows).catch(() => setFlows([]))
    qualityApi.templates().then(setTemplates).catch((e) => message.error(String(e)))
  }, [])

  useEffect(() => {
    if (!datasetId) {
      setColumns([])
      setMonitors([])
      setMonitorId(undefined)
      return
    }
    datasetApi.columns(datasetId).then(setColumns).catch((e) => message.error(String(e)))
    loadMonitors(datasetId).catch((e) => message.error(String(e)))
  }, [datasetId])

  const columnOptions = useMemo(
    () =>
      columns.map((c) => ({
        value: c.columnName,
        label: c.columnAlias ? `${c.columnAlias}（${c.columnName}）` : c.columnName,
      })),
    [columns],
  )

  const saveMonitor = async () => {
    const values = await monitorForm.validateFields()
    const saved = await qualityApi.saveMonitor({ ...values, datasetId, enabled: true })
    message.success('监控任务已保存')
    await loadMonitors(datasetId!)
    setMonitorId(saved.id)
    monitorForm.resetFields()
  }

  const openRule = () => {
    setRuleType('NULL_RATE')
    ruleForm.resetFields()
    ruleForm.setFieldsValue({ ruleType: 'NULL_RATE', severity: 'WEAK', thresholdPercent: 0 })
    setRuleOpen(true)
  }

  const patternKind = Form.useWatch('patternKind', ruleForm)

  const saveRule = async () => {
    const values = await ruleForm.validateFields()
    const body: Partial<DqCheck> = {
      ruleType: values.ruleType,
      columnName: values.columnName,
      severity: values.severity,
      minValue: values.minValue,
      maxValue: values.maxValue,
      enumValues: values.enumValues,
      maxLagHours: values.maxLagHours,
      enabled: true,
    }
    if (['NULL_RATE', 'UNIQUENESS', 'NUMERIC', 'ROW_DUPLICATE', 'STALE_SHARE'].includes(values.ruleType)) {
      body.threshold = Number(values.thresholdPercent) / 100
    }
    if (values.ruleType === 'ROW_COUNT') {
      body.threshold = values.rowCount
      body.maxValue = values.rowMax
    }
    if (values.ruleType === 'PATTERN') {
      body.enumValues = values.patternKind === 'CUSTOM' ? values.patternExpr : values.patternKind
    }
    if (values.ruleType === 'COLUMN_RELATION') {
      body.enumValues = `${values.operator}|${values.compareColumn}`
    }
    if (values.ruleType === 'CONDITIONAL_PRESENT') {
      body.enumValues = `${values.thenColumn}|${values.whenValues}`
    }
    if (values.ruleType === 'NOT_FUTURE') {
      body.maxLagHours = values.maxLagHours ?? 0
    }
    await qualityApi.saveCheck(monitorId!, body)
    message.success('规则已添加')
    setRuleOpen(false)
    reloadChecks()
  }

  const applyAi = async () => {
    setAiLoading(true)
    try {
      const result = await qualityApi.aiApply(monitorId!, aiText)
      if (!result.applied) {
        message.warning(result.message || '无法生成质量规则，未新增')
        return
      }
      message.success(result.message || '已应用')
      reloadChecks()
      setAiOpen(false)
      setAiText('')
    } finally {
      setAiLoading(false)
    }
  }

  const runNow = async () => {
    const runs = await qualityApi.run(monitorId!)
    const failed = runs.filter((r) => r.status !== 'PASS').length
    message.info(failed ? `执行完成，${failed} 条未通过` : '执行完成，全部通过')
    reloadChecks()
  }

  const fields = template?.fields ?? []

  const configPanel = (
    <>
      <p style={{ color: '#666', marginTop: 0 }}>
        先选定数据表，再为这张表建立监控任务、添加校验规则，并指定告警发给谁。
      </p>
      <Steps
        current={step}
        style={{ marginBottom: 24 }}
        items={[
          { title: '选择数据表' },
          { title: '监控任务' },
          { title: '添加规则' },
          { title: '告警订阅' },
        ]}
      />

      <Card title="1. 选择数据表" style={{ marginBottom: 16 }}>
        <div style={{ marginBottom: 8, color: '#666' }}>选择质量监控的数据表。</div>
        <Select
          showSearch
          optionFilterProp="label"
          placeholder="选择数据集"
          style={{ width: 420 }}
          value={datasetId}
          onChange={setDatasetId}
          options={datasets.map((d) => ({
            value: d.id,
            label: `${d.name}（${d.layer || '-'} / ${d.code}）`,
          }))}
        />
      </Card>

      <Card title="2. 新建 / 选择质量监控任务" style={{ marginBottom: 16 }}>
        <div style={{ marginBottom: 12, color: '#666' }}>
          设置质量监控的数据范围及触发方式。按时间增量时选择时间字段，只检查该字段最新一天的数据。
        </div>
        <Space style={{ marginBottom: 16 }} wrap>
          <Select
            placeholder="选择已有监控任务"
            style={{ width: 280 }}
            value={monitorId}
            disabled={!datasetId}
            onChange={setMonitorId}
            options={monitors.map((m) => ({ value: m.id, label: m.name }))}
          />
          {monitor && (
            <Tag>{monitor.dataScope === 'PARTITION' ? `增量 · ${monitor.partitionColumn}` : '全表'}</Tag>
          )}
          {monitor && <Tag>{monitor.triggerMode === 'AFTER_ETL' ? 'ETL 完成后触发' : '手动触发'}</Tag>}
          <Button disabled={!monitorId} onClick={runNow}>
            立即执行
          </Button>
          <Button danger disabled={!monitorId} onClick={async () => {
            await qualityApi.deleteMonitor(monitorId!)
            message.success('已删除')
            await loadMonitors(datasetId!)
          }}>
            删除任务
          </Button>
        </Space>
        <Form form={monitorForm} layout="inline" disabled={!datasetId} initialValues={{ dataScope: 'FULL', triggerMode: 'MANUAL' }}>
          <Form.Item name="name" rules={[{ required: true, message: '填写任务名称' }]}>
            <Input placeholder="任务名称，例如 订单日检" style={{ width: 200 }} />
          </Form.Item>
          <Form.Item name="dataScope">
            <Select
              style={{ width: 160 }}
              options={[
                { value: 'FULL', label: '全表' },
                { value: 'PARTITION', label: '按时间增量' },
              ]}
            />
          </Form.Item>
          <Form.Item shouldUpdate noStyle>
            {() =>
              monitorForm.getFieldValue('dataScope') === 'PARTITION' ? (
                <Form.Item name="partitionColumn" rules={[{ required: true, message: '选择时间字段' }]}>
                  <Select placeholder="时间字段" style={{ width: 180 }} options={columnOptions} />
                </Form.Item>
              ) : null
            }
          </Form.Item>
          <Form.Item name="triggerMode">
            <Select
              style={{ width: 180 }}
              options={[
                { value: 'MANUAL', label: '手动触发' },
                { value: 'AFTER_ETL', label: 'ETL 完成后触发' },
              ]}
            />
          </Form.Item>
          <Form.Item shouldUpdate noStyle>
            {() =>
              monitorForm.getFieldValue('triggerMode') === 'AFTER_ETL' ? (
                <Form.Item name="flowId" rules={[{ required: true, message: '选择产出任务' }]}>
                  <Select
                    placeholder="产出该表的 ETL"
                    style={{ width: 220 }}
                    options={flows.map((f) => ({ value: f.id, label: f.name }))}
                  />
                </Form.Item>
              ) : null
            }
          </Form.Item>
          <Button type="primary" disabled={!datasetId} onClick={saveMonitor}>
            新建任务
          </Button>
        </Form>
      </Card>

      <Card
        title="3. 添加规则"
        style={{ marginBottom: 16 }}
        extra={
          <Space wrap>
            <Button disabled={!monitorId} onClick={() => setAiOpen(true)}>
              AI 新增
            </Button>
            <Button type="primary" disabled={!monitorId} onClick={openRule}>
              从模板添加
            </Button>
            {checksBatchDelete}
          </Space>
        }
      >
        <div style={{ marginBottom: 12, color: '#666' }}>
          增加该质量监控任务下需要关注的质量校验规则。先看类型说明，再选择字段和标准。字段类规则按最多 500 行采样计算；表行数使用数据集上登记的行数。
        </div>
        <Table
          rowKey={(row) => String(row.check.id)}
          loading={checksLoading}
          dataSource={checks}
          pagination={checksPagination}
          rowSelection={monitorId ? checksRowSelection : undefined}
          locale={{ emptyText: monitorId ? '还没有规则' : '请先选择监控任务' }}
          columns={[
            { title: '规则', dataIndex: ['check', 'name'] },
            {
              title: '类型',
              render: (_, row) => templates.find((t) => t.type === row.check.ruleType)?.name || row.check.ruleType,
            },
            { title: '说明', dataIndex: 'summary' },
            {
              title: '级别',
              render: (_, row) => (row.check.severity === 'STRONG' ? <Tag color="red">强规则</Tag> : <Tag>弱规则</Tag>),
            },
            {
              title: '最近结果',
              render: (_, row) =>
                row.lastStatus ? (
                  <span>
                    <Tag color={row.lastStatus === 'PASS' ? 'green' : 'red'}>
                      {row.lastStatus === 'PASS' ? '通过' : '未通过'}
                    </Tag>
                    {row.lastDetail}
                  </span>
                ) : (
                  '未执行'
                ),
            },
            {
              title: '',
              render: (_, row) => (
                <Button
                  size="small"
                  danger
                  onClick={async () => {
                    await qualityApi.deleteCheck(row.check.id!)
                    reloadChecks()
                  }}
                >
                  删除
                </Button>
              ),
            },
          ]}
        />
      </Card>

      <Card
        title="4. 设置告警订阅方"
        extra={subsBatchDelete}
      >
        <div style={{ marginBottom: 12, color: '#666' }}>
          规则未通过时通知订阅对象，通常是表负责人或产出任务负责人。强规则还会在关联 ETL 开始前阻断作业。
        </div>
        <Form
          form={subForm}
          layout="inline"
          disabled={!monitorId}
          initialValues={{ subscriberRole: 'TABLE_OWNER', channel: 'IN_APP' }}
          onFinish={async (values) => {
            await qualityApi.saveSubscription(monitorId!, values)
            message.success('已添加订阅')
            subForm.resetFields()
            subForm.setFieldsValue({ subscriberRole: 'TABLE_OWNER', channel: 'IN_APP' })
            reloadSubs()
          }}
          style={{ marginBottom: 16 }}
        >
          <Form.Item name="subscriberRole">
            <Select
              style={{ width: 180 }}
              options={Object.entries(ROLE_LABEL).map(([value, label]) => ({ value, label }))}
            />
          </Form.Item>
          <Form.Item name="channel">
            <Select
              style={{ width: 140 }}
              options={Object.entries(CHANNEL_LABEL).map(([value, label]) => ({ value, label }))}
            />
          </Form.Item>
          <Form.Item name="target" rules={[{ required: true, message: '填写订阅对象' }]}>
            <Input placeholder="姓名、邮箱或 Webhook 地址" style={{ width: 260 }} />
          </Form.Item>
          <Button type="primary" htmlType="submit" disabled={!monitorId}>
            添加订阅
          </Button>
        </Form>
        <Table
          rowKey="id"
          loading={subsLoading}
          dataSource={subs}
          pagination={subsPagination}
          rowSelection={monitorId ? subsRowSelection : undefined}
          columns={[
            { title: '对象角色', dataIndex: 'subscriberRole', render: (v: string) => ROLE_LABEL[v] || v },
            { title: '渠道', dataIndex: 'channel', render: (v: string) => CHANNEL_LABEL[v] || v },
            { title: '订阅对象', dataIndex: 'target' },
            {
              title: '',
              render: (_, row) => (
                <Button
                  size="small"
                  danger
                  onClick={async () => {
                    await qualityApi.deleteSubscription(row.id!)
                    reloadSubs()
                  }}
                >
                  删除
                </Button>
              ),
            },
          ]}
        />
      </Card>

      <Modal
        title="从模板添加规则"
        open={ruleOpen}
        onCancel={() => setRuleOpen(false)}
        onOk={saveRule}
        okText="添加"
        destroyOnClose
      >
        <Form form={ruleForm} layout="vertical">
          <Form.Item name="ruleType" label="检查逻辑" rules={[{ required: true }]}>
            <Select
              options={['完整性', '唯一性', '准确性', '有效性', '一致性', '时效性']
                .map((dimension) => ({
                  label: dimension,
                  options: templates
                    .filter((t) => t.dimension === dimension)
                    .map((t) => ({ value: t.type, label: t.name })),
                }))
                .filter((group) => group.options.length > 0)}
              onChange={(v) => {
                setRuleType(v)
                ruleForm.setFieldValue('ruleType', v)
              }}
            />
          </Form.Item>
          {template && <Alert type="info" showIcon message={template.name} description={template.explanation} style={{ marginBottom: 16 }} />}
          {fields.includes('column') && (
            <Form.Item
              name="columnName"
              label={ruleType === 'COLUMN_RELATION' ? '左侧字段' : ruleType === 'CONDITIONAL_PRESENT' ? '触发字段' : '检查字段'}
              rules={[{ required: true, message: '选择字段' }]}
            >
              <Select options={columnOptions} placeholder="选择字段" />
            </Form.Item>
          )}
          {RATE_LABEL[ruleType] && (
            <Form.Item
              name="thresholdPercent"
              label={RATE_LABEL[ruleType].label}
              rules={[{ required: true, message: '填写比例' }]}
              extra={RATE_LABEL[ruleType].extra}
            >
              <InputNumber min={0} max={100} style={{ width: '100%' }} />
            </Form.Item>
          )}
          {fields.includes('minValue') && (
            <Form.Item name="minValue" label="最小值（含）">
              <InputNumber style={{ width: '100%' }} />
            </Form.Item>
          )}
          {fields.includes('maxValue') && (
            <Form.Item name="maxValue" label="最大值（含）">
              <InputNumber style={{ width: '100%' }} />
            </Form.Item>
          )}
          {fields.includes('lengthMin') && (
            <Form.Item
              name="minValue"
              label="最短字符数"
              dependencies={['maxValue']}
              rules={[
                ({ getFieldValue }) => ({
                  validator(_, value) {
                    if (value == null && getFieldValue('maxValue') == null) {
                      return Promise.reject(new Error('至少填写最短或最长'))
                    }
                    return Promise.resolve()
                  },
                }),
              ]}
            >
              <InputNumber min={0} style={{ width: '100%' }} />
            </Form.Item>
          )}
          {fields.includes('lengthMax') && (
            <Form.Item name="maxValue" label="最长字符数">
              <InputNumber min={0} style={{ width: '100%' }} />
            </Form.Item>
          )}
          {fields.includes('rowMin') && (
            <Form.Item name="rowCount" label="最少行数" rules={[{ required: true, message: '填写行数' }]}>
              <InputNumber min={1} style={{ width: '100%' }} />
            </Form.Item>
          )}
          {fields.includes('rowMax') && (
            <Form.Item name="rowMax" label="最多行数" extra="不填则不设上限">
              <InputNumber min={1} style={{ width: '100%' }} />
            </Form.Item>
          )}
          {fields.includes('enumValues') && (
            <Form.Item name="enumValues" label="允许的取值" rules={[{ required: true, message: '填写取值' }]} extra="多个值用逗号分隔">
              <Input placeholder="待支付,已支付,已取消" />
            </Form.Item>
          )}
          {fields.includes('pattern') && (
            <>
              <Form.Item name="patternKind" label="格式" rules={[{ required: true, message: '选择格式' }]}>
                <Select
                  options={[
                    { value: 'EMAIL', label: '邮箱' },
                    { value: 'MOBILE', label: '手机号' },
                    { value: 'ID_CN', label: '身份证号' },
                    { value: 'DATE', label: '日期' },
                    { value: 'INTEGER', label: '整数' },
                    { value: 'CUSTOM', label: '自定义表达式' },
                  ]}
                />
              </Form.Item>
              {patternKind === 'CUSTOM' && (
                <Form.Item name="patternExpr" label="表达式" rules={[{ required: true, message: '填写表达式' }]} extra="按正则匹配，空值不在这条规则里计">
                  <Input placeholder="例如 ^[A-Z]{2}\d{6}$" />
                </Form.Item>
              )}
            </>
          )}
          {fields.includes('relation') && (
            <>
              <Form.Item name="operator" label="关系" rules={[{ required: true, message: '选择关系' }]}>
                <Select
                  options={[
                    { value: 'LTE', label: '小于或等于对侧字段' },
                    { value: 'GTE', label: '大于或等于对侧字段' },
                    { value: 'EQ', label: '等于对侧字段' },
                    { value: 'NE', label: '不等于对侧字段' },
                  ]}
                />
              </Form.Item>
              <Form.Item name="compareColumn" label="对侧字段" rules={[{ required: true, message: '选择字段' }]}>
                <Select options={columnOptions} placeholder="选择字段" />
              </Form.Item>
            </>
          )}
          {fields.includes('conditional') && (
            <>
              <Form.Item name="whenValues" label="触发取值" rules={[{ required: true, message: '填写取值' }]} extra="触发字段等于这些值时才检查，多个用逗号分隔">
                <Input placeholder="已发货,已完成" />
              </Form.Item>
              <Form.Item name="thenColumn" label="此时必填的字段" rules={[{ required: true, message: '选择字段' }]}>
                <Select options={columnOptions} placeholder="选择字段" />
              </Form.Item>
            </>
          )}
          {fields.includes('maxLagHours') && (
            <Form.Item name="maxLagHours" label={ruleType === 'STALE_SHARE' ? '超过多少小时算过期' : '最新时间允许落后（小时）'} rules={[{ required: true, message: '填写小时数' }]}>
              <InputNumber min={1} style={{ width: '100%' }} />
            </Form.Item>
          )}
          {fields.includes('futureHours') && (
            <Form.Item name="maxLagHours" label="允许超前（小时）" extra="0 表示不能晚于当前时间">
              <InputNumber min={0} style={{ width: '100%' }} />
            </Form.Item>
          )}
          <Form.Item name="severity" label="不通过时">
            <Radio.Group>
              <Radio value="STRONG">强规则，阻断关联的 ETL</Radio>
              <Radio value="WEAK">弱规则，只告警</Radio>
            </Radio.Group>
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title="AI 新增规则"
        open={aiOpen}
        onCancel={() => setAiOpen(false)}
        onOk={applyAi}
        okText="生成并应用"
        confirmLoading={aiLoading}
      >
        <p style={{ color: '#666' }}>
          用一段话描述要检查的内容。能解析出规则就写入当前监控任务；解析不出来不会新增任何规则。
        </p>
        <Input.TextArea
          rows={5}
          value={aiText}
          onChange={(e) => setAiText(e.target.value)}
          placeholder="例如：订单号不能空且不能重复；金额在 0 到 100 万；已发货时发货时间必填；下单时间不能晚于支付时间，也不能是未来时间。"
        />
      </Modal>
    </>
  )

  return (
    <div className="dq-page">
      <style>{`
        .dq-page { min-height: 100%; background: #f5f5f5; }
        .dq-page-head {
          background: #fff;
          padding: 16px 24px 0;
        }
        .dq-page-head h2 { margin: 0; font-size: 18px; line-height: 28px; }
        .dq-page .ant-tabs-nav { margin: 0; background: #fff; padding: 0 24px; }
        .dq-page .ant-tabs-content-holder { padding: 16px 24px 24px; }
      `}</style>
      <div className="dq-page-head">
        <h2>数据质量</h2>
      </div>
      <Tabs
        activeKey={tab}
        onChange={setTab}
        items={[
          {
            key: 'overview',
            label: '质量概览',
            children: (
              <QualityOverview
                onConfigure={(id) => {
                  setDatasetId(id)
                  setTab('config')
                }}
              />
            ),
          },
          { key: 'config', label: '监控配置', children: configPanel },
        ]}
      />
    </div>
  )
}
