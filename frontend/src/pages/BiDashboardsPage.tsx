import { PlusOutlined, ReloadOutlined, RobotOutlined } from '@ant-design/icons'
import { Button, Card, Col, DatePicker, Drawer, Empty, Input, Modal, Popconfirm, Row, Select, Space, Spin, Table, Tag, Typography, message } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { biApi } from '../api'
import type { BiChartCard, BiDashboard } from '../api/types'
import BiProvenanceDrawer, { dataSourceKindLabel } from '../components/bi/BiProvenanceDrawer'
import BiChartView from '../components/workbench/BiChartView'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { formatDateTime } from '../utils/formatDateTime'

const CHART_TYPES = [
  { value: 'bar', label: '柱状图' },
  { value: 'bar_horizontal', label: '条形图' },
  { value: 'stacked_bar', label: '堆叠柱' },
  { value: 'line', label: '折线图' },
  { value: 'area', label: '面积图' },
  { value: 'pie', label: '饼图' },
  { value: 'rose', label: '玫瑰图' },
  { value: 'funnel', label: '漏斗图' },
  { value: 'radar', label: '雷达图' },
  { value: 'dual_axis', label: '双轴图' },
  { value: 'kpi', label: '指标卡' },
  { value: 'table', label: '表格' },
]

function reportIdsOf(board: BiDashboard) {
  return (board.items ?? []).map((item) => item.reportId).filter((id): id is number => id != null)
}

function rangeFromFilters(filters?: BiDashboard['filters']): [Dayjs, Dayjs] | null {
  if (!filters?.timeStart || !filters?.timeEnd) return null
  const start = dayjs(filters.timeStart)
  const end = dayjs(filters.timeEnd)
  if (!start.isValid() || !end.isValid()) return null
  return [start, end]
}

function parseDashboardRouteId(raw?: string): number | null {
  if (!raw) return null
  const n = Number(raw)
  return Number.isFinite(n) && n > 0 ? n : null
}

