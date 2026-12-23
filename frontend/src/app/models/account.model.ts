export interface AccountProfile {
  email: string;
  displayName: string;
  role: 'CUSTOMER' | 'ADMIN';
  createdAt: string;
  emailVerified: boolean;
}
