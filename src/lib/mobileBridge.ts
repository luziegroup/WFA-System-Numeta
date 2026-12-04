import { Capacitor, registerPlugin } from '@capacitor/core';

export interface WfaNativePermissionsStatus {
  screenCaptureGranted: boolean;
  usageStatsGranted: boolean;
  notificationsGranted: boolean;
  serviceRunning?: boolean;
}

export interface WfaNativePlugin {
  getPermissionsStatus(): Promise<WfaNativePermissionsStatus>;
  requestScreenCapturePermission(): Promise<{ granted: boolean }>;
  openUsageAccessSettings(): Promise<void>;
  requestNotificationPermission(): Promise<{ granted: boolean }>;
  startTrackingService(options?: { title?: string; text?: string }): Promise<{ started: boolean }>;
  stopTrackingService(): Promise<void>;
  captureScreenshot(options: { maxWidth: number; quality: number; blur: boolean }): Promise<{ image: string }>;
  getSystemIdleSeconds(): Promise<{ seconds: number }>;
  getActiveWindowInfo(): Promise<{ appName: string; title: string }>;
  takeInputCounts(): Promise<{ keyboard: number; mouse: number }>;
  openWorkBrowser(options: {
    url?: string;
    databaseUrl: string;
    dbRoot: string;
    userId: string;
    token: string;
    date: string;
  }): Promise<void>;
}

export const isAndroidApp =
  typeof window !== 'undefined' &&
  Capacitor.isNativePlatform() &&
  Capacitor.getPlatform() === 'android';

export const WfaNative = registerPlugin<WfaNativePlugin>('WfaNative');
