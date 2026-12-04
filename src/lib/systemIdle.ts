import { invoke } from '@tauri-apps/api/core';
import { isAndroidApp, WfaNative } from './mobileBridge';

/** Terdeteksi true kalau halaman ini berjalan di dalam aplikasi desktop (Tauri). */
export const isDesktopApp =
  typeof window !== 'undefined' && ('__TAURI_INTERNALS__' in window || 'isTauri' in window);

export { isAndroidApp };

/** True untuk aplikasi desktop (Tauri) maupun aplikasi mobile Android (Capacitor APK). */
export const isNativeTrackerApp = isDesktopApp || isAndroidApp;

/**
 * Berapa detik sistem operasi tidak menerima aktivitas sama sekali (di aplikasi
 * MANA PUN, bukan hanya di WFA System). Tersedia di aplikasi desktop & APK Android;
 * di browser mengembalikan null karena browser tidak boleh melihat aktivitas di luar tabnya.
 */
export async function getSystemIdleSeconds(): Promise<number | null> {
  if (isDesktopApp) {
    try {
      return await invoke<number>('system_idle_seconds');
    } catch {
      return null;
    }
  }
  if (isAndroidApp) {
    try {
      const res = await WfaNative.getSystemIdleSeconds();
      return typeof res?.seconds === 'number' ? res.seconds : null;
    } catch {
      return null;
    }
  }
  return null;
}
