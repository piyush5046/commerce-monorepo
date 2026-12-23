export interface AccountProfile {
  email: string;
  displayName: string;
  role: 'CUSTOMER' | 'ADMIN';
  createdAt: string;
  emailVerified: boolean;
}

export interface ShipmentNotificationPreferences {
  outForDeliveryEmails: boolean;
  deliveryExceptionEmails: boolean;
  deliveryExceptionResolutionEmails: boolean;
  estimatedDeliveryEmails: boolean;
}

export interface AbandonedCartPreferences {
  enabled: boolean;
}
