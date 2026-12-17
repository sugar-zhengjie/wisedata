import { PlusOutlined, ReloadOutlined, RobotOutlined } from '@ant-design/icons'
import { Button, Card, Col, DatePicker, Drawer, Empty, Input, Modal, Row, Select, Space, Spin, Tag, Typography, message } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { biApi } from '../api'
import type { BiChartCard, BiDashboard } from '../api/types'
import BiChartView from '../components/buddy/BiChartView'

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

export default function BiDashboardsPage() {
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

  const loadList = () => {
    setLoadingList(true)
    void biApi
      .listDashboards()
      .then(setDashboards)
      .catch((e: unknown) => message.error(e instanceof Error ? e.message : '加载看板失败'))
      .finally(() => setLoadingList(false))
  }

  useEffect(() => {
    loadList()
    void biApi.listCharts().then(setReports).catch(() => setReports([]))
  }, [])

  const openBoard = (id: number) => {
    setLoadingBoard(true)
    setCurrent({ id, title: '看板' })
    void biApi
      .getDashboard(id)
      .then((board) => {
        setCurrent(board)
        setRange(rangeFromFilters(board.filters))
        setChartTypes({})
      })
      .catch((e: unknown) => {
        message.error(e instanceof Error ? e.message : '打开看板失败')
        setCurrent(null)
      })
      .finally(() => setLoadingBoard(false))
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
            <Button onClick={() => setCurrent(null)}>返回看板列表</Button>
            <Typography.Title level={4} style={{ margin: 0 }}>{current.title}</Typography.Title>
          </Space>
          <Button
            danger
            onClick={() => {
              void biApi.deleteDashboard(current.id).then(() => {
                setCurrent(null)
                loadList()
              })
            }}
          >
            删除看板
          </Button>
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
                        <Space>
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
                <Typography.Text ellipsis>{report.title || report.question || `#${report.reportId}`}</Typography.Text>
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
        先进入一块看板，再添加报表。顶部的时间筛选会一起作用到看板上的报表。
      </Typography.Paragraph>
      <Spin spinning={loadingList}>
        {dashboards.length === 0 ? (
          <Empty description="还没有看板" />
        ) : (
          <Row gutter={[16, 16]}>
            {dashboards.map((item) => (
              <Col key={item.id} xs={24} sm={12} lg={8}>
                <Card hoverable onClick={() => openBoard(item.id)} title={item.title}>
                  <Typography.Text type="secondary">{item.itemCount ?? 0} 张报表</Typography.Text>
                </Card>
              </Col>
            ))}
          </Row>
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
