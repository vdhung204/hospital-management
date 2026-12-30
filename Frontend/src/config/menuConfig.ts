import { ACCESS } from '@/config/access';
import { 
  LayoutDashboard, 
  Users, 
  Stethoscope, 
  Pill, 
  Settings, 
  FileText,
  Activity,
  type LucideIcon,
  Database
} from 'lucide-react'; 
export interface MenuItem {
  title: string;
  path?: string;
  icon: LucideIcon;
  roles: string[];
  children?: MenuItem[];
  group?: string; // Thêm thuộc tính gom nhóm menu
}

export const MENU_ITEMS: MenuItem[] = [
  {
    group: 'Chức năng chính',
    title: 'Dashboard',
    path: '/dashboard',
    icon: LayoutDashboard,
    roles: ACCESS.staff,
  },
  {
    group: 'Chức năng chính',
    title: 'Tiếp đón & Bệnh nhân',
    path: '/reception',
    icon: Users,
    roles: ACCESS.reception,
    children: [
      { title: 'Danh sách tiếp đón', path: '/reception/patients', icon: Users, roles: ACCESS.reception },
      { title: 'Quản lý lịch hẹn', path: '/reception/appointments', icon: FileText, roles: ACCESS.reception },
      { title: 'Thanh toán & Viện phí', path: '/reception/billing', icon: FileText, roles: ACCESS.reception },
    ]
  },
  {
    group: 'Chức năng chính',
    title: 'Khám bệnh',
    path: '/doctor/queue',
    icon: Stethoscope,
    roles: ACCESS.doctor,
  },
  {
    group: 'Chức năng chính',
    title: 'Dược & Kho',
    path: '/pharmacy',
    icon: Pill,
    roles: ACCESS.pharmacy,
    children: [
      { title: 'Cấp phát thuốc', path: '/pharmacy', icon: Pill, roles: ACCESS.pharmacy },
      { title: 'Nhập kho', path: '/inventory/inbound', icon: FileText, roles: ACCESS.pharmacy },
      { title: 'Quản lý kho thuốc', path: '/inventory', icon: Database, roles: ACCESS.pharmacy },
    ]
  },
  {
    group: 'Chức năng chính',
    title: 'Cận lâm sàng',
    path: '/technician/worklist',
    icon: Activity,
    roles: ACCESS.worklist,
  },
  {
    group: 'Quản trị & Cấu hình',
    title: 'Danh mục hệ thống',
    icon: Database,
    path: '/admin/categories',
    roles: ACCESS.admin,
    children: [
      { title: 'Dịch vụ & Bảng giá', path: '/admin/services', icon: FileText, roles: ACCESS.admin },
      { title: 'Nhân sự', path: '/admin/staffs', icon: Users, roles: ACCESS.admin },
      { title: 'Khoa / Phòng', path: '/admin/departments', icon: Activity, roles: ACCESS.admin }
    ]
  },
  {
    group: 'Quản trị & Cấu hình',
    title: 'Hệ thống',
    icon: Settings,
    path: '/admin/system',
    roles: ACCESS.admin,
    children: [
      { title: 'Nhật ký hoạt động', path: '/admin/auditlogs', icon: FileText, roles: ACCESS.admin },
      { title: 'Lịch sử khám bệnh', path: '/admin/history/encounters', icon: FileText, roles: ACCESS.admin }
    ]
  },
];