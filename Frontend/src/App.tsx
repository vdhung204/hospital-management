import { lazy, Suspense } from 'react';
import { ACCESS } from '@/config/access';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { ToastContainer } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';

import LoginPage from './pages/auth/LoginPage';
import MainLayout from '@/layout/MainLayoutV2'
import ProtectedRoute from '@/components/ProtectedRouter'
import PatientLayout from './layout/PatientLayout';

const PatientPage = lazy(() => import('@/pages/reception/PatientPage'));
const DoctorQueuePage = lazy(() => import('./pages/doctor/DoctorQueuePage'));
const MedicalExamPage = lazy(() => import('./pages/doctor/MedicalExamPage'));
const TechnicianPage = lazy(() => import('./pages/technician/TechnicianPage'));
const PharmacyPage = lazy(() => import('./pages/pharmacy/PharmacyPage'));
const CashierPage = lazy(() => import('./pages/cashier/CashierPage'));
const DashboardPage = lazy(() => import('./pages/admin/DashboardPage'));
const ServiceManagementPage = lazy(() => import('./pages/manager/ServiceManagementPage'));
const StaffPage = lazy(() => import('./pages/manager/StaffPage'));
const InboundPage = lazy(() => import('./pages/pharmacy/InboundPage'));
const AppointmentPage = lazy(() => import('./pages/reception/AppointmentPage'));
const PortalDashboard = lazy(() => import('./pages/portal/PortalDashboard'));
const PortalBooking = lazy(() => import('./pages/portal/PortalBooking'));
const PortalHistoryDetail = lazy(() => import('./pages/portal/PortalHistoryDetail'));
const PortalHistory = lazy(() => import('./pages/portal/PortalHistory'));
const PortalAppointments = lazy(() => import('./pages/portal/PortalAppointment'));
const PortalProfile = lazy(() => import('./pages/portal/PortalProfile'));
const PatientChatPage = lazy(() => import('./pages/portal/PatientChatPage'));
const AdminAuditLog = lazy(() => import('./pages/admin/AdminAuditLogPage'));
const AdminEncounterPage = lazy(() => import('./pages/admin/AdminEncounterPage'));
const AdminDepartmentPage = lazy(() => import('./pages/admin/AdminDepartmentPage'));
const PharmacyInventoryPage = lazy(() => import('./pages/pharmacy/PharmacyInventoryPage'));
const ActivateAccountPage = lazy(() => import('./pages/auth/ActivateAccountPage'));

function App() {
  return (
    <BrowserRouter>
      <ToastContainer position="top-right" autoClose={3000} />

      <Suspense fallback={<p role="status" className="p-6">Đang tải trang…</p>}>
        <Routes>
          {/* Route Public */}
          <Route path="/login" element={<LoginPage />} />
          <Route
            path="/activate"
            element={<ActivateAccountPage />}
          />

          {/* Route Có Layout & Cần đăng nhập */}
          <Route element={<MainLayout />}>

            <Route element={<ProtectedRoute allowedRoles={ACCESS.staff} />}>
              <Route path="/dashboard" element={<DashboardPage />} />
            </Route>

            {/* 2. Nhóm route cho Lễ tân */}
            <Route element={<ProtectedRoute allowedRoles={ACCESS.reception} />}>
              <Route path="/reception/patients" element={<PatientPage />} />
              <Route path="/reception/appointments" element={<AppointmentPage />} />
              <Route path="/reception/billing" element={<CashierPage />} />
              {/* Thêm route thanh toán... */}
            </Route>

            {/* 3. Nhóm route cho Bác sĩ */}
            <Route element={<ProtectedRoute allowedRoles={ACCESS.doctor} />}>
              <Route path="/doctor/queue" element={<DoctorQueuePage />} />
              <Route path="/doctor/exam/:id" element={<MedicalExamPage />} />

            </Route>
            {/* Ky thuat vien */}
            <Route element={<ProtectedRoute allowedRoles={ACCESS.worklist} />}>
              <Route path="/technician/worklist" element={<TechnicianPage />} />
            </Route>
            {/* 4. Nhóm route cho Dược sĩ */}
            <Route element={<ProtectedRoute allowedRoles={ACCESS.pharmacy} />}>
              <Route path="/pharmacy" element={<PharmacyPage />} />
              <Route path="/inventorys" element={<Navigate to="/inventory" replace />} />
              <Route path="/inventory" element={<PharmacyInventoryPage />} />
              <Route path="/inventory/inbound" element={<InboundPage />} />
            </Route>

            {/* 5. Nhóm route Admin */}
            <Route element={<ProtectedRoute allowedRoles={ACCESS.admin} />}>
              <Route path="/admin/auditlogs" element={<AdminAuditLog />} />
              <Route path="/admin/history/encounters" element={<AdminEncounterPage />} />
              <Route path="/admin/departments" element={<AdminDepartmentPage />} />

              <Route path="/admin/services" element={<ServiceManagementPage />} />

              <Route path="/admin/staffs" element={<StaffPage />} />
            </Route>
          </Route>
          {/* Patient Portal Routes */}
          <Route element={<ProtectedRoute allowedRoles={ACCESS.portal} />}>
            <Route path="/portal" element={<PatientLayout />}>
              <Route index element={<Navigate to="dashboard" replace />} />
              <Route path="dashboard" element={<PortalDashboard />} />
              <Route path="chatbot" element={<PatientChatPage />} />
              <Route path="appointments" element={<PortalAppointments />} />
              <Route path="booking" element={<PortalBooking />} />
              <Route path="history" element={<PortalHistory />} />
              <Route path="history/:id" element={<PortalHistoryDetail />} />
              <Route path="profile" element={<PortalProfile />} />
            </Route>
          </Route>
          {/* Mặc định */}
          <Route path="/" element={<Navigate to="/dashboard" />} />
          <Route path="*" element={<div>404 Not Found</div>} />
        </Routes>
      </Suspense>
    </BrowserRouter>
  );
}

export default App;
