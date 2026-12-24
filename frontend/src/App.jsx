import React, { Suspense, lazy } from 'react';
import { Routes, Route, Navigate } from 'react-router-dom';
import { Flame } from 'lucide-react';
import { ToastContainer } from './components/Toast';
import { ErrorBoundary } from './components/ErrorBoundary';

const LandingPage = lazy(() => import('./pages/LandingPage').then((m) => ({ default: m.LandingPage })));
const AuthPage = lazy(() => import('./pages/AuthPage').then((m) => ({ default: m.AuthPage })));
const CustomerDashboard = lazy(() => import('./pages/CustomerDashboard').then((m) => ({ default: m.CustomerDashboard })));
const CustomerProfilePage = lazy(() => import('./pages/CustomerProfilePage').then((m) => ({ default: m.CustomerProfilePage })));
const RestaurantDashboard = lazy(() => import('./pages/RestaurantDashboard').then((m) => ({ default: m.RestaurantDashboard })));
const KitchenProfilePage = lazy(() => import('./pages/KitchenProfilePage').then((m) => ({ default: m.KitchenProfilePage })));
const RiderDashboard = lazy(() => import('./pages/RiderDashboard').then((m) => ({ default: m.RiderDashboard })));
const RiderProfilePage = lazy(() => import('./pages/RiderProfilePage').then((m) => ({ default: m.RiderProfilePage })));
const AdminDashboard = lazy(() => import('./pages/AdminDashboard').then((m) => ({ default: m.AdminDashboard })));

function PageLoader() {
  return (
    <div className="min-h-screen bg-[#f8f7f4] flex flex-col items-center justify-center gap-3">
      <div className="w-11 h-11 rounded-2xl bg-brand-600 text-white flex items-center justify-center shadow-lg animate-pulse">
        <Flame className="w-5 h-5" />
      </div>
      <span className="text-xs font-semibold text-stone-400 tracking-wide">Loading Tomato Live…</span>
    </div>
  );
}

export default function App() {
  return (
    <ErrorBoundary>
      <Suspense fallback={<PageLoader />}>
        <Routes>
          <Route path="/" element={<LandingPage />} />
          <Route path="/auth" element={<AuthPage />} />
          <Route path="/customer" element={<CustomerDashboard />} />
          <Route path="/customer/profile" element={<CustomerProfilePage />} />
          <Route path="/restaurant" element={<RestaurantDashboard />} />
          <Route path="/restaurant/profile" element={<KitchenProfilePage />} />
          <Route path="/rider" element={<RiderDashboard />} />
          <Route path="/rider/profile" element={<RiderProfilePage />} />
          <Route path="/admin" element={<AdminDashboard />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </Suspense>
      <ToastContainer />
    </ErrorBoundary>
  );
}
