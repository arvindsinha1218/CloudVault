export type Role = 'OWNER' | 'ADMIN' | 'MEMBER' | 'VIEWER';

export interface Me {
  id: string;
  email: string;
  fullName: string | null;
  platformRole: 'USER' | 'ADMIN';
  mfaEnabled: boolean;
  notificationPrefs: Record<string, boolean>;
}

export interface Tenant {
  id: string;
  name: string;
  type: 'PERSONAL' | 'BUSINESS';
  role: Role;
  status: string;
  planCode: string;
  planName: string;
}

export interface AuthResponse {
  accessToken: string;
  expiresIn: number;
  user: Me;
  tenant: Tenant;
}

export type ScanStatus = 'PENDING' | 'CLEAN' | 'QUARANTINED';

export interface FileItem {
  id: string;
  name: string;
  mimeType: string;
  sizeBytes: number;
  folderId: string | null;
  ownerId: string;
  ownerName: string | null;
  createdAt: string;
  updatedAt: string;
  lastAccessedAt: string | null;
  scanStatus: ScanStatus;
  starred: boolean;
  shared: boolean;
  version: number;
  deletedAt: string | null;
  access: 'MEMBER' | 'VIEW' | 'EDIT';
  workspaceName: string | null;
}

export interface FolderItem {
  id: string;
  name: string;
  parentId: string | null;
  createdAt: string;
  updatedAt: string;
  version: number;
  deletedAt: string | null;
}

export interface FolderListing {
  folder: FolderItem | null;
  breadcrumbs: { id: string; name: string }[];
  folders: FolderItem[];
  files: FileItem[];
  totalFiles: number;
  page: number;
  size: number;
}

export interface Usage {
  plan: string;
  planName: string;
  quotaBytes: number;
  usedBytes: number;
  reservedBytes: number;
  availableBytes: number;
  usagePercentage: number;
  fileCount: number;
  downloadedBytesThisMonth: number;
  monthlyDownloadBytes: number;
  uploadsRestricted: boolean;
  breakdown: { category: string; bytes: number; count: number }[];
}

export interface Plan {
  code: string;
  name: string;
  audience: 'PERSONAL' | 'BUSINESS';
  pricePaise: number;
  billingPeriod: string;
  storageLimitBytes: number;
  maxUsers: number;
  maxFileBytes: number;
  maxShareLinks: number;
  passwordLinks: boolean;
  versionDays: number;
  trashDays: number;
  teamFolders: boolean;
  auditLogs: 'NONE' | 'BASIC' | 'ADVANCED';
  prioritySupport: boolean;
  monthlyDownloadBytes: number;
  customPricing: boolean;
}

export interface Subscription {
  id: string;
  status: 'ACTIVE' | 'GRACE_PERIOD' | 'RESTRICTED' | 'EXPIRED' | 'ENDED';
  plan: Plan;
  startedAt: string;
  currentPeriodEnd: string | null;
  graceUntil: string | null;
  cancelAtPeriodEnd: boolean;
  gateway: string | null;
}

export interface Payment {
  id: string;
  planCode: string;
  planName: string;
  amountPaise: number;
  currency: string;
  status: 'PENDING' | 'PAID' | 'FAILED' | 'REFUNDED';
  gateway: string;
  gatewayOrderId: string;
  invoiceNumber: string | null;
  createdAt: string;
  paidAt: string | null;
}

export interface ShareLink {
  id: string;
  fileId: string;
  fileName: string;
  url: string | null;
  createdAt: string;
  expiresAt: string | null;
  passwordProtected: boolean;
  maxDownloads: number | null;
  downloadCount: number;
  revokedAt: string | null;
  status: 'ACTIVE' | 'REVOKED' | 'EXPIRED' | 'EXHAUSTED';
  createdBy: string | null;
}

export interface FilePermission {
  id: string;
  userId: string;
  email: string;
  fullName: string | null;
  permission: 'VIEW' | 'EDIT';
  createdAt: string;
}

export interface Member {
  userId: string;
  email: string;
  fullName: string | null;
  role: Role;
  status: string;
  joinedAt: string;
}

export interface Invitation {
  id: string;
  tenantId: string;
  tenantName: string;
  email: string;
  role: Role;
  invitedBy: string | null;
  createdAt: string;
  expiresAt: string;
}

export interface Page<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

export interface DownloadUrl {
  url: string;
  expiresAt: string;
  disposition: 'inline' | 'attachment';
}