export default function BiDashboardsPage() {
  const navigate = useNavigate()
  const { dashboardId: dashboardIdParam } = useParams()
  const routeBoardId = parseDashboardRouteId(dashboardIdParam)

  const [dashboards, setDashboards] = useState<BiDashboard[]>([])
  const [reports, setReports] = useState<BiChartCard[]>([])
  const [current, setCurrent] = useState<BiDashboard | null>(null)
  const [loadingList, setLoadingList] = useState(true)
  const [loadingBoard, setLoadingBoard] = useState(false)
  const [createOpen, setCreateOpen] = useState(false)
  const [title, setTitle] = useState('')
  const [pickerOpen, setPickerOpen] = useState(false)
  const [picked, setPicked] = useState<number[]>([])
  const [reportQuery, setReportQuery] = useState('')
  const [range, setRange] = useState<[Dayjs, Dayjs] | null>(null)
  const [chartTypes, setChartTypes] = useState<Record<string, string>>({})
  const [aiOpen, setAiOpen] = useState(false)
  const [aiPrompt, setAiPrompt] = useState('')
  const [aiLoading, setAiLoading] = useState(false)
  const [trustCard, setTrustCard] = useState<BiChartCard | null>(null)
  const [patchPrompt, setPatchPrompt] = useState('')
  const [patchLoading, setPatchLoading] = useState(false)

  const loadList = () => {
    setLoadingList(true)
    void biApi
      .listDashboards()
      .then(setDashboards)
      .catch((e: unknown) => message.error(e instanceof Error ? e.message : '加载看板失败'))
      .finally(() => setLoadingList(false))
  }

  const loadReports = () => {
    void biApi.listCharts().then(setReports).catch(() => setReports([]))
  }

  const removeDashboard = (id: number) =>
    biApi.deleteDashboard(id).then(() => {
      message.success('已删除')
      loadList()
    }).catch((e: unknown) => message.error(e instanceof Error ? e.message : '删除失败'))

  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<BiDashboard>({
    onDeleteOne: (id) => biApi.deleteDashboard(id),
    onDeleteBatch: (ids) => biApi.deleteDashboardsBatch(ids),
    onAfter: () => loadList(),
    resetDeps: [dashboards.length],
    title: '批量删除所选看板？',
    description: (count) => `将删除 ${count} 块看板配置，已保存的报表不受影响。`,
  })

  useEffect(() => {
    loadList()
    loadReports()
    const onProjectChange = () => {
      loadList()
      loadReports()
      navigate('/bi/dashboards', { replace: true })
    }
    window.addEventListener('wisedata-project-change', onProjectChange)
    return () => window.removeEventListener('wisedata-project-change', onProjectChange)
  }, [navigate])

  useEffect(() => {
    if (routeBoardId == null) {
      setCurrent(null)
      return
    }
    let cancelled = false
    setLoadingBoard(true)
    setCurrent({ id: routeBoardId, title: '看板' })
    void biApi
      .getDashboard(routeBoardId)
      .then((board) => {
        if (cancelled) return
        setCurrent(board)
        setRange(rangeFromFilters(board.filters))
        setChartTypes({})
      })
      .catch((e: unknown) => {
        if (cancelled) return
        message.error(e instanceof Error ? e.message : '打开看板失败')
        navigate('/bi/dashboards', { replace: true })
      })
      .finally(() => {
        if (!cancelled) setLoadingBoard(false)
      })
    return () => {
      cancelled = true
    }
  }, [routeBoardId, navigate])

  const openBoard = (id: number) => {
    navigate(`/bi/dashboards/${id}`)
  }

  const backToList = () => {
    navigate('/bi/dashboards')
  }

  const applyFilters = (next: [Dayjs, Dayjs] | null) => {
    if (!current) return
    setLoadingBoard(true)
    setRange(next)
    void biApi
      .updateDashboard(current.id, {
        filters: {
          timeStart: next ? next[0].format('YYYY-MM-DD') : '',
          timeEnd: next ? next[1].format('YYYY-MM-DD') : '',
          filters: current.filters?.filters ?? [],
        },
      })
      .then((board) => {
        setCurrent(board)
        loadList()
      })
      .catch((e: unknown) => message.error(e instanceof Error ? e.message : '查询失败'))
      .finally(() => setLoadingBoard(false))
  }

  const typeOf = (card: BiChartCard) => chartTypes[card.id] ?? card.chart?.chartType ?? card.chartType ?? 'bar'

  const saveReports = (ids: number[], types: string[]) => {
    if (!current) return
    setLoadingBoard(true)
    void biApi
      .updateDashboard(current.id, { reportIds: ids, chartTypes: types })
      .then((board) => {
        setCurrent(board)
        setChartTypes({})
        setPickerOpen(false)
        setPicked([])
        loadList()
      })
      .catch((e: unknown) => message.error(e instanceof Error ? e.message : '保存报表失败'))
      .finally(() => setLoadingBoard(false))
  }

  const runAi = () => {
    const prompt = aiPrompt.trim()
    if (!prompt) {
      message.warning('说一下要哪些报表、什么图形')
      return
    }
    setAiLoading(true)
    void biApi
      .composeDashboard({ prompt, dashboardId: current?.id })
      .then((board) => {
        setAiOpen(false)
        setAiPrompt('')
        setChartTypes({})
        setRange(rangeFromFilters(board.filters))
        setCurrent(board)
        loadList()
        if (routeBoardId === board.id) {
          return
        }
        navigate(`/bi/dashboards/${board.id}`)
      })
      .catch((e: unknown) => message.error(e instanceof Error ? e.message : '生成看板失败'))
      .finally(() => setAiLoading(false))
  }

  const availableReports = useMemo(() => {
    const q = reportQuery.trim().toLowerCase()
    return reports.filter((report) => {
      if (!report.reportId) return false
      if (!q) return true
      return `${report.title ?? ''} ${report.question ?? ''}`.toLowerCase().includes(q)
    })
  }, [reports, reportQuery])

  const reportLabel = (id: number) => {
    const report = reports.find((item) => item.reportId === id)
    return report?.title || report?.question || `#${id}`
  }

  if (current) {
    const ids = reportIdsOf(current)
    return (
      <div>
        <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, marginBottom: 12 }}>
          <Space>
            <Button onClick={backToList}>返回看板列表</Button>
            <div>
              <Typography.Title level={4} style={{ margin: 0 }}>{current.title}</Typography.Title>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                创建时间：{formatDateTime(current.createdAt)}
              </Typography.Text>
            </div>
          </Space>
          <Popconfirm
            title="删除这块看板？"
            description="看板配置会删除，已保存的报表不受影响。"
            okText="删除"
            cancelText="取消"
            okButtonProps={{ danger: true }}
            onConfirm={() => void removeDashboard(current.id).then(() => backToList())}
          >
            <Button danger>删除看板</Button>
          </Popconfirm>
        </div>
        <Card size="small" style={{ marginBottom: 16 }}>
          <Space wrap>
            <DatePicker.RangePicker
              value={range}
              onChange={(value) => setRange(value && value[0] && value[1] ? [value[0], value[1]] : null)}
              allowClear
            />
            <Button type="primary" icon={<ReloadOutlined />} loading={loadingBoard} onClick={() => applyFilters(range)}>
              查询
            </Button>
            <Button onClick={() => applyFilters(null)}>重置</Button>
            <Typography.Text type="secondary">时间范围会作用到看板里的每一张报表</Typography.Text>
          </Space>
        </Card>
        <Card size="small" style={{ marginBottom: 12 }}>
          <Space.Compact style={{ width: '100%', maxWidth: 640 }}>
            <Input
              placeholder="例如：把第 2 块改成饼图"
              value={patchPrompt}
              onChange={(e) => setPatchPrompt(e.target.value)}
              onPressEnter={() => {
                if (!patchPrompt.trim() || !current) return
                setPatchLoading(true)
                void biApi
                  .patchDashboard(current.id, patchPrompt.trim())
                  .then((board) => {
                    setCurrent(board)
                    setPatchPrompt('')
                    message.success('已按描述更新看板')
                  })
                  .catch((e: unknown) => message.error(e instanceof Error ? e.message : '修改失败'))
                  .finally(() => setPatchLoading(false))
              }}
            />
            <Button
              loading={patchLoading}
              disabled={!patchPrompt.trim()}
              onClick={() => {
                if (!patchPrompt.trim() || !current) return
                setPatchLoading(true)
                void biApi
                  .patchDashboard(current.id, patchPrompt.trim())
                  .then((board) => {
                    setCurrent(board)
                    setPatchPrompt('')
                    message.success('已按描述更新看板')
                  })
                  .catch((e: unknown) => message.error(e instanceof Error ? e.message : '修改失败'))
                  .finally(() => setPatchLoading(false))
              }}
            >
              AI 改图
            </Button>
          </Space.Compact>
        </Card>
        <div style={{ marginBottom: 12 }}>
          <Space>
            <Button
              icon={<PlusOutlined />}
              onClick={() => {
                setPicked([])
                setReportQuery('')
                setPickerOpen(true)
              }}
            >
              添加报表
            </Button>
            <Button icon={<RobotOutlined />} onClick={() => { setAiPrompt(''); setAiOpen(true) }}>AI 生成</Button>
            <Link to="/bi/charts">去报表页</Link>
          </Space>
        </div>
        <Spin spinning={loadingBoard}>
          {(current.items ?? []).length === 0 ? (
            <Empty description="这块看板还是空的。从已保存的报表里加几张进来。" />
          ) : (
            <Row gutter={[16, 16]}>
              {(current.items ?? []).map((card, index) => {
                const type = typeOf(card)
                return (
                  <Col key={card.id} xs={24} lg={12}>
                    <Card
                      title={card.title || '报表'}
                      size="small"
                      extra={(
                        <Space wrap>
                          <Button size="small" type="link" onClick={() => setTrustCard(card)}>
                            溯源
                          </Button>
                          {dataSourceKindLabel(card.dataSourceKind) ? (
                            <Tag>{dataSourceKindLabel(card.dataSourceKind)}</Tag>
                          ) : null}
                          <Select
                            size="small"
                            value={type}
                            style={{ width: 108 }}
                            options={CHART_TYPES}
                            onChange={(value) => {
                              const nextTypes = (current.items ?? []).map(typeOf)
                              nextTypes[index] = value
                              saveReports(ids, nextTypes)
                            }}
                          />
                          <Button
                            size="small"
                            type="link"
                            danger
                            onClick={() => {
                              const nextIds = ids.slice()
                              const nextTypes = (current.items ?? []).map(typeOf)
                              nextIds.splice(index, 1)
                              nextTypes.splice(index, 1)
                              saveReports(nextIds, nextTypes)
                            }}
                          >
                            移除
                          </Button>
                        </Space>
                      )}
                    >
                      <Typography.Text type="secondary" style={{ fontSize: 12, display: 'block', marginBottom: 8 }}>
                        创建时间：{formatDateTime(card.createdAt)}
                      </Typography.Text>
                      {card.error ? <Typography.Text type="danger">{card.error}</Typography.Text> : null}
                      {card.chart ? <BiChartView chart={{ ...card.chart, chartType: type }} /> : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="这张报表还没有图" />}
                      {card.narrative ? <Typography.Paragraph type="secondary" style={{ marginTop: 8, marginBottom: 0 }}>{card.narrative}</Typography.Paragraph> : null}
                    </Card>
                  </Col>
                )
              })}
            </Row>
          )}
        </Spin>
        <Drawer
          title="添加报表"
          open={pickerOpen}
          onClose={() => setPickerOpen(false)}
          extra={(
            <Button
              type="primary"
              disabled={!picked.length}
              onClick={() => saveReports(
                [...ids, ...picked],
                [...(current.items ?? []).map(typeOf), ...picked.map((id) => reports.find((item) => item.reportId === id)?.chartType || 'bar')],
              )}
            >
              加入看板
            </Button>
          )}
        >
          <Input.Search
            placeholder="搜索报表，同一张可以多次添加"
            allowClear
            value={reportQuery}
            onChange={(e) => setReportQuery(e.target.value)}
            style={{ marginBottom: 12 }}
          />
          {picked.length > 0 ? (
            <div style={{ marginBottom: 12 }}>
              {picked.map((id, index) => (
                <Tag
                  key={`${id}-${index}`}
                  closable
                  onClose={(event) => {
                    event.preventDefault()
                    setPicked((prev) => prev.filter((_, i) => i !== index))
                  }}
                >
                  {reportLabel(id)}
                </Tag>
              ))}
            </div>
          ) : null}
          {availableReports.length === 0 ? (
            <Empty description="没有可添加的报表。先在 BI 报表里生成。" />
          ) : (
            availableReports.map((report) => (
              <div key={report.reportId} style={{ display: 'flex', justifyContent: 'space-between', gap: 8, marginBottom: 8 }}>
                <div style={{ minWidth: 0, flex: 1 }}>
                  <Typography.Text ellipsis>{report.title || report.question || `#${report.reportId}`}</Typography.Text>
                  <Typography.Text type="secondary" style={{ fontSize: 11, display: 'block' }}>
                    创建 {formatDateTime(report.createdAt)}
                  </Typography.Text>
                </div>
                <Button size="small" onClick={() => setPicked((prev) => [...prev, report.reportId!])}>添加</Button>
              </div>
            ))
          )}
        </Drawer>
        <Modal
          title={current ? '用 AI 重排这块看板' : '用 AI 生成看板'}
          open={aiOpen}
          okText="生成"
          confirmLoading={aiLoading}
          onCancel={() => setAiOpen(false)}
          onOk={runAi}
        >
          <Input.TextArea
            rows={4}
            value={aiPrompt}
            placeholder="例如：文件夹统计用柱状图和饼图各放一张，用户数量用折线图"
            onChange={(e) => setAiPrompt(e.target.value)}
          />
        </Modal>
        <BiProvenanceDrawer open={trustCard != null} onClose={() => setTrustCard(null)} card={trustCard} />
      </div>
    )
  }

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
        <Typography.Title level={4} style={{ margin: 0 }}>BI 看板</Typography.Title>
        <Space>
          <Button icon={<RobotOutlined />} onClick={() => { setAiPrompt(''); setAiOpen(true) }}>AI 生成看板</Button>
          <Button type="primary" icon={<PlusOutlined />} onClick={() => { setTitle(''); setCreateOpen(true) }}>
            新建看板
          </Button>
        </Space>
      </div>
      <Typography.Paragraph type="secondary">
        点击「打开」进入看板并添加报表；勾选多行可批量删除。顶部时间筛选进入看板后生效。
      </Typography.Paragraph>
      <Space wrap style={{ marginBottom: 12 }}>
        <Button icon={<ReloadOutlined />} onClick={loadList}>
          刷新
        </Button>
        {batchDeleteToolbar}
      </Space>
      <Spin spinning={loadingList}>
        {dashboards.length === 0 ? (
          <Empty description="还没有看板" />
        ) : (
          <Table
            rowKey="id"
            dataSource={dashboards}
            rowSelection={rowSelection}
            pagination={false}
            columns={[
              {
                title: '名称',
                dataIndex: 'title',
                render: (title: string, record) => (
                  <Button type="link" style={{ padding: 0 }} onClick={() => openBoard(record.id)}>
                    {title}
                  </Button>
                ),
              },
              {
                title: '报表数',
                dataIndex: 'itemCount',
                width: 100,
                render: (n: number | undefined) => n ?? 0,
              },
              {
                title: '创建时间',
                dataIndex: 'createdAt',
                width: 168,
                render: (v: string | undefined) => formatDateTime(v),
              },
              {
                title: '操作',
                key: 'actions',
                width: 160,
                render: (_, record) => (
                  <Space>
                    <Button size="small" onClick={() => openBoard(record.id)}>
                      打开
                    </Button>
                    <Popconfirm
                      title="删除这块看板？"
                      description="看板配置会删除，已保存的报表不受影响。"
                      okText="删除"
                      cancelText="取消"
                      okButtonProps={{ danger: true }}
                      onConfirm={() => void removeDashboard(record.id)}
                    >
                      <Button size="small" danger>
                        删除
                      </Button>
                    </Popconfirm>
                  </Space>
                ),
              },
            ]}
          />
        )}
      </Spin>
      <Modal
        title="新建看板"
        open={createOpen}
        okText="创建并进入"
        onCancel={() => setCreateOpen(false)}
        onOk={() => {
          const name = title.trim()
          if (!name) {
            message.warning('填写看板名称')
            return
          }
          void biApi.saveDashboard({ title: name, reportIds: [], filters: { filters: [] } }).then((saved) => {
            setCreateOpen(false)
            loadList()
            openBoard(saved.id)
          }).catch((e: unknown) => message.error(e instanceof Error ? e.message : '创建失败'))
        }}
      >
        <Input placeholder="例如：用户文件夹概览" value={title} onChange={(e) => setTitle(e.target.value)} />
      </Modal>
      <Modal
        title="用 AI 生成看板"
        open={aiOpen}
        okText="生成"
        confirmLoading={aiLoading}
        onCancel={() => setAiOpen(false)}
        onOk={runAi}
      >
        <Input.TextArea
          rows={4}
          value={aiPrompt}
          placeholder="例如：文件夹统计用柱状图和饼图各放一张，用户数量用折线图"
          onChange={(e) => setAiPrompt(e.target.value)}
        />
      </Modal>
    </div>
  )
}
