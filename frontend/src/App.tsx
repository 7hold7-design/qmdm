//import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import { Toaster } from 'react-hot-toast';
import { AuthProvider } from './contexts/AuthContext';
import { useAuth } from './contexts/auth';
import { MainLayout } from './layouts/MainLayout';
import Login from './pages/Login';
import Dashboard from './pages/Dashboard';
import Analytics from './pages/Analytics';
import Devices from './pages/Devices';
import DeviceDetail from './pages/DeviceDetail';
// index.css подключён в main.tsx — здесь повторять импорт не нужно (см. §P5 плана).
import Configurations from './pages/Configurations';
import ConfigurationForm from './pages/ConfigurationForm';
import Applications from './pages/Applications';
import DeviceLogs from './pages/DeviceLogs';
import PushMessages from './pages/PushMessages';
import Groups from './pages/admin/Groups';
import UsersPage from './pages/admin/Users';
import CertificatesPage from './pages/admin/Certificates';
import Audit from './pages/Audit';
import Reports from './pages/Reports';
import SettingsPage from './pages/Settings';
import Geofences from './pages/Geofences';
import Alerts from './pages/Alerts';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 1000 * 60 * 5,
      retry: 1,
    },
  },
});

function ProtectedRoute({ children }: { children: React.ReactNode }) {
  const { token, isLoading } = useAuth();
  
  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center">
        <div className="text-center">
          <div className="w-16 h-16 border-4 border-primary-500 border-t-transparent rounded-full animate-spin mx-auto mb-4"></div>
          <p className="text-gray-600">Загрузка...</p>
        </div>
      </div>
    );
  }
  
  if (!token) {
    return <Navigate to="/login" replace />;
  }
  
  return <>{children}</>;
}

function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route path="/" element={
        <ProtectedRoute>
          <MainLayout>
            <Dashboard />
          </MainLayout>
        </ProtectedRoute>
      } />
      <Route path="/devices" element={
        <ProtectedRoute>
          <MainLayout>
            <Devices />
          </MainLayout>
        </ProtectedRoute>
      } />
      <Route path="/devices/:id" element={
        <ProtectedRoute>
          <MainLayout>
            <DeviceDetail />
          </MainLayout>
        </ProtectedRoute>
      } />
    
<Route path="/configurations" element={
  <ProtectedRoute>
    <MainLayout>
      <Configurations />
    </MainLayout>
  </ProtectedRoute>
} />
<Route path="/configurations/new" element={
  <ProtectedRoute>
    <MainLayout>
      <ConfigurationForm />
    </MainLayout>
  </ProtectedRoute>
} />
<Route path="/configurations/:id" element={
  <ProtectedRoute>
    <MainLayout>
      <ConfigurationForm />
    </MainLayout>
  </ProtectedRoute>
} />
<Route path="/applications" element={
  <ProtectedRoute>
    <MainLayout>
      <Applications />
    </MainLayout>
  </ProtectedRoute>
} />
<Route path="/logs" element={
  <ProtectedRoute>
    <MainLayout>
      <DeviceLogs />
    </MainLayout>
  </ProtectedRoute>
} />
<Route path="/admin/push" element={<ProtectedRoute> <MainLayout><PushMessages /></MainLayout></ProtectedRoute>} />
<Route path="/admin/groups" element={
  <ProtectedRoute>
    <MainLayout><Groups /></MainLayout>
  </ProtectedRoute>
} />
<Route path="/analytics" element={
  <ProtectedRoute>
    <MainLayout><Analytics /></MainLayout>
  </ProtectedRoute>
} />
<Route path="/reports" element={
  <ProtectedRoute>
    <MainLayout><Reports /></MainLayout>
  </ProtectedRoute>
} />
<Route path="/admin/audit" element={
  <ProtectedRoute>
    <MainLayout><Audit /></MainLayout>
  </ProtectedRoute>
} />
<Route path="/admin/users" element={
  <ProtectedRoute>
    <MainLayout><UsersPage /></MainLayout>
  </ProtectedRoute>
} />
<Route path="/admin/certificates" element={
  <ProtectedRoute>
    <MainLayout><CertificatesPage /></MainLayout>
  </ProtectedRoute>
} />
      {/* Настройки панели (несекретные параметры: источник тайлов карты) */}
      <Route path="/settings" element={
        <ProtectedRoute>
          <MainLayout><SettingsPage /></MainLayout>
        </ProtectedRoute>
      } />

      {/* Геозоны и оповещения (B2) */}
      <Route path="/geofences" element={
        <ProtectedRoute>
          <MainLayout><Geofences /></MainLayout>
        </ProtectedRoute>
      } />
      <Route path="/alerts" element={
        <ProtectedRoute>
          <MainLayout><Alerts /></MainLayout>
        </ProtectedRoute>
      } />


</Routes>

  );
}

function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AuthProvider>
          <AppRoutes />
          <Toaster 
            position="top-right"
containerStyle={{ zIndex: 99999 }}
            toastOptions={{
              duration: 4000,
              style: {
                // Токены темы — уведомления следуют светлой/тёмной схеме.
                background: 'var(--color-surface)',
                color: 'var(--color-gray-800)',
                boxShadow: '0 4px 6px -1px rgb(0 0 0 / 0.1)',
                borderRadius: '0.5rem',
                border: '1px solid var(--color-gray-200)',
              },
              success: {
                iconTheme: {
                  primary: '#10b981',
                  secondary: 'white',
                },
              },
              error: {
                iconTheme: {
                  primary: '#ef4444',
                  secondary: 'white',
                },
              },
            }}
          />
          
        </AuthProvider>
      </BrowserRouter>
   </QueryClientProvider>
  );
}

export default App;
