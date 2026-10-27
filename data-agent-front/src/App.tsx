import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import AppLayout from './components/AppLayout'
import DashboardPage from './pages/DashboardPage'
import DatasourcesPage from './pages/DatasourcesPage'
import DatasetsPage from './pages/DatasetsPage'
import EtlFlowsPage from './pages/EtlFlowsPage'
import EtlFlowEditPage from './pages/EtlFlowEditPage'
import EtlJobsPage from './pages/EtlJobsPage'
import KnowledgeTermsPage from './pages/KnowledgeTermsPage'
import KnowledgeDocsPage from './pages/KnowledgeDocsPage'
import ModelsPage from './pages/ModelsPage'

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<AppLayout />}>
          <Route index element={<DashboardPage />} />
          <Route path="datasources" element={<DatasourcesPage />} />
          <Route path="datasets" element={<DatasetsPage />} />
          <Route path="etl/flows" element={<EtlFlowsPage />} />
          <Route path="etl/flows/:id" element={<EtlFlowEditPage />} />
          <Route path="etl/jobs" element={<EtlJobsPage />} />
          <Route path="knowledge/terms" element={<KnowledgeTermsPage />} />
          <Route path="knowledge/docs" element={<KnowledgeDocsPage />} />
          <Route path="models" element={<ModelsPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}
