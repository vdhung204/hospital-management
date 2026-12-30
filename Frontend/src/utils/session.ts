import type { UserInfo } from '@/types/auth';

export function readUser(): UserInfo | null {
  try {
    if (!localStorage.getItem('accessToken')) return null;
    const user = JSON.parse(localStorage.getItem('user') ?? 'null');
    const roles: unknown = user?.roles;
    if (!Array.isArray(roles) || !roles.every(role => typeof role === 'string')) return null;
    if (user.fullName != null && typeof user.fullName !== 'string') return null;
    if (typeof user.username !== 'string') return null;
    return { ...user, roles: roles.map(role => role.replace(/^ROLE_/, '')) };
  } catch {
    return null;
  }
}
