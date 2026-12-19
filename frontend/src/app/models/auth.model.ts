export type UserRole = 'CUSTOMER' | 'ADMIN';

export interface AuthResponse {
  token: string;
  email: string;
  role: UserRole;
}