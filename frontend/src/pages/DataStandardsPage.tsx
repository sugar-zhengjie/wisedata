import { Button, Form, Input, InputNumber, Table, Tabs, message } from 'antd'
import { useEffect, useState } from 'react'
import { standardsApi } from '../api'
import type { StdCodeSet, StdField, StdUnit } from '../api/types'

export default function DataStandardsPage() {
  const [units, setUnits] = useState<StdUnit[]>([])
  const [fields, setFields] = useState<StdField[]>([])
  const [codeSets, setCodeSets] = useState<StdCodeSet[]>([])

  const load = () => {
    void standardsApi.listUnits().then(setUnits)
    void standardsApi.listFields().then(setFields)
    void standardsApi.listCodeSets().then(setCodeSets)
  }

  useEffect(() => {
    load()
  }, [])

  return (
    <Tabs
      items={[
        {
          key: 'units',
          label: '度量单位',
          children: (
            <>
              <Form layout="inline" onFinish={(v: StdUnit) => standardsApi.saveUnit(v).then(() => { message.success('已保存'); load() })}>
                <Form.Item name="code" rules={[{ required: true }]}><Input placeholder="code" /></Form.Item>
                <Form.Item name="name" rules={[{ required: true }]}><Input placeholder="名称" /></Form.Item>
                <Form.Item name="symbol"><Input placeholder="符号" /></Form.Item>
                <Form.Item name="scaleFactor" initialValue={1}><InputNumber placeholder="换算系数" /></Form.Item>
                <Button htmlType="submit" type="primary">添加</Button>
              </Form>
              <Table rowKey="id" style={{ marginTop: 12 }} dataSource={units} pagination={false} columns={[
                { title: 'Code', dataIndex: 'code' },
                { title: '名称', dataIndex: 'name' },
                { title: '符号', dataIndex: 'symbol' },
                { title: '系数', dataIndex: 'scaleFactor' },
              ]} />
            </>
          ),
        },
        {
          key: 'fields',
          label: '字段标准',
          children: (
            <>
              <Form layout="inline" onFinish={(v: StdField) => standardsApi.saveField(v).then(() => { message.success('已保存'); load() })}>
                <Form.Item name="code" rules={[{ required: true }]}><Input placeholder="code" /></Form.Item>
                <Form.Item name="name" rules={[{ required: true }]}><Input placeholder="名称" /></Form.Item>
                <Form.Item name="dataType"><Input placeholder="类型" /></Form.Item>
                <Form.Item name="piiLevel"><Input placeholder="PII" /></Form.Item>
                <Button htmlType="submit" type="primary">添加</Button>
              </Form>
              <Table rowKey="id" style={{ marginTop: 12 }} dataSource={fields} pagination={false} columns={[
                { title: 'Code', dataIndex: 'code' },
                { title: '名称', dataIndex: 'name' },
                { title: '类型', dataIndex: 'dataType' },
                { title: 'PII', dataIndex: 'piiLevel' },
              ]} />
            </>
          ),
        },
        {
          key: 'codes',
          label: '标准代码集',
          children: (
            <>
              <Form layout="inline" onFinish={(v: StdCodeSet) => standardsApi.saveCodeSet(v).then(() => { message.success('已保存'); load() })}>
                <Form.Item name="code" rules={[{ required: true }]}><Input placeholder="code" /></Form.Item>
                <Form.Item name="name" rules={[{ required: true }]}><Input placeholder="名称" /></Form.Item>
                <Button htmlType="submit" type="primary">添加</Button>
              </Form>
              <Table rowKey="id" style={{ marginTop: 12 }} dataSource={codeSets} pagination={false} columns={[
                { title: 'Code', dataIndex: 'code' },
                { title: '名称', dataIndex: 'name' },
              ]} />
            </>
          ),
        },
      ]}
    />
  )
}