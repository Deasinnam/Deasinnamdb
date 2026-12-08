package com.daesinnam.tableorder;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.util.Set;
import java.util.UUID;

/**
 * 블루투스 영수증 프린터(ESC/POS, 58mm · 80mm).
 * 화면(admin.html)이 영수증을 그림(PNG)으로 그려 보내면, 흑백 점으로 바꿔 「GS v 0」 그림 인쇄 명령으로 보냅니다.
 * 글자를 프린터 글꼴로 보내지 않으므로 한글 글꼴이 없는 싼 프린터에서도 깨지지 않습니다.
 */
final class Printer {
    private Printer() { }

    // 블루투스 직렬 포트(SPP). 영수증 프린터 대부분이 이 방식
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final Object LOCK = new Object(); // 한 번에 한 장씩

    /** 이 기기와 짝지은 블루투스 기기 목록. 프린터처럼 보이는 것을 앞에 */
    @SuppressWarnings("MissingPermission")
    static JSONArray bonded() throws Exception {
        BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
        JSONArray out = new JSONArray();
        if (ad == null) throw new IllegalStateException("이 기기에는 블루투스가 없어요");
        if (!ad.isEnabled()) throw new IllegalStateException("블루투스가 꺼져 있어요. 휴대폰 설정에서 블루투스를 켜 주세요");
        Set<BluetoothDevice> set = ad.getBondedDevices();
        JSONArray rest = new JSONArray();
        if (set != null) for (BluetoothDevice d : set) {
            String name = d.getName() == null ? "" : d.getName();
            int major = d.getBluetoothClass() == null ? 0 : d.getBluetoothClass().getMajorDeviceClass();
            boolean likely = major == android.bluetooth.BluetoothClass.Device.Major.IMAGING
                    || name.toUpperCase(java.util.Locale.ROOT).matches(".*(PRINT|PT-?2|POS|MTP|RPP|XP-|GOOJPRT|TP-?58|BT-?58|58MM|80MM|BLUETOOTH PRINTER).*");
            JSONObject o = new JSONObject().put("addr", d.getAddress()).put("name", name.isEmpty() ? d.getAddress() : name).put("printer", likely);
            (likely ? out : rest).put(o);
        }
        for (int i = 0; i < rest.length(); i++) out.put(rest.get(i));
        return out;
    }

    /** PNG(base64, data: 앞머리 있어도 됨)를 프린터로. 실패하면 이유를 담은 예외 */
    @SuppressWarnings("MissingPermission")
    static void printPng(String addr, String png, int dots, int feed) throws Exception {
        if (addr == null || !BluetoothAdapter.checkBluetoothAddress(addr)) throw new IllegalArgumentException("설정에서 영수증 프린터를 먼저 골라 주세요");
        int comma = png == null ? -1 : png.indexOf(',');
        byte[] raw = Base64.decode(comma >= 0 ? png.substring(comma + 1) : (png == null ? "" : png), Base64.DEFAULT);
        Bitmap bm = BitmapFactory.decodeByteArray(raw, 0, raw.length);
        if (bm == null) throw new IllegalArgumentException("영수증 그림을 만들지 못했어요");
        byte[] data = escpos(bm, dots == 576 ? 576 : 384, Math.max(0, Math.min(8, feed)));
        bm.recycle();

        BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
        if (ad == null) throw new IllegalStateException("이 기기에는 블루투스가 없어요");
        if (!ad.isEnabled()) throw new IllegalStateException("블루투스가 꺼져 있어요. 휴대폰 설정에서 블루투스를 켜 주세요");
        BluetoothDevice dev = ad.getRemoteDevice(addr);
        synchronized (LOCK) {
            try { ad.cancelDiscovery(); } catch (Exception ignored) { }
            BluetoothSocket s = null;
            Exception last = null;
            for (int attempt = 0; attempt < 2 && s == null; attempt++) { // 일반 연결이 안 되는 기종은 보안 없는 연결로 한 번 더
                BluetoothSocket t = null;
                try {
                    t = attempt == 0 ? dev.createRfcommSocketToServiceRecord(SPP) : dev.createInsecureRfcommSocketToServiceRecord(SPP);
                    t.connect();
                    s = t;
                } catch (Exception e) {
                    last = e;
                    try { if (t != null) t.close(); } catch (Exception ignored) { }
                }
            }
            if (s == null) throw new IllegalStateException("프린터에 연결하지 못했어요. 프린터 전원과 거리를 확인하고, 다른 휴대폰에 연결돼 있지 않은지 봐 주세요" + (last == null ? "" : " (" + last.getMessage() + ")"));
            try {
                OutputStream o = s.getOutputStream();
                // 싼 프린터는 받는 칸이 작아서 조금씩 나눠 보냄
                for (int i = 0; i < data.length; i += 512) {
                    o.write(data, i, Math.min(512, data.length - i));
                    o.flush();
                    Thread.sleep(20);
                }
                Thread.sleep(Math.min(4000, 300 + data.length / 20)); // 다 찍기 전에 끊으면 뒷부분이 잘림
            } finally {
                try { s.close(); } catch (Exception ignored) { }
            }
        }
    }

    /** 그림 → ESC/POS 명령(초기화 · 그림 인쇄 · 종이 올리기 · 자르기) */
    static byte[] escpos(Bitmap src, int dots, int feed) {
        int w = Math.min(dots, src.getWidth());
        int h = Math.round(src.getHeight() * (w / (float) src.getWidth()));
        Bitmap bm = (w == src.getWidth()) ? src : Bitmap.createScaledBitmap(src, w, h, true);
        int bytesPerRow = (w + 7) / 8;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x1B); out.write(0x40); // ESC @ 초기화
        int[] px = new int[w];
        // 높이가 큰 그림은 한 번에 받지 못하는 프린터가 있어 띠(255줄씩)로 나눔
        for (int y0 = 0; y0 < h; y0 += 255) {
            int bandH = Math.min(255, h - y0);
            out.write(0x1D); out.write(0x76); out.write(0x30); out.write(0x00); // GS v 0, 보통 크기
            out.write(bytesPerRow & 0xff); out.write((bytesPerRow >> 8) & 0xff);
            out.write(bandH & 0xff); out.write((bandH >> 8) & 0xff);
            for (int y = y0; y < y0 + bandH; y++) {
                bm.getPixels(px, 0, w, 0, y, w, 1);
                for (int bx = 0; bx < bytesPerRow; bx++) {
                    int b = 0;
                    for (int bit = 0; bit < 8; bit++) {
                        int x = bx * 8 + bit;
                        if (x < w) {
                            int c = px[x];
                            int a = Color.alpha(c);
                            int lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000;
                            if (a > 127 && lum < 150) b |= 0x80 >> bit; // 어두운 점 = 찍기(투명은 흰색)
                        }
                    }
                    out.write(b);
                }
            }
        }
        out.write(0x1B); out.write(0x64); out.write(feed); // ESC d n 종이 올리기
        out.write(0x1D); out.write(0x56); out.write(0x42); out.write(0x00); // GS V 자르기(칼 없는 프린터는 무시)
        if (bm != src) bm.recycle();
        return out.toByteArray();
    }
}
