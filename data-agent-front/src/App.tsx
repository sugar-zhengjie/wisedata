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
import BuddyPage from './pages/BuddyPage'
import CatalogVolumesPage from './pages/CatalogVolumesPage'
import SemanticMetricsPage from './pages/SemanticMetricsPage'
import SemanticDimensionsPage from './pages/SemanticDimensionsPage'
import SemanticEntitiesPage from './pages/SemanticEntitiesPage'
import SemanticBindingsPage from './pages/SemanticBindingsPage'
import SemanticDiscoverPage from './pages/SemanticDiscoverPage'
import GovernanceApprovalsPage from './pages/GovernanceApprovalsPage'
import PlatformJobsPage from './pages/PlatformJobsPage'
import HarnessEvalPage from './pages/HarnessEvalPage'
import PlatformCapabilitiesPage from './pages/PlatformCapabilitiesPage'
import DataQualityPage from './pages/DataQualityPage'
import UnitySemanticsPage from './pages/UnitySemanticsPage'
import TcCatalogPage from './pages/TcCatalogPage'
import SecurityGuardPage from './pages/SecurityGuardPage'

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
          <Route path="buddy" element={<BuddyPage />} />
          <Route path="catalog/volumes" element={<CatalogVolumesPage />} />
          <Route path="semantic/metrics" element={<SemanticMetricsPage />} />
          <Route path="semantic/dimensions" element={<SemanticDimensionsPage />} />
          <Route path="semantic/entities" element={<SemanticEntitiesPage />} />
          <Route path="semantic/bindings" element={<SemanticBindingsPage />} />
          <Route path="semantic/discover" element={<SemanticDiscoverPage />} />
          <Route path="governance/approvals" element={<GovernanceApprovalsPage />} />
          <Route path="platform/jobs" element={<PlatformJobsPage />} />
          <Route path="harness/eval" element={<HarnessEvalPage />} />
          <Route path="capabilities" element={<PlatformCapabilitiesPage />} />
          <Route path="quality/rules" element={<DataQualityPage />} />
          <Route path="unity/semantics" element={<UnitySemanticsPage />} />
          <Route path="catalog/tccatalog" element={<TcCatalogPage />} />
          <Route path="security/guardrails" element={<SecurityGuardPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}
