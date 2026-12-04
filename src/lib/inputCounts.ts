import { invoke } from '@tauri-apps/api/core';
import { isAndroidApp, WfaNative } from './mobileBridge';
import { isDesktopApp } from './systemIdle';

export interface InputCounts {
  keyboard: number;
  mouse: number;
}

/** Ambil & nolkan hitungan kejadian input sejak terakhir dipanggil. Hanya berupa
 *  ANGKA HITUNGAN kejadian — tidak pernah berisi tombol yang ditekan atau isi ketikan.
 *  null kalau bukan aplikasi desktop/Android, atau gagal membaca (fitur lain tetap jalan normal). */
export async function takeInputCounts(): Promise<InputCounts | null> {
  if (isDesktopApp) {
    try {
      return await invoke<InputCounts>('take_input_counts');
    } catch {
      return null;
    }
  }
  if (isAndroidApp) {
    try {
      return await WfaNative.takeInputCounts();
    } catch {
      return null;
    }
  }
  return null;
}
