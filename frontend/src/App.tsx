import { Navigate, Route, Routes } from "react-router-dom";
import { AppLayout } from "./components/layout/AppLayout";
import { RequireAuth } from "./components/auth/RequireAuth";
import { LegalShell } from "./components/layout/LegalShell";
import { AuthPage } from "./pages/AuthPage";
import { GitHubWorkspacePage } from "./pages/GitHubWorkspacePage";
import { JobsPage } from "./pages/JobsPage";
import { HistoryPage } from "./pages/HistoryPage";
import { AnalyticsPage } from "./pages/AnalyticsPage";
import { VerificationAnalyticsPage } from "./pages/VerificationAnalyticsPage";
import { RiskDecisionPage } from "./pages/RiskDecisionPage";
import { AgentPerformancePage } from "./pages/AgentPerformancePage";
import { ReviewDetailPage } from "./pages/ReviewDetailPage";
import { PrivacyPage } from "./pages/PrivacyPage";
import { TermsPage } from "./pages/TermsPage";

export default function App() {
  return <Routes>
    <Route path="/login" element={<AuthPage mode="login"/>}/>
    <Route path="/register" element={<AuthPage mode="register"/>}/>
    <Route element={<RequireAuth/>}>
      <Route element={<AppLayout/>}>
        <Route path="/" element={<Navigate to="/github" replace/>}/>
        <Route path="/jobs" element={<JobsPage/>}/>
        <Route path="/history" element={<HistoryPage/>}/>
        <Route path="/analytics" element={<AnalyticsPage/>}/>
        <Route path="/analytics/verification" element={<VerificationAnalyticsPage/>}/>
        <Route path="/analytics/risk" element={<RiskDecisionPage/>}/>
        <Route path="/analytics/agents" element={<AgentPerformancePage/>}/>
        <Route path="/github" element={<GitHubWorkspacePage/>}/>
        <Route path="/jobs/:jobId" element={<ReviewDetailPage/>}/>
        <Route path="/reviews/:jobId" element={<ReviewDetailPage/>}/>
      </Route>
    </Route>
    <Route element={<LegalShell/>}>
      <Route path="/privacy" element={<PrivacyPage/>}/>
      <Route path="/terms" element={<TermsPage/>}/>
    </Route>
    <Route path="*" element={<Navigate to="/github" replace/>}/>
  </Routes>;
}
