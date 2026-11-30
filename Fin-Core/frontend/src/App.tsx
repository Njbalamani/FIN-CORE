import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Layout } from './components/Layout';
import { ProtectedRoute } from './components/ProtectedRoute';
import { AuthProvider } from './lib/auth';
import { Accounts } from './pages/Accounts';
import { Administration } from './pages/Administration';
import { Dashboard } from './pages/Dashboard';
import { FraudMonitoring } from './pages/FraudMonitoring';
import { Landing } from './pages/Landing';
import { Ledger } from './pages/Ledger';
import { Login } from './pages/Login';
import { Payments } from './pages/Payments';
import { Reconciliation } from './pages/Reconciliation';
import { Reports } from './pages/Reports';
import { Settings } from './pages/Settings';
import { Transactions } from './pages/Transactions';

export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route path="/" element={<Landing />} />
          <Route path="/login" element={<Login />} />
          <Route element={<ProtectedRoute />}>
            <Route element={<Layout />}>
              <Route path="/dashboard" element={<Dashboard />} />
              <Route path="/accounts" element={<Accounts />} />
              <Route path="/transactions" element={<Transactions />} />
              <Route path="/payments" element={<Payments />} />
              <Route element={<ProtectedRoute area="ledger" />}>
                <Route path="/ledger" element={<Ledger />} />
              </Route>
              <Route element={<ProtectedRoute area="reconciliation" />}>
                <Route path="/reconciliation" element={<Reconciliation />} />
              </Route>
              <Route element={<ProtectedRoute area="reports" />}>
                <Route path="/reports" element={<Reports />} />
              </Route>
              <Route element={<ProtectedRoute area="risk" />}>
                <Route path="/risk" element={<FraudMonitoring />} />
              </Route>
              <Route element={<ProtectedRoute area="admin" />}>
                <Route path="/admin" element={<Administration />} />
              </Route>
              <Route path="/settings" element={<Settings />} />
              <Route path="*" element={<Navigate to="/dashboard" replace />} />
            </Route>
          </Route>
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}
