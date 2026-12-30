export const ACCESS = {
  staff: ['ADMIN', 'RECEPTIONIST', 'DOCTOR', 'PHARMACIST', 'TECHNICIAN'],
  reception: ['ADMIN', 'RECEPTIONIST'],
  doctor: ['DOCTOR'],
  worklist: ['TECHNICIAN', 'ADMIN', 'DOCTOR'],
  pharmacy: ['PHARMACIST', 'ADMIN'],
  admin: ['ADMIN'],
  portal: ['PATIENT'],
};

export function hasAccess(roles: string[], allowed: string[]) {
  return allowed.some(role => roles.includes(role));
}
