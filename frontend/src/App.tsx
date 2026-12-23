import { lazy, Suspense } from 'react';
//import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import { Toaster } from 'react-hot-toast';
import ErrorBoundary from './components/ErrorBoundary';
import ScrollToTop from './components/ScrollToTop';
import { AuthProvider } from './contexts/AuthContext';
import { useAuth } from './contexts/auth';
import { MainLayout } from './layouts/MainLayout';
import { PageLoader } from './components/ui/PageLoader';
// Страницы загружаются лениво (`React.lazy`): в начальный бандл попадает только
// оболочка (провайдеры + экран входа), остальное подгружается по маршруту.
// Это уменьшает размер стартовых чанков и ускоряет первую отрисовку.
// index.css подключён в main.tsx — здесь повторять импорт не нужно (см. §P5 плана).
const Login = lazy(() => import('./pages/Login'));
const TotpSetup = lazy(() => import('./pages/TotpSetup'));
const Profile = lazy(() => import('./pages/Profile'));
const Dashboard = lazy(() => import('./pages/Dashboard'));
const Analytics = lazy(() => import('./pages/Analytics'));
const Devices = lazy(() => import('./pages/Devices'));
const DeviceDetail = lazy(() => import('./pages/DeviceDetail'));
const Configurations = lazy(() => import('./pages/Configurations'));
const ConfigurationForm = lazy(() => import('./pages/ConfigurationForm'));
const Applications = lazy(() => import('./pages/Applications'));
const DeviceLogs = lazy(() => import('./pages/DeviceLogs'));
const PushMessages = lazy(() => import('./pages/PushMessages'));
const Messages = lazy(() => import('./pages/Messages'));
const Groups = lazy(() => import('./pages/admin/Groups'));
const GroupQr = lazy(() => import('./pages/admin/GroupQr'));
const UsersPage = lazy(() => import('./pages/admin/Users'));
const CertificatesPage = lazy(() => import('./pages/admin/Certificates'));
const Audit = lazy(() => import('./pages/Audit'));
const Reports = lazy(() => import('./pages/Reports'));
const SettingsPage = lazy(() => import('./pages/Settings'));
const Geofences = lazy(() => import('./pages/Geofences'));
const Alerts = lazy(() => import('./pages/Alerts'));
const PointMap = lazy(() => import('./pages/PointMap'));
const DeviceProfiles = lazy(() => import('./pages/DeviceProfiles'));
const DeviceProfileForm = lazy(() => import('./pages/DeviceProfileForm'));

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 1000 * 60 * 5,
      // Живое обновление делает SSE (`useServerEvents`), но возврат на вкладку должен
      // актуализировать устаревшие данные — в том числе на страницах, у которых нет
      // собственного доменного события (каталог приложений, сертификаты, настройки).
      refetchOnWindowFocus: true,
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
    <Suspense fallback={<PageLoader />}>
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route path="/totp-setup" element={<TotpSetup />} />
      <Route path="/profile" element={
        <ProtectedRoute>
          <MainLayout>
            <Profile />
          </MainLayout>
        </ProtectedRoute>
      } />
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
{/* Профили устройств (SOTI-подобная модель): профиль приоритетнее конфигурации. */}
<Route path="/profiles" element={
  <ProtectedRoute>
    <MainLayout>
      <DeviceProfiles />
    </MainLayout>
  </ProtectedRoute>
} />
<Route path="/profiles/new" element={
  <ProtectedRoute>
    <MainLayout>
      <DeviceProfileForm />
    </MainLayout>
  </ProtectedRoute>
} />
<Route path="/profiles/:id" element={
  <ProtectedRoute>
    <MainLayout>
      <DeviceProfileForm />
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
        <Route path="/messages" element={<ProtectedRoute> <MainLayout><Messages /></MainLayout></ProtectedRoute>} />
<Route path="/admin/groups" element={
  <ProtectedRoute>
    <MainLayout><Groups /></MainLayout>
  </ProtectedRoute>
} />
{/* Конструктор QR-кода развёртывания для группы: «чистое» устройство разворачивается
    сразу в выбранный узел дерева. В разделе «Администрирование». */}
<Route path="/admin/qr" element={
  <ProtectedRoute>
    <MainLayout><GroupQr /></MainLayout>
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

      {/* Отдельная точка на карте («Открыть на карте»): своя карта панели с маркером
          (внешний просмотрщик TileServer метку не рисует — см. `config/map.ts`). */}
      <Route path="/map-point" element={
        <ProtectedRoute>
          <MainLayout><PointMap /></MainLayout>
        </ProtectedRoute>
      } />


</Routes>
    </Suspense>
  );
}

function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AuthProvider>
          {/* Сброс прокрутки при клиентском переходе: без него прокрученный список «прячет»
              следующую страницу (лечилось только F5 — см. components/ScrollToTop). */}
          <ScrollToTop />
          <ErrorBoundary>
            <AppRoutes />
          </ErrorBoundary>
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
